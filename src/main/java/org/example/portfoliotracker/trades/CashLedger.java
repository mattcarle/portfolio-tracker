package org.example.portfoliotracker.trades;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Keeps a portfolio's cash history, one balance per currency per date (the balance at the end of that day,
 * so several movements on one day share a row). A movement changes the balance from its date onwards, so it
 * may be dated in the past: balances and transaction running balances after it shift too, and the movement
 * is rejected if any balance would go negative.
 */
@Component
@Transactional
public class CashLedger {

    private final CashBalanceRepository balances;
    private final TransactionRepository transactions;

    public CashLedger(CashBalanceRepository balances, TransactionRepository transactions) {
        this.balances = balances;
        this.transactions = transactions;
    }

    /**
     * Adds amount (negative to take cash out) to the portfolio's balance in a currency from date onwards.
     *
     * @return the balance at the end of date once the movement is applied
     * @throws ResponseStatusException 400 if any balance would be negative (or too large)
     */
    public BigDecimal apply(long portfolioId, String currency, LocalDate date, BigDecimal amount) {
        BigDecimal before = balances
                .findFirstByPortfolioIdAndCurrencyAndAsOfDateLessThanOrderByAsOfDateDesc(portfolioId, currency, date)
                .map(CashBalance::getBalance).orElse(BigDecimal.ZERO);
        List<CashBalance> fromDate = balances
                .findByPortfolioIdAndCurrencyAndAsOfDateGreaterThanEqualOrderByAsOfDateAsc(portfolioId, currency, date);
        CashBalance onDate = !fromDate.isEmpty() && fromDate.get(0).getAsOfDate().equals(date) ? fromDate.get(0) : null;
        List<CashBalance> later = onDate == null ? fromDate : fromDate.subList(1, fromDate.size());

        BigDecimal newOnDate = (onDate == null ? before : onDate.getBalance()).add(amount);
        check(newOnDate, currency, date);
        for (CashBalance b : later) {
            check(b.getBalance().add(amount), currency, b.getAsOfDate());
        }

        if (onDate == null) {
            balances.save(new CashBalance(portfolioId, date, newOnDate, currency));
        } else {
            onDate.setBalance(newOnDate);
        }
        for (CashBalance b : later) {
            b.setBalance(b.getBalance().add(amount));
        }
        if (!later.isEmpty()) {
            transactions.shiftRunningBalances(portfolioId, currency, date, amount);
        }
        return newOnDate;
    }

    /**
     * Recalculates the running balance of every transaction of the portfolio in a currency, as the sum of the
     * cash amounts up to and including it in the order they happened (by date, then id). Used after a
     * transaction is edited or deleted.
     */
    public void recomputeRunningBalances(long portfolioId, String currency) {
        BigDecimal running = BigDecimal.ZERO;
        for (PortfolioTransaction t : transactions.findByPortfolioIdAndCurrencyOrderByDateAscIdAsc(portfolioId, currency)) {
            running = running.add(t.getCashAmount());
            t.setRunningBalance(running);
        }
    }

    private static void check(BigDecimal balance, String currency, LocalDate date) {
        if (balance.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Insufficient " + currency
                    + " cash: the balance would be " + balance.toPlainString() + " on " + date + ".");
        }
        if (balance.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The resulting cash balance is too large.");
        }
    }
}
