package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.holdings.AverageCost;
import org.example.portfoliotracker.holdings.HoldingLedger;
import org.example.portfoliotracker.portfolios.Portfolio;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class TransferService {

    private final PortfolioService portfolios;
    private final CashLedger cashLedger;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;
    private final HoldingLedger holdingLedger;
    private final SecurityRepository securities;

    public TransferService(PortfolioService portfolios, CashLedger cashLedger, TransactionRepository transactions,
                           CurrencyRepository currencies, HoldingLedger holdingLedger, SecurityRepository securities) {
        this.holdingLedger = holdingLedger;
        this.securities = securities;
        this.portfolios = portfolios;
        this.cashLedger = cashLedger;
        this.transactions = transactions;
        this.currencies = currencies;
    }

    /**
     * Moves cash in one currency between two of the user's portfolios: a TRANSFER_INTERNAL_CASH transaction of -amount in the
     * "from" portfolio and one of +amount in the "to" portfolio, each moving that portfolio's cash balance from the
     * transfer date onwards (the date may be in the past). Rejected (400) if the amount exceeds what the "from"
     * portfolio has, on the date or on any later date. Nothing is written if the transfer is rejected.
     */
    public TransferDto create(String username, TransferRequest req) {
        if (req.fromPortfolioId().equals(req.toPortfolioId())) {
            throw bad("Choose a different portfolio to transfer to.");
        }
        Portfolio[] pair = lockBoth(username, req.fromPortfolioId(), req.toPortfolioId());
        Portfolio from = pair[0];
        Portfolio to = pair[1];
        if (req.settlementDate() != null && req.settlementDate().isBefore(req.date())) {
            throw bad("The settlement date cannot be before the date.");
        }
        String currency = req.currency().toUpperCase(Locale.ROOT);
        Currency ccy = currencies.findById(currency).orElseThrow(() -> bad("Unknown currency: " + currency + "."));
        if (ccy.isFund() || ccy.getMinorUnits() == null) {
            throw bad(currency + " cannot be used for cash.");
        }
        BigDecimal amount = req.amount();
        if (amount.signum() <= 0) {
            throw bad("The amount must be greater than zero.");
        }
        int decimals = ccy.getMinorUnits();
        if (amount.stripTrailingZeros().scale() > decimals) {
            throw bad(currency + " amounts allow " + (decimals == 0 ? "whole numbers only"
                    : "up to " + decimals + " decimal place" + (decimals == 1 ? "" : "s")) + ".");
        }
        if (amount.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The amount is too large.");
        }

        // takes the cash out first: this rejects the transfer if the "from" portfolio does not have it
        BigDecimal fromBalance;
        try {
            fromBalance = cashLedger.apply(from.getId(), currency, req.date(), amount.negate());
        } catch (ResponseStatusException e) {
            throw bad("Cannot transfer " + amount.toPlainString() + " " + currency + " from " + from.getName() + ": "
                    + e.getReason());
        }
        BigDecimal toBalance = cashLedger.apply(to.getId(), currency, req.date(), amount);

        String reference = blankToNull(req.reference());
        PortfolioTransaction out = transactions.saveAndFlush(new PortfolioTransaction(from.getId(), req.date(), null,
                req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER_INTERNAL_CASH,
                description(req, "Transfer to " + to.getName()), null, null, reference, amount.negate(), currency,
                fromBalance));
        PortfolioTransaction in = transactions.saveAndFlush(new PortfolioTransaction(to.getId(), req.date(), null,
                req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER_INTERNAL_CASH,
                description(req, "Transfer from " + from.getName()), null, null, reference, amount, currency,
                toBalance));
        out.setLinkedTransactionId(in.getId());
        in.setLinkedTransactionId(out.getId());
        transactions.flush();
        return new TransferDto(out.getId(), in.getId(), from.getId(), to.getId(), req.date(), req.settlementDate(),
                amount, currency, fromBalance, toBalance);
    }

    /**
     * Moves the whole holding of a security from one of the user's portfolios to another: the quantity the "from"
     * portfolio holds on the date leaves it on that date and arrives in the "to" portfolio the same day. Each portfolio gets a
     * TRANSFER_INTERNAL_HOLDING transaction with the quantity (negative leaving, positive arriving) and no cash. The units carry their cost: both
     * transactions have as price the average cost per unit in the "from" portfolio on the date (null if it has no
     * trades to work it out from), so that the book value of the holding goes with it. The date may be in the past.
     * Rejected (400) if the "from" portfolio holds none of the security on the date, or if taking the quantity
     * out would leave a later sale short. Nothing is written if the transfer is rejected.
     */
    public HoldingTransferDto createHolding(String username, HoldingTransferRequest req) {
        Portfolio[] pair = lockBoth(username, req.fromPortfolioId(), req.toPortfolioId());
        Portfolio from = pair[0];
        Portfolio to = pair[1];
        if (req.settlementDate() != null && req.settlementDate().isBefore(req.date())) {
            throw bad("The settlement date cannot be before the date.");
        }
        Security security = securities.findById(req.securityId()).orElseThrow(() -> bad("The security does not exist."));
        if (security.getCurrency() == null) {
            throw bad("The security has no currency.");
        }
        String currency = security.getCurrency().trim().toUpperCase(Locale.ROOT);
        BigDecimal quantity = holdingLedger.quantityHeld(from.getId(), security.getId(), req.date());
        if (quantity.signum() <= 0) {
            throw bad(from.getName() + " holds no " + security.getName() + " on " + req.date() + ".");
        }

        // the average cost per unit in the "from" portfolio, which the units keep
        BigDecimal cost = AverageCost.bookValues(transactions.findTrades(from.getId(), List.of(security.getId()), req.date()))
                .get(security.getId());
        BigDecimal price = cost == null ? null : cost.divide(quantity, 6, RoundingMode.HALF_UP);

        // takes the quantity out first: this rejects the transfer if a later sale would be left short
        holdingLedger.apply(from.getId(), security, req.date(), quantity.negate());
        holdingLedger.apply(to.getId(), security, req.date(), quantity);

        String reference = blankToNull(req.reference());
        String fallbackOut = "Transfer to " + to.getName();
        String fallbackIn = "Transfer from " + from.getName();
        String description = req.description() == null || req.description().isBlank() ? null : req.description().trim();
        // no cash moves; the running balance is worked out below, from the cash amounts of the portfolio's transactions
        PortfolioTransaction out = transactions.saveAndFlush(new PortfolioTransaction(from.getId(), req.date(),
                security.getId(), req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER_INTERNAL_HOLDING,
                description == null ? fallbackOut : description, quantity.negate(), price, reference,
                BigDecimal.ZERO, currency, BigDecimal.ZERO));
        PortfolioTransaction in = transactions.saveAndFlush(new PortfolioTransaction(to.getId(), req.date(),
                security.getId(), req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER_INTERNAL_HOLDING,
                description == null ? fallbackIn : description, quantity, price, reference,
                BigDecimal.ZERO, currency, BigDecimal.ZERO));
        out.setLinkedTransactionId(in.getId());
        in.setLinkedTransactionId(out.getId());
        transactions.flush();
        cashLedger.recomputeRunningBalances(from.getId(), currency);
        cashLedger.recomputeRunningBalances(to.getId(), currency);
        return new HoldingTransferDto(out.getId(), in.getId(), from.getId(), to.getId(), security.getId(), req.date(),
                req.settlementDate(), quantity, price);
    }

    /** Locks both portfolios, lowest id first so that two opposite transfers cannot deadlock (404 unless the user's); returns [from, to]. */
    private Portfolio[] lockBoth(String username, Long fromId, Long toId) {
        if (fromId.equals(toId)) {
            throw bad("Choose a different portfolio to transfer to.");
        }
        Portfolio from;
        Portfolio to;
        if (fromId < toId) {
            from = portfolios.lockOwned(username, fromId);
            to = portfolios.lockOwned(username, toId);
        } else {
            to = portfolios.lockOwned(username, toId);
            from = portfolios.lockOwned(username, fromId);
        }
        return new Portfolio[] {from, to};
    }

    private static String description(TransferRequest req, String fallback) {
        return req.description() == null || req.description().isBlank() ? fallback : req.description().trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
