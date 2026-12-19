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
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/** Looks up a security's closing prices at Yahoo Finance, and FT.com. Nothing is stored. */
@Service
public class PriceService {

    private static final Logger log = LoggerFactory.getLogger(PriceService.class);

    /** Longest range of dates one request may cover. */
    static final int MAX_DAYS = 3660;

    /** Currency codes FT uses for a minor unit of currency: pence, South African cents, Israeli agorot. */
    private static final java.util.Set<String> MINOR_UNITS = java.util.Set.of("GBX", "GBp", "ZAc", "ZAC", "ILA");

    private final SecurityRepository securities;
    private final YahooFinanceClient yahoo;
    private final FtClient ft;

    public PriceService(SecurityRepository securities, YahooFinanceClient yahoo, FtClient ft) {
        this.securities = securities;
        this.yahoo = yahoo;
        this.ft = ft;
    }

    /**
     * Closing prices for the dates from..to inclusive (use the same date twice for a single day): for each day the
     * price from the security's preferred source if it has one, otherwise the other's, each with its source. Days without trading are absent, so
     * a single non-trading day gives an empty list. Throws RestClientException if Yahoo cannot be reached.
     */
    public SecurityPricesDto closingPrices(long securityId, LocalDate from, LocalDate to) {
        SecurityPricesDto all = allClosingPrices(securityId, from, to);
        String preferred = securities.findById(securityId).map(Security::getPreferredSource).orElse(Price.SOURCE_YAHOO);
        TreeMap<LocalDate, PriceDto> byDate = new TreeMap<>();
        for (PriceDto p : all.prices()) {
            byDate.merge(p.date(), p, (a, b) -> preferred.equals(a.source()) ? a : b);
        }
        return new SecurityPricesDto(all.securityId(), all.symbol(), all.currency(), all.priceDivisor(),
                new ArrayList<>(byDate.values()));
    }

    /**
     * The closing prices of both sources for the dates from..to, oldest first (Yahoo's before FT's for a date that
     * has both), each with its source. Both are always asked: Yahoo for the ticker, FT for the ISIN (none if the
     * security has no ISIN or FT does not know it, or if FT cannot be reached: that is only logged). Throws
     * RestClientException if Yahoo cannot be reached.
     */
    public SecurityPricesDto allClosingPrices(long securityId, LocalDate from, LocalDate to) {
        Security security = checked(securityId, from, to);
        List<PriceDto> prices = new ArrayList<>(yahooPrices(security, from, to));
        prices.addAll(ftPrices(security, from, to));
        prices.sort(Comparator.comparing(PriceDto::date).thenComparing(p -> Price.SOURCE_YAHOO.equals(p.source()) ? 0 : 1));
        return new SecurityPricesDto(security.getId(), security.identifier(IdentifierType.TICKER), security.getCurrency(),
                security.getPriceDivisor(), prices);
    }

    /** The prices of one source ({@link Price#SOURCE_YAHOO} or {@link Price#SOURCE_FT}) for the dates from..to. */
    public List<PriceDto> sourcePrices(long securityId, String source, LocalDate from, LocalDate to) {
        Security security = checked(securityId, from, to);
        return Price.SOURCE_YAHOO.equals(source) ? yahooPrices(security, from, to) : ftPrices(security, from, to);
    }

    /** The security, if it can be looked up and the range is allowed (otherwise 400 or 404). */
    private Security checked(long securityId, LocalDate from, LocalDate to) {
        // no database transaction here: it would stay open during the calls to Yahoo and FT
        Security security = securities.findWithIdentifiersById(securityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Security not found."));
        // a ticker is what Yahoo is asked for, an FT symbol (or an ISIN and currency) what FT is asked for: one will do
        if (security.identifier(IdentifierType.TICKER) == null && ftSymbol(security) == null) {
            throw bad("The security has no ticker symbol, so its price cannot be looked up.");
        }
        if (to.isBefore(from)) {
            throw bad("The end date cannot be before the start date.");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_DAYS) {
            throw bad("Ask for at most " + MAX_DAYS + " days at a time.");
        }
        return security;
    }

    private List<PriceDto> yahooPrices(Security security, LocalDate from, LocalDate to) {
        if (security.identifier(IdentifierType.TICKER) == null) return List.of();   // priced by FT alone
        // Yahoo quotes some markets in a minor unit (pence); the divisor converts to the security's currency
        BigDecimal divisor = BigDecimal.valueOf(security.getPriceDivisor());
        return yahoo.closingPrices(security.identifier(IdentifierType.TICKER), from, to).closes().stream()
                .map(c -> new PriceDto(c.date(), c.close().divide(divisor, 6, RoundingMode.HALF_UP), Price.SOURCE_YAHOO, c.asOf()))
                .toList();
    }

    /**
     * The symbol to ask FT.com for: the security's own FT symbol if it has one, otherwise its ISIN and currency (how
     * FT knows a fund); null if it has neither.
     */
    static String ftSymbol(Security security) {
        String own = security.identifier(IdentifierType.FT);
        if (own != null) return own;
        String isin = security.identifier(IdentifierType.ISIN);
        return isin == null || security.getCurrency() == null ? null : isin + ":" + security.getCurrency().trim();
    }

    /** FT.com's prices, asked by FT symbol; none for a security without one or when FT fails. */
    private List<PriceDto> ftPrices(Security security, LocalDate from, LocalDate to) {
        String symbol = ftSymbol(security);
        if (symbol == null) return List.of();
        try {
            PriceSource.ClosingPrices ft = this.ft.closingPrices(symbol, from, to);
            // FT reports the currency it quotes in, whatever the security's own is: a minor unit (GBX, pence) is
            // divided by 100, the currency itself is not
            BigDecimal divisor = ft.currency() != null && MINOR_UNITS.contains(ft.currency())
                    ? BigDecimal.valueOf(100) : BigDecimal.ONE;
            return ft.closes().stream()
                    .map(c -> new PriceDto(c.date(), c.close().divide(divisor, 6, RoundingMode.HALF_UP), Price.SOURCE_FT, c.asOf()))
                    .toList();
        } catch (RuntimeException e) {
            log.warn("Could not get FT prices for security {}: {}", security.getId(), e.toString());
            return List.of();
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
