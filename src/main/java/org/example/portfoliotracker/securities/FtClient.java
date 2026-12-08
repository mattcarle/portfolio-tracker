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
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thin client for the unofficial FT.com (markets.ft.com) search and price history. The symbol is FT's own: for a
 * fund an ISIN and currency ({@code GB00B4PQW151:GBP}), for an ETF ticker, exchange and currency
 * ({@code VALL:LSE:GBP}), for an equity ticker and exchange ({@code VOD:LSE}). Prices take two requests per symbol:
 * the tearsheet page (for FT's internal id and the currency) and the historical prices endpoint that the page
 * itself uses for a date range. The kind of instrument decides which tearsheet page knows the symbol, so they are
 * tried in turn.
 */
@Component
public class FtClient implements PriceSource {

    private static final String SITE = "https://markets.ft.com/data/";
    private static final String SEARCH = SITE + "searchapi/searchsecurities";
    /** FT's pages for the kinds of instrument it prices: the path of each. */
    private static final List<String> FUNDS_FIRST = List.of("funds", "etfs", "equities");
    private static final List<String> EQUITIES_FIRST = List.of("equities", "etfs", "funds");
    private static final Pattern ISIN_LIKE = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
    private static final Pattern ISIN_CELL = Pattern.compile("<th>ISIN</th><td>([A-Z0-9]{12})</td>");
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

    /** A search result: FT's symbol, name, kind (Funds, ETFs, Equities, ...) and internal id. */
    public record Quote(String symbol, String name, String assetClass, String xid) {
    }

    private final RestClient http;
    private final Map<String, Instrument> instruments = new ConcurrentHashMap<>();

    public FtClient() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(5)).build());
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

    /**
     * FT's internal id and the currency of a symbol, from its tearsheet page; null if FT does not know it. FT sends
     * a page to its search for a symbol of another kind, so the kinds of page are tried until one knows it.
     */
    private Instrument instrument(String symbol) {
        Instrument known = instruments.get(symbol);
        if (known != null) return known;
        boolean fundLike = ISIN_LIKE.matcher(symbol.split(":")[0]).matches();
        for (String kind : fundLike ? FUNDS_FIRST : EQUITIES_FIRST) {
            URI uri = UriComponentsBuilder.fromUriString(SITE + kind + "/tearsheet/historical")
                    .queryParam("s", "{s}").build(symbol);
            Instrument parsed = parseTearsheet(page(uri));
            if (parsed != null) {
                instruments.put(symbol, parsed);
                return parsed;
            }
        }
        return null;
    }

    /** The body of a page; null if FT answers 404. */
    private String page(URI uri) {
        try {
            return http.get().uri(uri).retrieve().body(String.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    /**
     * Searches FT for securities by name, ticker or ISIN (an ETF or equity is found by ISIN too): one result for each
     * listing, so an ETF appears once per exchange. A result has no ISIN: see {@link #isin}. Throws
     * RestClientException if FT cannot be reached.
     */
    public List<Quote> search(String query) {
        URI uri = UriComponentsBuilder.fromUriString(SEARCH).queryParam("query", "{q}").build(query);
        return parseSearch(http.get().uri(uri).accept(org.springframework.http.MediaType.APPLICATION_JSON)
                .retrieve().body(JsonNode.class));
    }

    /**
     * The ISIN of a search result, read from its summary page. FT shows it for funds and ETFs only: for an equity
     * (or if FT cannot be read) the result is empty.
     */
    public Optional<String> isin(Quote quote) {
        String kind = switch (quote.assetClass() == null ? "" : quote.assetClass()) {
            case "Funds" -> "funds";
            case "ETFs" -> "etfs";
            default -> null;
        };
        if (kind == null) return Optional.empty();
        try {
            URI uri = UriComponentsBuilder.fromUriString(SITE + kind + "/tearsheet/summary")
                    .queryParam("s", "{s}").build(quote.symbol());
            return parseIsin(page(uri));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** Reads the search response. Package-private for tests. */
    static List<Quote> parseSearch(JsonNode root) {
        List<Quote> out = new ArrayList<>();
        if (root == null) return out;
        for (JsonNode s : root.path("data").path("security")) {
            String symbol = s.path("symbol").asText("");
            if (symbol.isBlank()) continue;
            out.add(new Quote(symbol, s.path("name").asText(symbol), s.path("assetClass").asText(null),
                    s.path("xid").asText(null)));
        }
        return out;
    }

    /** Reads the ISIN from a summary page. Package-private for tests. */
    static Optional<String> parseIsin(String page) {
        if (page == null) return Optional.empty();
        Matcher m = ISIN_CELL.matcher(page);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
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
