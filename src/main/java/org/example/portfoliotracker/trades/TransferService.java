package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.Portfolio;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Locale;

@Service
@Transactional
public class TransferService {

    private final PortfolioService portfolios;
    private final CashLedger cashLedger;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;

    public TransferService(PortfolioService portfolios, CashLedger cashLedger, TransactionRepository transactions,
                           CurrencyRepository currencies) {
        this.portfolios = portfolios;
        this.cashLedger = cashLedger;
        this.transactions = transactions;
        this.currencies = currencies;
    }

    /**
     * Moves cash in one currency between two of the user's portfolios: a TRANSFER transaction of -amount in the
     * "from" portfolio and one of +amount in the "to" portfolio, each moving that portfolio's cash balance from the
     * transfer date onwards (the date may be in the past). Rejected (400) if the amount exceeds what the "from"
     * portfolio has, on the date or on any later date. Nothing is written if the transfer is rejected.
     */
    public TransferDto create(String username, TransferRequest req) {
        if (req.fromPortfolioId().equals(req.toPortfolioId())) {
            throw bad("Choose a different portfolio to transfer to.");
        }
        // lock both portfolios, lowest id first so that two opposite transfers cannot deadlock (404 unless the user's)
        Portfolio from;
        Portfolio to;
        if (req.fromPortfolioId() < req.toPortfolioId()) {
            from = portfolios.lockOwned(username, req.fromPortfolioId());
            to = portfolios.lockOwned(username, req.toPortfolioId());
        } else {
            to = portfolios.lockOwned(username, req.toPortfolioId());
            from = portfolios.lockOwned(username, req.fromPortfolioId());
        }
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
                req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER,
                description(req, "Transfer to " + to.getName()), null, null, reference, amount.negate(), currency,
                fromBalance));
        PortfolioTransaction in = transactions.saveAndFlush(new PortfolioTransaction(to.getId(), req.date(), null,
                req.settlementDate(), PortfolioTransaction.TYPE_TRANSFER,
                description(req, "Transfer from " + from.getName()), null, null, reference, amount, currency,
                toBalance));
        out.setLinkedTransactionId(in.getId());
        in.setLinkedTransactionId(out.getId());
        transactions.flush();
        return new TransferDto(out.getId(), in.getId(), from.getId(), to.getId(), req.date(), req.settlementDate(),
                amount, currency, fromBalance, toBalance);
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
