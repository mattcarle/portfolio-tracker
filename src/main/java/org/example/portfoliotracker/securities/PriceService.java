package org.example.portfoliotracker.securities;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Looks up a security's closing prices at Yahoo Finance. Nothing is stored. */
@Service
public class PriceService {

    /** Longest range of dates one request may cover. */
    static final int MAX_DAYS = 3660;

    private final SecurityRepository securities;
    private final YahooFinanceClient yahoo;

    public PriceService(SecurityRepository securities, YahooFinanceClient yahoo) {
        this.securities = securities;
        this.yahoo = yahoo;
    }

    /**
     * Closing prices for the dates from..to inclusive (use the same date twice for a single day). Days without
     * trading are absent, so a single non-trading day gives an empty list. Throws RestClientException if Yahoo
     * cannot be reached.
     */
    public SecurityPricesDto closingPrices(long securityId, LocalDate from, LocalDate to) {
        // no database transaction here: it would stay open during the call to Yahoo
        Security security = securities.findWithIdentifiersById(securityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Security not found."));
        String symbol = security.identifier(IdentifierType.TICKER);
        if (symbol == null) {
            throw bad("The security has no ticker symbol, so its price cannot be looked up.");
        }
        if (to.isBefore(from)) {
            throw bad("The end date cannot be before the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw bad("Ask for at most " + MAX_DAYS + " days at a time.");
        }

        YahooFinanceClient.ClosingPrices fetched = yahoo.closingPrices(symbol, from, to);

        // Yahoo quotes some markets in a minor unit (pence); the divisor converts to the security's currency
        BigDecimal divisor = BigDecimal.valueOf(security.getPriceDivisor());
        List<PriceDto> prices = fetched.closes().stream()
                .map(c -> new PriceDto(c.date(), c.close().divide(divisor, 6, RoundingMode.HALF_UP)))
                .toList();
        return new SecurityPricesDto(security.getId(), symbol, security.getCurrency(), security.getPriceDivisor(),
                prices);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
