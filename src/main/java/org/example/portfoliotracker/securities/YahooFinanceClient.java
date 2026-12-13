package org.example.portfoliotracker.securities;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

/** Thin client for the unofficial, unauthenticated Yahoo Finance search and chart endpoints. */
@Component
public class YahooFinanceClient implements PriceSource {

    public record Quote(String symbol, String name, String type, String exchange) {
    }

    private final RestClient http;

    public YahooFinanceClient() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        // Yahoo rejects requests that lack a browser-like User-Agent.
        this.http = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; PortfolioTracker)")
                .defaultHeader("Accept", "application/json")
                .build();
    }

    public List<Quote> search(String query, int limit) {
        URI uri = UriComponentsBuilder.fromUriString("https://query2.finance.yahoo.com/v1/finance/search")
                .queryParam("q", "{q}")
                .queryParam("quotesCount", limit)
                .queryParam("newsCount", 0)
                .queryParam("listsCount", 0)
                .queryParam("enableFuzzyQuery", false)
                .build(query);
        JsonNode root = http.get().uri(uri).retrieve().body(JsonNode.class);
        List<Quote> out = new ArrayList<>();
        if (root == null) return out;
        for (JsonNode q : root.path("quotes")) {
            String symbol = text(q, "symbol");
            if (symbol == null) continue;
            String name = text(q, "longname");
            if (name == null) name = text(q, "shortname");
            if (name == null) name = symbol;
            String type = text(q, "typeDisp");
            if (type == null) type = text(q, "quoteType");
            String exchange = text(q, "exchDisp");
            if (exchange == null) exchange = text(q, "exchange");
            out.add(new Quote(symbol, name, type, exchange));
        }
        return out;
    }

    /** The search endpoint does not return currency, so read it from the chart metadata. Empty on any failure. */
    public Optional<String> currency(String symbol) {
        try {
            URI uri = UriComponentsBuilder.fromUriString("https://query1.finance.yahoo.com/v8/finance/chart/{symbol}")
                    .queryParam("range", "1d")
                    .queryParam("interval", "1d")
                    .build(symbol);
            JsonNode root = http.get().uri(uri).retrieve().body(JsonNode.class);
            if (root == null) return Optional.empty();
            return Optional.ofNullable(text(root.path("chart").path("result").path(0).path("meta"), "currency"));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * Daily closing prices for the dates from..to inclusive, oldest first. Only days the market traded are
     * returned (no weekends or holidays), and the latest day's close is the last price while it is still
     * trading. Throws RestClientException if Yahoo cannot be reached; an unknown symbol gives no closes.
     */
    @Override
    public ClosingPrices closingPrices(String symbol, LocalDate from, LocalDate to) {
        // pad the window by a day each side: Yahoo bounds are instants, the exchange dates are local
        URI uri = UriComponentsBuilder.fromUriString("https://query1.finance.yahoo.com/v8/finance/chart/{symbol}")
                .queryParam("period1", from.minusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond())
                .queryParam("period2", to.plusDays(2).atStartOfDay(ZoneOffset.UTC).toEpochSecond())
                .queryParam("interval", "1d")
                .build(symbol);
        JsonNode root;
        try {
            root = http.get().uri(uri).retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound e) {
            return new ClosingPrices(null, List.of());   // Yahoo answers 404 for a symbol it does not know
        }
        return parseClosingPrices(root, from, to, isCurrencyPair(symbol));
    }

    /** Yahoo's symbols for currency pairs end in "=X", e.g. GBPUSD=X. */
    static boolean isCurrencyPair(String symbol) {
        return symbol != null && symbol.endsWith("=X");
    }

    /**
     * Yahoo sends single-precision values (278.8500061035156). Prices are rounded to the precision Yahoo displays; a
     * currency rate is rounded to 7 significant digits instead, as the display precision of a pair like JPYGBP (0.0053)
     * would throw away most of it.
     */
    private static BigDecimal rounded(double value, int decimals, boolean currencyPair) {
        BigDecimal v = BigDecimal.valueOf(value);
        return currencyPair ? v.round(new java.math.MathContext(7, RoundingMode.HALF_UP)) : v.setScale(decimals, RoundingMode.HALF_UP);
    }

    /** Reads Yahoo's chart response. Package-private for tests. */
    static ClosingPrices parseClosingPrices(JsonNode root, LocalDate from, LocalDate to) {
        return parseClosingPrices(root, from, to, false);
    }

    static ClosingPrices parseClosingPrices(JsonNode root, LocalDate from, LocalDate to, boolean currencyPair) {
        JsonNode result = root == null ? null : root.path("chart").path("result").path(0);
        if (result == null || result.isMissingNode() || result.isNull()) {
            return new ClosingPrices(null, List.of());
        }
        JsonNode meta = result.path("meta");
        int gmtOffset = meta.path("gmtoffset").asInt(0);                 // exchange time zone, in seconds
        int decimals = meta.path("priceHint").asInt(6);                  // decimals Yahoo shows for this symbol
        JsonNode timestamps = result.path("timestamp");
        JsonNode closes = result.path("indicators").path("quote").path(0).path("close");

        // keyed by date so a repeated day (the latest bar can appear twice) keeps its last value
        TreeMap<LocalDate, BigDecimal> byDate = new TreeMap<>();
        // the time of the latest trade (delayed, or the close once the market has shut) is the as-of time of the
        // latest bar; the other bars are whole days
        long latestTrade = meta.path("regularMarketTime").asLong(0);
        LocalDate latestTradeDate = latestTrade == 0 ? null
                : Instant.ofEpochSecond(latestTrade + gmtOffset).atZone(ZoneOffset.UTC).toLocalDate();
        for (int i = 0; i < timestamps.size(); i++) {
            JsonNode close = closes.path(i);
            LocalDate date = Instant.ofEpochSecond(timestamps.path(i).asLong() + gmtOffset)
                    .atZone(ZoneOffset.UTC).toLocalDate();
            if (date.isBefore(from) || date.isAfter(to)) continue;
            if (!close.isNumber()) {
                // Yahoo sometimes sends the latest bar without a close (London stocks, after the close) although it
                // quotes the price of the latest trade: use that for a bar on the day of the latest trade
                JsonNode quoted = meta.path("regularMarketPrice");
                if (quoted.isNumber() && date.equals(latestTradeDate) && i == timestamps.size() - 1) {
                    byDate.put(date, rounded(quoted.asDouble(), decimals, currencyPair));
                }
                continue;                                                 // no trading data for that bar
            }
            byDate.put(date, rounded(close.asDouble(), decimals, currencyPair));
        }
        List<DailyClose> out = new ArrayList<>();
        byDate.forEach((date, close) -> out.add(new DailyClose(date, close,
                date.equals(latestTradeDate) && date.equals(byDate.lastKey()) ? Instant.ofEpochSecond(latestTrade) : null)));
        return new ClosingPrices(text(meta, "currency"), out);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() && !v.asText().isBlank() ? v.asText() : null;
    }
}
