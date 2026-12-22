package com.carle7.portfoliotracker.trades;

import com.carle7.portfoliotracker.currencies.Currency;
import com.carle7.portfoliotracker.currencies.CurrencyRepository;
import com.carle7.portfoliotracker.holdings.HoldingLedger;
import com.carle7.portfoliotracker.portfolios.PortfolioService;
import com.carle7.portfoliotracker.securities.Security;
import com.carle7.portfoliotracker.securities.SecurityRepository;
import com.carle7.portfoliotracker.securities.SecurityTradedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class TransactionService {

    private final PortfolioService portfolios;
    private final TransactionRepository transactions;
    private final SecurityRepository securities;
    private final HoldingLedger holdingLedger;
    private final CashLedger cashLedger;
    private final CurrencyRepository currencies;
    private final ApplicationEventPublisher events;

    public TransactionService(PortfolioService portfolios, TransactionRepository transactions,
                              SecurityRepository securities, HoldingLedger holdingLedger, CashLedger cashLedger,
                              CurrencyRepository currencies, ApplicationEventPublisher events) {
        this.portfolios = portfolios;
        this.transactions = transactions;
        this.securities = securities;
        this.holdingLedger = holdingLedger;
        this.cashLedger = cashLedger;
        this.currencies = currencies;
        this.events = events;
    }

    /**
     * The 500 most recent transactions of one of the user's portfolios in a currency, newest first (404 if the
     * portfolio is not the user's). Without a currency, the one of the portfolio's latest transaction is used.
     */
    public TransactionListDto list(String username, long portfolioId, String currency) {
        portfolios.getActive(username, portfolioId);
        List<String> currencies = transactions.findCurrencies(portfolioId).stream().map(String::trim).toList();
        String selected = currency == null || currency.isBlank() ? (currencies.isEmpty() ? null : currencies.get(0))
                : currency.trim().toUpperCase(Locale.ROOT);
        if (selected == null) {
            return new TransactionListDto(null, currencies, List.of());
        }

        List<PortfolioTransaction> rows =
                transactions.findTop500ByPortfolioIdAndCurrencyOrderByDateDescIdDesc(portfolioId, selected);
        Set<Long> securityIds = rows.stream().map(PortfolioTransaction::getSecurityId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Map<Long, Security> byId = securities.findAllById(securityIds).stream()
                .collect(Collectors.toMap(Security::getId, Function.identity()));
        // the other leg of each FX trade, which is in another currency
        Map<Long, PortfolioTransaction> otherLegs = transactions.findAllById(rows.stream()
                        .filter(PortfolioTransaction::isFx).map(PortfolioTransaction::getLinkedTransactionId).toList())
                .stream().collect(Collectors.toMap(PortfolioTransaction::getId, Function.identity()));
        return new TransactionListDto(selected, currencies, rows.stream()
                .map(t -> TransactionDto.from(t, byId.get(t.getSecurityId()),
                        t.isFx() ? TransactionDto.Fx.of(t, otherLegs.get(t.getLinkedTransactionId())) : null))
                .toList());
    }

    /**
     * Changes a transaction: the holding and cash history are corrected as if it had been recorded with the new
     * values (it keeps its place among the transactions of its day). Rejected (400) if the holding or the cash
     * balance would go negative on any date. 404 if the portfolio or transaction is not the user's.
     */
    @Transactional
    public TransactionDto update(String username, long portfolioId, long id, TransactionUpdateRequest req) {
        portfolios.lockOwned(username, portfolioId);
        PortfolioTransaction tx = find(portfolioId, id);
        if (tx.isCashTransfer() || tx.isHoldingTransfer()) {
            throw bad("A transfer cannot be edited: delete it and enter it again.");
        }
        if (tx.isFx()) {
            throw bad("Edit an FX trade through its FX trade endpoint.");
        }
        LocalDate oldDate = tx.getDate();
        String oldCurrency = tx.getCurrency().trim();
        BigDecimal oldCash = tx.getCashAmount();
        if (req.settlementDate() != null && req.settlementDate().isBefore(req.date())) {
            throw bad("The settlement date cannot be before the date.");
        }

        boolean external = tx.isExternalTransfer();   // a holding in or out: edited like a trade, but with no cash
        boolean trade = tx.isTrade() || external;
        boolean dividend = PortfolioTransaction.TYPE_DIVIDEND.equals(tx.getType());
        boolean interest = PortfolioTransaction.TYPE_INTEREST.equals(tx.getType());   // stays interest when edited
        Security security = null;
        String newCurrency;
        BigDecimal newCash;
        if (trade) {
            // a trade: the security (and so the currency) stays
            security = securities.findById(tx.getSecurityId()).orElseThrow(() -> bad("The security does not exist."));
            if (req.quantity() == null || req.price() == null) throw bad("Enter the quantity and the price.");
            if (req.quantity().signum() == 0) throw bad("Quantity cannot be zero.");
            if (security.getCurrency() == null) throw bad("The security has no currency, so the cash for the trade cannot be determined.");
            newCurrency = security.getCurrency().toUpperCase(Locale.ROOT);
            Currency ccy = cashCurrency(newCurrency);
            newCash = req.quantity().multiply(req.price()).negate().setScale(ccy.getMinorUnits(), RoundingMode.HALF_UP);
            if (newCash.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) throw bad("The trade value is too large.");
            if (external) {
                boolean in = PortfolioTransaction.TYPE_TRANSFER_IN.equals(tx.getType());
                if (in != (req.quantity().signum() > 0)) {
                    throw bad(in ? "A transfer in needs a positive quantity." : "A transfer out needs a negative quantity.");
                }
                newCash = BigDecimal.ZERO.setScale(ccy.getMinorUnits());
            }

            for (Op op : ops(oldDate, tx.getQuantity().negate(), req.date(), req.quantity())) {
                holdingLedger.apply(portfolioId, security, op.date(), op.delta());
            }
        } else if (dividend) {
            // a dividend: the security (and so the currency) stays; the amount is cash in
            security = securities.findById(tx.getSecurityId()).orElseThrow(() -> bad("The security does not exist."));
            if (req.amount() == null || req.amount().signum() <= 0) throw bad("Enter an amount greater than zero.");
            if (security.getCurrency() == null) throw bad("The security has no currency, so the dividend cannot be paid in cash.");
            newCurrency = security.getCurrency().toUpperCase(Locale.ROOT);
            checkAmount(req.amount(), newCurrency, cashCurrency(newCurrency));
            newCash = req.amount();
        } else {
            if (req.amount() == null || req.currency() == null) throw bad("Enter the amount and the currency.");
            if (req.amount().signum() == 0) throw bad("Amount cannot be zero.");
            if (interest && req.amount().signum() < 0) throw bad("Interest must be a positive amount.");
            newCurrency = req.currency().toUpperCase(Locale.ROOT);
            checkAmount(req.amount(), newCurrency, cashCurrency(newCurrency));
            newCash = req.amount();
        }

        if (oldCurrency.equals(newCurrency)) {
            for (Op op : ops(oldDate, oldCash.negate(), req.date(), newCash)) {
                cashLedger.apply(portfolioId, newCurrency, op.date(), op.delta());
            }
        } else {
            cashLedger.apply(portfolioId, newCurrency, req.date(), newCash);
            cashLedger.apply(portfolioId, oldCurrency, oldDate, oldCash.negate());
        }

        String type = external ? tx.getType()   // stays a transfer in or a transfer out
                : trade
                ? (req.quantity().signum() > 0 ? PortfolioTransaction.TYPE_BUY : PortfolioTransaction.TYPE_SELL)
                : dividend ? PortfolioTransaction.TYPE_DIVIDEND
                : interest ? PortfolioTransaction.TYPE_INTEREST
                : (newCash.signum() > 0 ? PortfolioTransaction.TYPE_DEPOSIT : PortfolioTransaction.TYPE_WITHDRAWAL);
        tx.update(req.date(), req.settlementDate(), type, trade ? req.quantity() : null,
                trade ? req.price() : null, blankToNull(req.reference()), newCash, newCurrency);
        for (String c : new LinkedHashSet<>(List.of(oldCurrency, newCurrency))) {
            cashLedger.recomputeRunningBalances(portfolioId, c);
        }
        if (trade) {
            events.publishEvent(new SecurityTradedEvent(security.getId(), req.date()));
        }
        return TransactionDto.from(tx, security);
    }

    /**
     * Deletes a transaction and undoes its effect on the holding and cash history (for a transfer, both of its legs). Rejected (400) if that would
     * make the holding or the cash balance negative on any date (for example deleting a deposit that pays for a
     * later purchase). 404 if the portfolio or transaction is not the user's.
     */
    @Transactional
    public void delete(String username, long portfolioId, long id) {
        portfolios.getActive(username, portfolioId);   // 404 unless the portfolio is the user's
        PortfolioTransaction first = find(portfolioId, id);
        PortfolioTransaction other = first.getLinkedTransactionId() == null ? null
                : transactions.findById(first.getLinkedTransactionId()).orElse(null);

        // lock the portfolio of each leg of a transfer, lowest id first so that concurrent changes cannot deadlock
        List<Long> toLock = new ArrayList<>(new TreeSet<>(other == null
                ? List.of(portfolioId) : List.of(portfolioId, other.getPortfolioId())));
        for (Long locked : toLock) {
            portfolios.lockOwned(username, locked);
        }

        List<PortfolioTransaction> legs = other == null ? List.of(first) : List.of(first, other);
        for (PortfolioTransaction tx : legs) {
            if (tx.movesQuantity()) {
                Security security = securities.findById(tx.getSecurityId())
                        .orElseThrow(() -> bad("The security does not exist."));
                holdingLedger.apply(tx.getPortfolioId(), security, tx.getDate(), tx.getQuantity().negate());
            }
            if (tx.getCashAmount().signum() != 0) {   // a transfer of a holding moves no cash
                cashLedger.apply(tx.getPortfolioId(), tx.getCurrency().trim(), tx.getDate(), tx.getCashAmount().negate());
            }
        }
        // the legs point at each other: unlink them before deleting
        for (PortfolioTransaction tx : legs) {
            tx.setLinkedTransactionId(null);
        }
        transactions.flush();
        transactions.deleteAll(legs);
        transactions.flush();
        for (PortfolioTransaction tx : legs) {
            cashLedger.recomputeRunningBalances(tx.getPortfolioId(), tx.getCurrency().trim());
        }
    }

    /** A change of quantity or cash from a date onwards. */
    private record Op(LocalDate date, BigDecimal delta) {
    }

    /**
     * The ledger changes that undo an old effect and apply a new one, merged into one if they share a date. A
     * change that adds goes first, so that a change is never rejected only because of a balance that the other
     * change was about to correct.
     */
    private static List<Op> ops(LocalDate oldDate, BigDecimal undoOld, LocalDate newDate, BigDecimal applyNew) {
        List<Op> ops = new ArrayList<>();
        if (oldDate.equals(newDate)) {
            ops.add(new Op(newDate, undoOld.add(applyNew)));
        } else {
            ops.add(new Op(oldDate, undoOld));
            ops.add(new Op(newDate, applyNew));
        }
        ops.removeIf(op -> op.delta().signum() == 0);
        ops.sort(Comparator.comparingInt((Op op) -> op.delta().signum()).reversed());
        return ops;
    }

    private PortfolioTransaction find(long portfolioId, long id) {
        return transactions.findById(id).filter(t -> t.getPortfolioId() == portfolioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transaction not found."));
    }

    /** The amount must fit the currency's minor units and the balance columns. */
    private static void checkAmount(BigDecimal amount, String currency, Currency ccy) {
        int decimals = ccy.getMinorUnits();
        if (amount.stripTrailingZeros().scale() > decimals) {
            throw bad(currency + " amounts allow " + (decimals == 0 ? "whole numbers only"
                    : "up to " + decimals + " decimal place" + (decimals == 1 ? "" : "s")) + ".");
        }
        if (amount.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) throw bad("The amount is too large.");
    }

    private Currency cashCurrency(String code) {
        Currency ccy = currencies.findById(code).orElseThrow(() -> bad("Unknown currency: " + code + "."));
        if (ccy.isFund() || ccy.getMinorUnits() == null) throw bad(code + " cannot be used for cash.");
        return ccy;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
