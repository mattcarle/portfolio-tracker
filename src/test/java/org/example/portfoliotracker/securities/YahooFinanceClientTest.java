package org.example.portfoliotracker.securities;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Parsing of Yahoo's chart response (no network). */
class YahooFinanceClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static JsonNode json(String text) throws Exception {
        return JSON.readTree(text);
    }

    private static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    /** A New York stock: four trading days from Fri 28 Nov 2025 (the market opens 09:30 local, 14:30 UTC). */
    private static final String NEW_YORK = """
            {"chart":{"result":[{"meta":{"currency":"USD","symbol":"AAPL","gmtoffset":-18000,"priceHint":2},
             "timestamp":[1764340200,1764599400,1764685800,1764772200],
             "indicators":{"quote":[{"close":[278.8500061035156,283.1000061035156,286.19000244140625,284.1499938964844]}]}}],
             "error":null}}
            """;

    @Test
    void readsTheClosesAndRoundsThemToYahoosPriceHint() throws Exception {
        var prices = YahooFinanceClient.parseClosingPrices(json(NEW_YORK), day("2025-11-01"), day("2025-12-31"));

        assertThat(prices.currency()).isEqualTo("USD");
        assertThat(prices.closes()).extracting(YahooFinanceClient.DailyClose::date).containsExactly(
                day("2025-11-28"), day("2025-12-01"), day("2025-12-02"), day("2025-12-03"));
        assertThat(prices.closes()).extracting(c -> c.close().toPlainString())
                .containsExactly("278.85", "283.10", "286.19", "284.15");
    }

    @Test
    void theLatestBarIsAsOfTheTimeOfTheLatestTrade() throws Exception {
        String delayed = NEW_YORK.replace("\"gmtoffset\":-18000,", "\"gmtoffset\":-18000,\"regularMarketTime\":1764774000,");

        var prices = YahooFinanceClient.parseClosingPrices(json(delayed), day("2025-11-01"), day("2025-12-31"));

        assertThat(prices.closes()).extracting(YahooFinanceClient.DailyClose::asOf).containsExactly(
                null, null, null, java.time.Instant.ofEpochSecond(1764774000));
        assertThat(YahooFinanceClient.parseClosingPrices(json(NEW_YORK), day("2025-11-01"), day("2025-12-31"))
                .closes()).extracting(YahooFinanceClient.DailyClose::asOf).containsOnlyNulls();
    }

    @Test
    void aLatestBarWithoutACloseUsesTheQuotedPriceOfTheLatestTrade() throws Exception {
        // London, Mon 8 and Tue 9 Dec 2025 (08:00 UTC): the latest bar has no close but the latest trade was on its day
        String london = """
                {"chart":{"result":[{"meta":{"currency":"GBp","gmtoffset":0,"priceHint":2,
                 "regularMarketPrice":109.05,"regularMarketTime":1765299600},
                 "timestamp":[1765180800,1765267200],"indicators":{"quote":[{"close":[108.44999694824219,null]}]}}],
                 "error":null}}
                """;

        var prices = YahooFinanceClient.parseClosingPrices(json(london), day("2025-12-01"), day("2025-12-31"));

        assertThat(prices.closes()).extracting(c -> c.date() + " " + c.close().toPlainString())
                .containsExactly("2025-12-08 108.45", "2025-12-09 109.05");
        assertThat(prices.closes().get(1).asOf()).isEqualTo(java.time.Instant.ofEpochSecond(1765299600));
        // a latest trade on an earlier day than the bar: the bar stays without a price
        String stale = london.replace("1765299600", "1765180900");
        assertThat(YahooFinanceClient.parseClosingPrices(json(stale), day("2025-12-01"), day("2025-12-31")).closes())
                .hasSize(1);
    }

    @Test
    void datesAreTheExchangesLocalDatesNotUtc() throws Exception {
        // 23:30 UTC on 27 Nov is 08:30 on 28 Nov in Tokyo (+9h), so the bar belongs to the 28th
        String tokyo = """
                {"chart":{"result":[{"meta":{"currency":"JPY","gmtoffset":32400,"priceHint":2},
                 "timestamp":[1764286200],"indicators":{"quote":[{"close":[1234.5]}]}}],"error":null}}
                """;

        var prices = YahooFinanceClient.parseClosingPrices(json(tokyo), day("2025-11-01"), day("2025-12-31"));

        assertThat(prices.closes()).extracting(YahooFinanceClient.DailyClose::date).containsExactly(day("2025-11-28"));
    }

    @Test
    void onlyDatesWithinTheRequestedRangeAreKept() throws Exception {
        var prices = YahooFinanceClient.parseClosingPrices(json(NEW_YORK), day("2025-12-01"), day("2025-12-02"));

        assertThat(prices.closes()).extracting(YahooFinanceClient.DailyClose::date)
                .containsExactly(day("2025-12-01"), day("2025-12-02"));
    }

    @Test
    void barsWithoutAClosingPriceAreSkipped() throws Exception {
        String gaps = """
                {"chart":{"result":[{"meta":{"currency":"USD","gmtoffset":-18000,"priceHint":2},
                 "timestamp":[1764340200,1764599400,1764685800],
                 "indicators":{"quote":[{"close":[278.85,null,286.19]}]}}],"error":null}}
                """;

        var prices = YahooFinanceClient.parseClosingPrices(json(gaps), day("2025-11-01"), day("2025-12-31"));

        assertThat(prices.closes()).extracting(YahooFinanceClient.DailyClose::date)
                .containsExactly(day("2025-11-28"), day("2025-12-02"));
    }

    @Test
    void aDayThatAppearsTwiceKeepsTheLastValue() throws Exception {
        // the latest bar can be repeated with an updated price
        String twice = """
                {"chart":{"result":[{"meta":{"currency":"USD","gmtoffset":-18000,"priceHint":2},
                 "timestamp":[1764599400,1764610000],"indicators":{"quote":[{"close":[283.10,283.55]}]}}],"error":null}}
                """;

        var prices = YahooFinanceClient.parseClosingPrices(json(twice), day("2025-12-01"), day("2025-12-01"));

        assertThat(prices.closes()).hasSize(1);
        assertThat(prices.closes().get(0).close()).isEqualByComparingTo("283.55");
    }

    @Test
    void aMarketQuotedInPenceKeepsYahoosUnits() throws Exception {
        String london = """
                {"chart":{"result":[{"meta":{"currency":"GBp","gmtoffset":0,"priceHint":2},
                 "timestamp":[1764316800],"indicators":{"quote":[{"close":[4512.5]}]}}],"error":null}}
                """;

        var prices = YahooFinanceClient.parseClosingPrices(json(london), day("2025-11-01"), day("2025-12-31"));

        assertThat(prices.currency()).isEqualTo("GBp");
        assertThat(prices.closes().get(0).close()).isEqualByComparingTo("4512.50");   // pence, converted later
    }

    @Test
    void noDataGivesAnEmptyResult() throws Exception {
        var unknown = json("""
                {"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}
                """);
        var noBars = json("""
                {"chart":{"result":[{"meta":{"currency":"USD","gmtoffset":0}}],"error":null}}
                """);

        assertThat(YahooFinanceClient.parseClosingPrices(unknown, day("2025-11-01"), day("2025-12-31")).closes()).isEmpty();
        assertThat(YahooFinanceClient.parseClosingPrices(noBars, day("2025-11-01"), day("2025-12-31")).closes()).isEmpty();
        assertThat(YahooFinanceClient.parseClosingPrices(null, day("2025-11-01"), day("2025-12-31")).closes()).isEmpty();
    }
}
