package org.example.portfoliotracker.cash;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.Portfolio;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.trades.CashBalance;
import org.example.portfoliotracker.trades.CashBalanceRepository;
import org.example.portfoliotracker.trades.CashLedger;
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
    private final CashLedger cashLedger;

    public CashService(PortfolioService portfolios, CashBalanceRepository cashBalances,
                       TransactionRepository transactions, CurrencyRepository currencies, CashLedger cashLedger) {
        this.currencies = currencies;
        this.cashLedger = cashLedger;
        this.portfolios = portfolios;
        this.cashBalances = cashBalances;
        this.transactions = transactions;
    }

    /**
     * Records a DEPOSIT (positive amount), WITHDRAWAL (negative amount) or INTEREST (positive amount, type given) and moves the cash balance as of the
     * date onwards, in the given currency (a portfolio keeps a separate balance history per currency). The date may
     * be in the past. Nothing is written if the request is rejected.
     */
    public CashDto create(String username, CashRequest req) {
        Portfolio portfolio = portfolios.lockOwned(username, req.portfolioId());   // 404 unless it is the user's; serialises changes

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
        if (req.settlementDate() != null && req.settlementDate().isBefore(date)) {
            throw bad("The settlement date cannot be before the date.");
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

        // each currency has its own balance history; rejects the movement if any balance would go negative
        BigDecimal newBalance = cashLedger.apply(req.portfolioId(), currency, date, amount);

        String description = req.description() == null || req.description().isBlank() ? null : req.description().trim();
        boolean interest = req.type() != null;
        if (interest && amount.signum() < 0) {
            throw bad("Interest must be a positive amount.");
        }
        String type = interest ? PortfolioTransaction.TYPE_INTEREST
                : amount.signum() > 0 ? PortfolioTransaction.TYPE_DEPOSIT : PortfolioTransaction.TYPE_WITHDRAWAL;
        String reference = req.reference() == null || req.reference().isBlank() ? null : req.reference().trim();
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), date, null,
                req.settlementDate(), type, description, null, null, reference, amount, currency, newBalance));
        return new CashDto(tx.getId(), req.portfolioId(), portfolio.getName(), date, type, amount, currency, newBalance, description);
    }

    /**
     * The cash position of the portfolio and of all its sub-portfolios (404 if the portfolio is not the user's):
     * the latest balance in each currency of each of them and their most recent deposits and withdrawals.
     */
    @Transactional(readOnly = true)
    public CashSummaryDto summary(String username, long portfolioId) {
        return summary(username, portfolioId, null);
    }

    /** As {@link #summary(String, long)}, but with the balances in force on {@code asOfDate} (null: the latest). */
    @Transactional(readOnly = true)
    public CashSummaryDto summary(String username, long portfolioId, LocalDate asOfDate) {
        portfolios.getActive(username, portfolioId);
        LocalDate asOf = asOfDate == null ? LocalDate.of(9999, 12, 31) : asOfDate;
        List<CashSummaryDto.Balance> balances = cashBalances.findUnderPortfolioAsOf(portfolioId, asOf).stream()
                .map(b -> new CashSummaryDto.Balance(b.getPortfolioId(), b.getPortfolioName(), b.getAsOfDate(),
                        b.getBalance(), b.getCurrency()))
                .toList();
        List<CashDto> transactions = this.transactions.findRecentCashUnderPortfolio(portfolioId).stream()
                .map(t -> new CashDto(t.getId(), t.getPortfolioId(), t.getPortfolioName(), t.getDate(), t.getType(),
                        t.getCashAmount(), t.getCurrency(), t.getRunningBalance(), t.getDescription()))
                .toList();
        return new CashSummaryDto(balances, transactions);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
