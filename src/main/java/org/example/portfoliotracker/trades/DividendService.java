package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.SecurityRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

@Service
@Transactional
public class DividendService {

    private final PortfolioService portfolios;
    private final SecurityRepository securities;
    private final CashLedger cashLedger;
    private final TransactionRepository transactions;
    private final CurrencyRepository currencies;

    public DividendService(PortfolioService portfolios, SecurityRepository securities, CashLedger cashLedger,
                           TransactionRepository transactions, CurrencyRepository currencies) {
        this.portfolios = portfolios;
        this.securities = securities;
        this.cashLedger = cashLedger;
        this.transactions = transactions;
        this.currencies = currencies;
    }

    /**
     * Records a DIVIDEND transaction and adds its amount to the portfolio's cash balance in the security's currency
     * from the dividend date onwards (the date may be in the past, which shifts the balances after it). The holding is
     * not touched. Nothing is written if the dividend is rejected.
     */
    public DividendDto create(String username, DividendRequest req) {
        portfolios.lockOwned(username, req.portfolioId());   // 404 unless it is the user's; serialises changes
        Security security = securities.findById(req.securityId()).orElseThrow(() -> bad("The security does not exist."));
        if (req.settlementDate() != null && req.settlementDate().isBefore(req.date())) {
            throw bad("The settlement date cannot be before the date.");
        }
        if (security.getCurrency() == null) {
            throw bad("The security has no currency, so the dividend cannot be paid in cash.");
        }
        String currency = security.getCurrency().toUpperCase(Locale.ROOT);
        Currency ccy = currencies.findById(currency).orElseThrow(() -> bad("Unknown currency: " + currency + "."));
        if (ccy.isFund() || ccy.getMinorUnits() == null) {
            throw bad(currency + " cannot be used for cash.");
        }
        BigDecimal amount = req.amount();
        int decimals = ccy.getMinorUnits();
        if (amount.stripTrailingZeros().scale() > decimals) {
            throw bad(currency + " amounts allow " + (decimals == 0 ? "whole numbers only"
                    : "up to " + decimals + " decimal place" + (decimals == 1 ? "" : "s")) + ".");
        }
        if (amount.compareTo(CashBalance.MAX_AMOUNT) >= 0) {
            throw bad("The amount is too large.");
        }

        BigDecimal newBalance = cashLedger.apply(req.portfolioId(), currency, req.date(), amount);
        PortfolioTransaction tx = transactions.saveAndFlush(new PortfolioTransaction(req.portfolioId(), req.date(),
                security.getId(), req.settlementDate(), PortfolioTransaction.TYPE_DIVIDEND,
                blankToNull(req.description()), null, null, blankToNull(req.reference()), amount, currency, newBalance));
        return new DividendDto(tx.getId(), req.portfolioId(), security.getId(), req.date(), req.settlementDate(),
                amount, currency, newBalance, blankToNull(req.description()), blankToNull(req.reference()));
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
