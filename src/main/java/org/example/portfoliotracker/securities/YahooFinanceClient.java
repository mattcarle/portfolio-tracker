package org.example.portfoliotracker.securities;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Thin client for the unofficial, unauthenticated Yahoo Finance search and chart endpoints. */
@Component
public class YahooFinanceClient {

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

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() && !v.asText().isBlank() ? v.asText() : null;
    }
}
