package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.holdings.HoldingLedger;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.example.portfoliotracker.securities.SecurityTradedEvent;
import org.springframework.context.ApplicationEventPublisher;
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
    private final HoldingLedger holdingLedger;
    private final CashLedger cashLedger;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;
    private final ApplicationEventPublisher events;

    public TradeService(PortfolioService portfolios, SecurityRepository securities, HoldingLedger holdingLedger,
                        CashLedger cashLedger, TransactionRepository transactions, CurrencyRepository currencies,
                        ApplicationEventPublisher events) {
        this.currencies = currencies;
        this.events = events;
        this.portfolios = portfolios;
        this.securities = securities;
        this.holdingLedger = holdingLedger;
        this.cashLedger = cashLedger;
        this.transactions = transactions;
    }

    /**
     * Records a trade in one database transaction: a BUY (positive quantity) or SELL (negative) row in the
     * transaction table, the holding history updated from the trade date, and the cash balance moved by
     * -(quantity x price), rounded to the currency's minor units, from the trade date. The trade may be dated in the past. The returned balance and
     * holding quantity are as at the end of the trade date. Nothing is written if the trade is rejected.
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

        // --- cash: settled from the portfolio's balance in the security's currency ---
        if (security.getCurrency() == null) {
            throw bad("The security has no currency, so the cash for the trade cannot be determined.");
        }
        String currency = security.getCurrency().toUpperCase(Locale.ROOT);
        Currency ccy = currencies.findById(currency).orElseThrow(() -> bad("Unknown currency: " + currency + "."));
        if (ccy.isFund() || ccy.getMinorUnits() == null) {
            throw bad(currency + " cannot be used for cash.");
        }
        // positive quantity buys (cash out), negative sells (cash in); rounded to the currency's minor units
        BigDecimal cashAmount = quantity.multiply(req.price()).negate()
                .setScale(ccy.getMinorUnits(), RoundingMode.HALF_UP);
        if (cashAmount.abs().compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The trade value is too large.");
        }

        // A transfer in or out moves the holding like a buy or sell, but no cash.
        boolean external = req.type() != null;
        if (external) {
            boolean in = PortfolioTransaction.TYPE_TRANSFER_IN.equals(req.type());
            if (in != (quantity.signum() > 0)) {
                throw bad(in ? "A transfer in needs a positive quantity." : "A transfer out needs a negative quantity.");
            }
            cashAmount = BigDecimal.ZERO.setScale(ccy.getMinorUnits());
        }

        // Both ledgers reject the trade (400) if a sell exceeds the holding or cash would go negative on any
        // date; the surrounding database transaction then undoes whatever was already applied.
        BigDecimal holdingQuantity = holdingLedger.apply(req.portfolioId(), security, date, quantity);
        BigDecimal newBalance = external ? BigDecimal.ZERO : cashLedger.apply(req.portfolioId(), currency, date, cashAmount);

        String type = external ? req.type()
                : quantity.signum() > 0 ? PortfolioTransaction.TYPE_BUY : PortfolioTransaction.TYPE_SELL;
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), date,
                security.getId(), req.settlementDate(), type, blankToNull(req.description()),
                quantity, req.price(), blankToNull(req.reference()), cashAmount, currency, newBalance));
        if (external) {
            // no cash moved: the running balance is the one the cash amounts before it add up to
            cashLedger.recomputeRunningBalances(req.portfolioId(), currency);
            newBalance = tx.getRunningBalance();
        }

        // handled after this transaction commits: fills the price table from the trade date onwards
        events.publishEvent(new SecurityTradedEvent(security.getId(), date));

        return new TradeDto(tx.getId(), req.portfolioId(), security.getId(), date, req.settlementDate(), quantity,
                req.price(), blankToNull(req.description()), blankToNull(req.reference()), cashAmount, currency,
                newBalance, holdingQuantity);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
