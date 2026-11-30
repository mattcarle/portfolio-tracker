package org.example.portfoliotracker.cash;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.trades.CashBalance;
import org.example.portfoliotracker.trades.CashBalanceRepository;
import org.example.portfoliotracker.trades.PortfolioTransaction;
import org.example.portfoliotracker.trades.TransactionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class CashService {

    private final PortfolioService portfolios;
    private final CashBalanceRepository cashBalances;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;

    public CashService(PortfolioService portfolios, CashBalanceRepository cashBalances,
                       TransactionRepository transactions, CurrencyRepository currencies) {
        this.currencies = currencies;
        this.portfolios = portfolios;
        this.cashBalances = cashBalances;
        this.transactions = transactions;
    }

    /**
     * Records a DEPOSIT (positive amount) or WITHDRAWAL (negative amount) and moves the cash balance as of the
     * date, in the given currency (a portfolio keeps a separate balance per currency). Nothing is written if the request is rejected.
     */
    public CashDto create(String username, CashRequest req) {
        portfolios.lockOwned(username, req.portfolioId());   // 404 unless it is the user's; serialises changes

        BigDecimal amount = req.amount();
        LocalDate date = req.date();
        String currency = req.currency().toUpperCase(Locale.ROOT);
        Currency ccy = currencies.findById(currency)
                .orElseThrow(() -> bad("Unknown currency: " + currency + "."));
        // same rule as GET /api/currencies: ordinary currencies only (not funds, metals, SDR, ...)
        if (ccy.isFund() || ccy.getMinorUnits() == null) {
            throw bad(currency + " cannot be used for cash.");
        }
        if (amount.signum() == 0) {
            throw bad("Amount cannot be zero.");
        }
        // precision follows the currency's minor units (2 for USD, 0 for JPY, 3 for KWD, ...)
        int decimals = ccy.getMinorUnits();
        if (amount.stripTrailingZeros().scale() > decimals) {
            throw bad(currency + " amounts allow " + (decimals == 0 ? "whole numbers only"
                    : "up to " + decimals + " decimal place" + (decimals == 1 ? "" : "s")) + ".");
        }
        if (amount.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The amount is too large.");
        }

        // each currency has its own balance
        CashBalance latest = cashBalances
                .findFirstByPortfolioIdAndCurrencyOrderByAsOfDateDesc(req.portfolioId(), currency).orElse(null);
        if (latest != null && date.isBefore(latest.getAsOfDate())) {
            throw bad("The date cannot be before the latest " + currency + " cash balance date ("
                    + latest.getAsOfDate() + ").");
        }
        BigDecimal newBalance = (latest == null ? BigDecimal.ZERO : latest.getBalance()).add(amount);
        if (newBalance.signum() < 0) {
            throw bad("Insufficient " + currency + " cash: the withdrawal would leave a balance of "
                    + newBalance.toPlainString() + ".");
        }
        if (newBalance.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The resulting cash balance is too large.");
        }

        if (latest != null && latest.getAsOfDate().equals(date)) {
            latest.setBalance(newBalance);
        } else {
            cashBalances.save(new CashBalance(req.portfolioId(), date, newBalance, currency));
        }
        String description = req.description() == null || req.description().isBlank() ? null : req.description().trim();
        String type = amount.signum() > 0 ? PortfolioTransaction.TYPE_DEPOSIT : PortfolioTransaction.TYPE_WITHDRAWAL;
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), date, null,
                null, type, description, null, null, null, amount, currency, newBalance));
        return new CashDto(tx.getId(), req.portfolioId(), date, type, amount, currency, newBalance, description);
    }

    /**
     * The portfolio's latest cash balance in each currency and its most recent deposits and withdrawals
     * (404 if not the user's).
     */
    @Transactional(readOnly = true)
    public CashSummaryDto summary(String username, long portfolioId) {
        portfolios.get(username, portfolioId);
        List<CashSummaryDto.Balance> balances = cashBalances.findLatestPerCurrency(portfolioId).stream()
                .map(b -> new CashSummaryDto.Balance(b.getAsOfDate(), b.getBalance(), b.getCurrency()))
                .toList();
        List<CashDto> transactions = this.transactions
                .findTop100ByPortfolioIdAndTypeInOrderByDateDescIdDesc(portfolioId,
                        List.of(PortfolioTransaction.TYPE_DEPOSIT, PortfolioTransaction.TYPE_WITHDRAWAL))
                .stream()
                .map(t -> new CashDto(t.getId(), t.getPortfolioId(), t.getDate(), t.getType(), t.getCashAmount(),
                        t.getCurrency(), t.getRunningBalance(), t.getDescription()))
                .toList();
        return new CashSummaryDto(balances, transactions);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
