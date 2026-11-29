package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.holdings.Holding;
import org.example.portfoliotracker.holdings.HoldingRepository;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;

@Service
@Transactional
public class TradeService {

    private final PortfolioService portfolios;
    private final SecurityRepository securities;
    private final HoldingRepository holdings;
    private final CashBalanceRepository cashBalances;
    private final TransactionRepository transactions;

    public TradeService(PortfolioService portfolios, SecurityRepository securities, HoldingRepository holdings,
                        CashBalanceRepository cashBalances, TransactionRepository transactions) {
        this.portfolios = portfolios;
        this.securities = securities;
        this.holdings = holdings;
        this.cashBalances = cashBalances;
        this.transactions = transactions;
    }

    /**
     * Records a trade in one database transaction: a BUY (positive quantity) or SELL (negative) row in the transaction table, the holding
     * created or adjusted, and the cash balance as of the trade date moved by -(quantity x price).
     * Nothing is written if the trade is rejected.
     */
    public TradeDto create(String username, TradeRequest req) {
        // Locks the portfolio so concurrent trades in it are applied one at a time.
        portfolios.lockOwned(username, req.portfolioId());
        Security security = securities.findById(req.securityId())
                .orElseThrow(() -> bad("The security does not exist."));

        BigDecimal quantity = req.quantity();
        LocalDate date = req.date();
        if (quantity.signum() == 0) {
            throw bad("Quantity cannot be zero.");
        }
        if (req.settlementDate() != null && req.settlementDate().isBefore(date)) {
            throw bad("The settlement date cannot be before the trade date.");
        }
        // positive quantity buys (cash out), negative sells (cash in)
        BigDecimal cashAmount = quantity.multiply(req.price()).negate().setScale(4, RoundingMode.HALF_UP);
        if (cashAmount.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The trade value is too large.");
        }

        // --- holding ---
        Holding holding = holdings.findByPortfolioIdAndSecurity_IdAndToDateIsNull(req.portfolioId(), security.getId())
                .orElse(null);
        if (holding == null) {
            if (quantity.signum() < 0) {
                throw bad("Cannot sell: the portfolio holds none of this security.");
            }
        } else {
            if (date.isBefore(holding.getFromDate())) {
                throw bad("The trade date cannot be before the holding's start date (" + holding.getFromDate() + ").");
            }
            if (quantity.signum() < 0 && quantity.negate().compareTo(holding.getQuantity()) > 0) {
                throw bad("Cannot sell " + quantity.negate().stripTrailingZeros().toPlainString()
                        + ": only " + holding.getQuantity().stripTrailingZeros().toPlainString() + " held.");
            }
        }

        // --- cash: settled from the portfolio's balance in the security's currency ---
        if (security.getCurrency() == null) {
            throw bad("The security has no currency, so the cash for the trade cannot be determined.");
        }
        String currency = security.getCurrency().toUpperCase(Locale.ROOT);
        CashBalance latest = cashBalances
                .findFirstByPortfolioIdAndCurrencyOrderByAsOfDateDesc(req.portfolioId(), currency).orElse(null);
        if (latest != null && date.isBefore(latest.getAsOfDate())) {
            throw bad("The trade date cannot be before the latest " + currency + " cash balance date ("
                    + latest.getAsOfDate() + ").");
        }
        BigDecimal newBalance = (latest == null ? BigDecimal.ZERO : latest.getBalance()).add(cashAmount);
        if (newBalance.signum() < 0) {
            throw bad("Insufficient " + currency + " cash: the trade would leave a balance of "
                    + newBalance.toPlainString() + ".");
        }
        if (newBalance.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The resulting cash balance is too large.");
        }

        // --- apply ---
        if (holding == null) {
            holding = holdings.save(new Holding(req.portfolioId(), security, date, quantity));
        } else {
            holding.adjust(quantity, date);
        }
        if (latest != null && latest.getAsOfDate().equals(date)) {
            latest.setBalance(newBalance);
        } else {
            cashBalances.save(new CashBalance(req.portfolioId(), date, newBalance, currency));
        }
        String type = quantity.signum() > 0 ? PortfolioTransaction.TYPE_BUY : PortfolioTransaction.TYPE_SELL;
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), date,
                security.getId(), req.settlementDate(), type, blankToNull(req.description()),
                quantity, req.price(), blankToNull(req.reference()), cashAmount, currency, newBalance));

        return new TradeDto(tx.getId(), req.portfolioId(), security.getId(), date, req.settlementDate(), quantity,
                req.price(), blankToNull(req.description()), blankToNull(req.reference()), cashAmount, currency,
                newBalance, holding.getQuantity());
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
