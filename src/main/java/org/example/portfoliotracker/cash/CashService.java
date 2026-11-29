package org.example.portfoliotracker.cash;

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
import java.util.Locale;

@Service
@Transactional
public class CashService {

    private final PortfolioService portfolios;
    private final CashBalanceRepository cashBalances;
    private final TransactionRepository transactions;

    public CashService(PortfolioService portfolios, CashBalanceRepository cashBalances,
                       TransactionRepository transactions) {
        this.portfolios = portfolios;
        this.cashBalances = cashBalances;
        this.transactions = transactions;
    }

    /**
     * Records a DEPOSIT (positive amount) or WITHDRAWAL (negative amount) and moves the cash balance as of the
     * date. A portfolio holds its cash in one currency. Nothing is written if the request is rejected.
     */
    public CashDto create(String username, CashRequest req) {
        portfolios.lockOwned(username, req.portfolioId());   // 404 unless it is the user's; serialises changes

        BigDecimal amount = req.amount();
        LocalDate date = req.date();
        String currency = req.currency().toUpperCase(Locale.ROOT);
        if (amount.signum() == 0) {
            throw bad("Amount cannot be zero.");
        }
        if (amount.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The amount is too large.");
        }

        CashBalance latest = cashBalances.findFirstByPortfolioIdOrderByAsOfDateDesc(req.portfolioId()).orElse(null);
        if (latest != null) {
            if (date.isBefore(latest.getAsOfDate())) {
                throw bad("The date cannot be before the latest cash balance date (" + latest.getAsOfDate() + ").");
            }
            if (latest.getCurrency() != null && !latest.getCurrency().equals(currency)) {
                throw bad("This portfolio holds its cash in " + latest.getCurrency() + ", not " + currency + ".");
            }
        }
        BigDecimal newBalance = (latest == null ? BigDecimal.ZERO : latest.getBalance()).add(amount);
        if (newBalance.signum() < 0) {
            throw bad("Insufficient cash: the withdrawal would leave a balance of " + newBalance.toPlainString() + ".");
        }
        if (newBalance.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The resulting cash balance is too large.");
        }

        if (latest != null && latest.getAsOfDate().equals(date)) {
            latest.setBalance(newBalance);
            latest.setCurrency(currency);
        } else {
            cashBalances.save(new CashBalance(req.portfolioId(), date, newBalance, currency));
        }
        String type = amount.signum() > 0 ? PortfolioTransaction.TYPE_DEPOSIT : PortfolioTransaction.TYPE_WITHDRAWAL;
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), date, null,
                null, type, null, null, null, null, amount, currency, newBalance));
        return new CashDto(tx.getId(), req.portfolioId(), date, type, amount, currency, newBalance);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
