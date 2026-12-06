package org.example.portfoliotracker.securities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Looks up a security's closing prices at Yahoo Finance, then FT.com for the days Yahoo has none. Nothing is stored. */
@Service
public class PriceService {

    private static final Logger log = LoggerFactory.getLogger(PriceService.class);

    /** Longest range of dates one request may cover. */
    static final int MAX_DAYS = 3660;

    private final SecurityRepository securities;
    private final YahooFinanceClient yahoo;
    private final FtClient ft;

    public PriceService(SecurityRepository securities, YahooFinanceClient yahoo, FtClient ft) {
        this.securities = securities;
        this.yahoo = yahoo;
        this.ft = ft;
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

        // Yahoo first: it has the full precision. FT.com only fills the days Yahoo has no price for.
        PriceSource.ClosingPrices fetched = yahoo.closingPrices(symbol, from, to);
        // Yahoo quotes some markets in a minor unit (pence); the divisor converts to the security's currency
        BigDecimal divisor = BigDecimal.valueOf(security.getPriceDivisor());
        TreeMap<LocalDate, PriceDto> byDate = new TreeMap<>();
        for (PriceSource.DailyClose c : fetched.closes()) {
            byDate.put(c.date(), new PriceDto(c.date(), c.close().divide(divisor, 6, RoundingMode.HALF_UP),
                    Price.SOURCE_YAHOO));
        }
        fillFromFt(security, from, to, byDate);
        List<PriceDto> prices = new ArrayList<>(byDate.values());
        return new SecurityPricesDto(security.getId(), symbol, security.getCurrency(), security.getPriceDivisor(),
                prices);
    }

    /**
     * Adds FT.com's prices for the days in from..to (up to today) that Yahoo has none for, if there are any such
     * weekdays. FT is asked by ISIN and currency; a security without an ISIN, or one FT does not know, adds
     * nothing, and neither does FT being unreachable (Yahoo's prices stand).
     */
    private void fillFromFt(Security security, LocalDate from, LocalDate to, TreeMap<LocalDate, PriceDto> byDate) {
        String isin = security.identifier(IdentifierType.ISIN);
        if (isin == null || security.getCurrency() == null) return;
        LocalDate until = to.isAfter(LocalDate.now()) ? LocalDate.now() : to;
        boolean gap = false;
        for (LocalDate d = from; !d.isAfter(until) && !gap; d = d.plusDays(1)) {
            gap = d.getDayOfWeek().getValue() <= 5 && !byDate.containsKey(d);
        }
        if (!gap) return;
        try {
            PriceSource.ClosingPrices ft = this.ft.closingPrices(isin + ":" + security.getCurrency().trim(), from, to);
            // FT reports the currency it quotes in: a minor unit (GBX) needs the divisor, the currency itself does not
            BigDecimal divisor = security.getCurrency().trim().equalsIgnoreCase(ft.currency())
                    ? BigDecimal.ONE : BigDecimal.valueOf(security.getPriceDivisor());
            for (PriceSource.DailyClose c : ft.closes()) {
                byDate.putIfAbsent(c.date(), new PriceDto(c.date(), c.close().divide(divisor, 6, RoundingMode.HALF_UP),
                        Price.SOURCE_FT));
            }
        } catch (RuntimeException e) {
            log.warn("Could not get FT prices for security {}: {}", security.getId(), e.toString());
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
