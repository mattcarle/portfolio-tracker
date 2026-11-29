package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.securities.SecurityResult.Identifiers;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

@Service
public class SecurityLookupService {

    static final int MAX_RESULTS = 10;

    private final YahooFinanceClient yahoo;
    private final SecurityService securities;

    public SecurityLookupService(YahooFinanceClient yahoo, SecurityService securities) {
        this.yahoo = yahoo;
        this.securities = securities;
    }

    /**
     * Searches by name, partial name, ticker symbol, or ISIN/CUSIP/SEDOL. Yahoo Finance does not publish
     * ISIN/CUSIP/SEDOL values, so those are only filled in when the user searched by that identifier
     * (a valid check digit is required) and Yahoo matched it.
     */
    public List<SecurityResult> search(String rawQuery) {
        String query = rawQuery.trim();
        String upper = query.toUpperCase(Locale.ROOT);
        IdentifierType idType = IdentifierType.detect(upper);

        List<YahooFinanceClient.Quote> quotes = yahoo.search(query, MAX_RESULTS);
        List<CompletableFuture<SecurityResult>> futures = quotes.stream()
                .map(q -> CompletableFuture.supplyAsync(() -> toResult(q, idType, upper)))
                .toList();
        List<SecurityResult> results = futures.stream().map(CompletableFuture::join).toList();

        // flag results already in the security table (any identifier matches)
        List<Long> watchlistIds = securities.findMatchingSecurityIds(
                results.stream().map(SecurityResult::identifiers).toList());
        return IntStream.range(0, results.size()).mapToObj(i -> results.get(i).withWatchlistId(watchlistIds.get(i)))
                .toList();
    }

    private SecurityResult toResult(YahooFinanceClient.Quote q, IdentifierType idType, String id) {
        Identifiers ids = new Identifiers(q.symbol(),
                idType == IdentifierType.ISIN ? id : null,
                idType == IdentifierType.SEDOL ? id : null,
                idType == IdentifierType.CUSIP ? id : null);
        QuotedCurrency quoted = QuotedCurrency.of(yahoo.currency(q.symbol()).orElse(null));
        return new SecurityResult(q.name(), ids, q.type(), SecurityType.fromYahoo(q.type()), q.exchange(),
                quoted.currency(), quoted.priceDivisor(), null);
    }
}
