package com.carle7.portfoliotracker.trades;

import com.carle7.portfoliotracker.currencies.Currency;
import com.carle7.portfoliotracker.currencies.CurrencyRepository;
import com.carle7.portfoliotracker.portfolios.PortfolioService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Exchanges of cash from one currency to another within a portfolio. Each is two linked FX transactions: the amount
 * sold (negative) and the amount bought (positive), both with the rate as their price.
 */
@Service
@Transactional
public class FxTradeService {

    private final PortfolioService portfolios;
    private final CashLedger cashLedger;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;
    private final ApplicationEventPublisher events;

    public FxTradeService(PortfolioService portfolios, CashLedger cashLedger, TransactionRepository transactions,
                          CurrencyRepository currencies, ApplicationEventPublisher events) {
        this.portfolios = portfolios;
        this.cashLedger = cashLedger;
        this.transactions = transactions;
        this.currencies = currencies;
        this.events = events;
    }

    /** Records an exchange. Rejected (400) if the currency sold would go negative on any date. */
    public TransactionDto create(String username, long portfolioId, FxTradeRequest req) {
        portfolios.lockOwned(username, portfolioId);
        String from = req.fromCurrency().toUpperCase(Locale.ROOT);
        String to = req.toCurrency().toUpperCase(Locale.ROOT);
        validate(req, from, to);

        // takes the cash out first: this rejects the trade if the portfolio does not have it
        BigDecimal fromBalance = cashLedger.apply(portfolioId, from, req.date(), req.fromAmount().negate());
        BigDecimal toBalance = cashLedger.apply(portfolioId, to, req.date(), req.toAmount());

        PortfolioTransaction out = save(portfolioId, req, from, to, req.fromAmount().negate(), from, fromBalance);
        PortfolioTransaction in = save(portfolioId, req, from, to, req.toAmount(), to, toBalance);
        out.setLinkedTransactionId(in.getId());
        in.setLinkedTransactionId(out.getId());
        transactions.flush();
        // a back-dated trade goes before later transactions of its currencies
        cashLedger.recomputeRunningBalances(portfolioId, from);
        cashLedger.recomputeRunningBalances(portfolioId, to);
        events.publishEvent(new CurrencyExchangedEvent(from, to, req.date()));
        return TransactionDto.from(out, null, TransactionDto.Fx.of(out, in));
    }

    /** Changes an exchange, given the id of either of its legs. */
    public TransactionDto update(String username, long portfolioId, long id, FxTradeRequest req) {
        portfolios.lockOwned(username, portfolioId);
        PortfolioTransaction first = find(portfolioId, id);
        PortfolioTransaction other = find(portfolioId, first.getLinkedTransactionId());
        PortfolioTransaction out = first.getCashAmount().signum() < 0 ? first : other;
        PortfolioTransaction in = out == first ? other : first;
        String from = req.fromCurrency().toUpperCase(Locale.ROOT);
        String to = req.toCurrency().toUpperCase(Locale.ROOT);
        validate(req, from, to);

        // the net change of each currency on each date: undo the old legs, apply the new ones
        record Key(String currency, LocalDate date) {
        }
        Map<Key, BigDecimal> changes = new LinkedHashMap<>();
        for (PortfolioTransaction leg : List.of(out, in)) {
            changes.merge(new Key(leg.getCurrency().trim(), leg.getDate()), leg.getCashAmount().negate(), BigDecimal::add);
        }
        changes.merge(new Key(from, req.date()), req.fromAmount().negate(), BigDecimal::add);
        changes.merge(new Key(to, req.date()), req.toAmount(), BigDecimal::add);
        Set<String> affected = new LinkedHashSet<>();
        changes.keySet().forEach(k -> affected.add(k.currency()));
        // additions first, so that nothing is rejected for a balance another change was about to correct
        List<Map.Entry<Key, BigDecimal>> ordered = new ArrayList<>(changes.entrySet());
        ordered.sort(Comparator.comparingInt((Map.Entry<Key, BigDecimal> e) -> e.getValue().signum()).reversed());
        for (Map.Entry<Key, BigDecimal> e : ordered) {
            if (e.getValue().signum() != 0) {
                cashLedger.apply(portfolioId, e.getKey().currency(), e.getKey().date(), e.getValue());
            }
        }

        String reference = blankToNull(req.reference());
        out.update(req.date(), req.settlementDate(), PortfolioTransaction.TYPE_FX, null, req.rate(), reference,
                req.fromAmount().negate(), from);
        in.update(req.date(), req.settlementDate(), PortfolioTransaction.TYPE_FX, null, req.rate(), reference,
                req.toAmount(), to);
        transactions.flush();
        affected.forEach(c -> cashLedger.recomputeRunningBalances(portfolioId, c));
        events.publishEvent(new CurrencyExchangedEvent(from, to, req.date()));
        return TransactionDto.from(out, null, TransactionDto.Fx.of(out, in));
    }

    private PortfolioTransaction save(long portfolioId, FxTradeRequest req, String from, String to, BigDecimal cash,
                                      String currency, BigDecimal balance) {
        return transactions.saveAndFlush(new PortfolioTransaction(portfolioId, req.date(), null, req.settlementDate(),
                PortfolioTransaction.TYPE_FX, "FX " + from + " to " + to, null, req.rate(),
                blankToNull(req.reference()), cash, currency, balance));
    }

    private PortfolioTransaction find(long portfolioId, Long id) {
        return java.util.Optional.ofNullable(id).flatMap(transactions::findById)
                .filter(t -> t.getPortfolioId() == portfolioId && t.isFx())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "FX trade not found."));
    }

    private void validate(FxTradeRequest req, String from, String to) {
        if (from.equals(to)) throw bad("Choose two different currencies.");
        if (req.settlementDate() != null && req.settlementDate().isBefore(req.date())) {
            throw bad("The settlement date cannot be before the date.");
        }
        checkAmount(req.fromAmount(), from);
        checkAmount(req.toAmount(), to);
    }

    private void checkAmount(BigDecimal amount, String code) {
        Currency ccy = currencies.findById(code).orElseThrow(() -> bad("Unknown currency: " + code + "."));
        if (ccy.isFund() || ccy.getMinorUnits() == null) throw bad(code + " cannot be used for cash.");
        int decimals = ccy.getMinorUnits();
        if (amount.stripTrailingZeros().scale() > decimals) {
            throw bad(code + " amounts allow " + (decimals == 0 ? "whole numbers only"
                    : "up to " + decimals + " decimal place" + (decimals == 1 ? "" : "s")) + ".");
        }
        if (amount.compareTo(CashBalance.MAX_AMOUNT) >= 0) throw bad("The amount is too large.");
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
