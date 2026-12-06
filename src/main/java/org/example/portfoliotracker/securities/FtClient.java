package org.example.portfoliotracker.securities;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin client for the unofficial FT.com (markets.ft.com) price history. The symbol is FT's own, an ISIN or ticker
 * with the currency or exchange, e.g. {@code GB00B4PQW151:GBP}. FT knows funds, equities, ETFs and others by it.
 * Two requests per symbol: the tearsheet page (for FT's internal id and the currency) and the historical prices
 * endpoint that the page itself uses for a date range.
 */
@Component
public class FtClient implements PriceSource {

    private static final String TEARSHEET = "https://markets.ft.com/data/funds/tearsheet/historical";
    private static final String HISTORY = "https://markets.ft.com/data/equities/ajax/get-historical-prices";
    private static final DateTimeFormatter FT_DATE = DateTimeFormatter.ofPattern("EEEE, MMMM dd, yyyy", Locale.ENGLISH);
    /** The longest window FT answers for (it fails from about a year); the window is this many days plus one. */
    private static final int MAX_WINDOW_DAYS = 180;
    private static final DateTimeFormatter REQUEST_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private static final Pattern XID = Pattern.compile("xid&quot;:&quot;(\\d+)&quot;");
    private static final Pattern PRICE_CURRENCY = Pattern.compile("Price \\(([^)]+)\\)");
    private static final Pattern ROW = Pattern.compile("<tr>(.*?)</tr>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile("<td[^>]*>(.*?)</td>", Pattern.DOTALL);
    private static final Pattern LONG_DATE = Pattern.compile("<span class=\"mod-ui-hide-small-below\">([^<]+)</span>");

    /** What the tearsheet page says about a symbol. */
    record Instrument(String xid, String currency) {
    }

    private final RestClient http;
    private final Map<String, Instrument> instruments = new ConcurrentHashMap<>();

    public FtClient() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.http = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; PortfolioTracker)")
                .build();
    }

    /**
     * Daily closing prices for the dates from..to inclusive, oldest first, in the units FT quotes (the currency it
     * reports with the price). FT gives a price for each day the instrument was priced. An unknown symbol gives
     * no closes. Throws RestClientException if FT cannot be reached.
     */
    @Override
    public ClosingPrices closingPrices(String symbol, LocalDate from, LocalDate to) {
        Instrument instrument = instrument(symbol);
        if (instrument == null) {
            return new ClosingPrices(null, List.of());
        }
        // FT answers a window of more than about a year with an error, so ask for it a piece at a time
        TreeMap<LocalDate, DailyClose> byDate = new TreeMap<>();
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(MAX_WINDOW_DAYS + 1)) {
            LocalDate end = start.plusDays(MAX_WINDOW_DAYS).isAfter(to) ? to : start.plusDays(MAX_WINDOW_DAYS);
            for (DailyClose close : parseRows(history(instrument, start, end), start, end)) {
                byDate.put(close.date(), close);
            }
        }
        return new ClosingPrices(instrument.currency(), new ArrayList<>(byDate.values()));
    }

    private String history(Instrument instrument, LocalDate from, LocalDate to) {
        URI uri = UriComponentsBuilder.fromUriString(HISTORY)
                .queryParam("startDate", from.format(REQUEST_DATE))
                .queryParam("endDate", to.format(REQUEST_DATE))
                .queryParam("symbol", instrument.xid())
                .build().toUri();
        JsonNode root = http.get().uri(uri).accept(org.springframework.http.MediaType.APPLICATION_JSON)
                .retrieve().body(JsonNode.class);
        return root == null ? "" : root.path("html").asText("");
    }

    /** FT's internal id and the currency of a symbol, from its tearsheet page; null if FT does not know it. */
    private Instrument instrument(String symbol) {
        Instrument known = instruments.get(symbol);
        if (known != null) return known;
        URI uri = UriComponentsBuilder.fromUriString(TEARSHEET).queryParam("s", "{s}").build(symbol);
        String page;
        try {
            page = http.get().uri(uri).retrieve().body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
        Instrument parsed = parseTearsheet(page);
        if (parsed != null) instruments.put(symbol, parsed);
        return parsed;
    }

    /** Reads the tearsheet page. Package-private for tests. Null if the page is not that of an instrument. */
    static Instrument parseTearsheet(String page) {
        if (page == null) return null;
        Matcher xid = XID.matcher(page);
        if (!xid.find()) return null;
        Matcher currency = PRICE_CURRENCY.matcher(page);
        return new Instrument(xid.group(1), currency.find() ? currency.group(1).trim() : null);
    }

    /**
     * Reads the table rows of the historical prices (date, open, high, low, close, volume), keeping the close of
     * the days from..to. Package-private for tests. A row that cannot be read is skipped.
     */
    static List<DailyClose> parseRows(String html, LocalDate from, LocalDate to) {
        TreeMap<LocalDate, BigDecimal> byDate = new TreeMap<>();
        Matcher row = ROW.matcher(html);
        while (row.find()) {
            List<String> cells = new ArrayList<>();
            Matcher cell = CELL.matcher(row.group(1));
            while (cell.find()) cells.add(cell.group(1));
            if (cells.size() < 5) continue;
            Matcher date = LONG_DATE.matcher(cells.get(0));
            if (!date.find()) continue;
            try {
                LocalDate day = LocalDate.parse(date.group(1).trim(), FT_DATE);
                if (day.isBefore(from) || day.isAfter(to)) continue;
                byDate.put(day, new BigDecimal(cells.get(4).replaceAll("<[^>]*>", "").replace(",", "").trim()));
            } catch (DateTimeParseException | NumberFormatException e) {
                // not a price row
            }
        }
        List<DailyClose> out = new ArrayList<>();
        byDate.forEach((day, close) -> out.add(new DailyClose(day, close)));
        return out;
    }
}
