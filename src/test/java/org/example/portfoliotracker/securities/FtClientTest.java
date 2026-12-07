package org.example.portfoliotracker.securities;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FtClientTest {

    static String row(String longDate, String close) {
        return "<tr><td class=\"mod-ui-table__cell--text\"><span class=\"mod-ui-hide-small-below\">" + longDate
                + "</span><span class=\"mod-ui-hide-medium-above\">short</span></td><td>1.00</td><td>2.00</td>"
                + "<td>0.50</td><td>" + close + "</td><td><span class=\"mod-ui-hide-small-below\">0</span></td></tr>";
    }

    @Test
    void readsTheClosesInTheRequestedRangeOldestFirst() {
        String html = row("Friday, December 04, 2026", "385.54") + row("Thursday, December 03, 2026", "1,388.72")
                + row("Wednesday, December 02, 2026", "387.24") + "<tr><td>junk</td></tr>";

        List<PriceSource.DailyClose> closes = FtClient.parseRows(html, LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-04"));

        assertThat(closes).extracting(c -> c.date().toString()).containsExactly("2026-12-03", "2026-12-04");
        assertThat(closes).extracting(c -> c.close().toPlainString()).containsExactly("1388.72", "385.54");
    }

    @Test
    void readsTheInternalIdAndCurrencyFromTheTearsheet() {
        String page = "<th>Price (GBP)</th> data-mod-config=\"{&quot;xid&quot;:&quot;35662825&quot;}\"";

        FtClient.Instrument instrument = FtClient.parseTearsheet(page);

        assertThat(instrument.xid()).isEqualTo("35662825");
        assertThat(instrument.currency()).isEqualTo("GBP");
        assertThat(FtClient.parseTearsheet("<html>not found</html>")).isNull();
    }

    @Test
    void readsSearchResultsWithoutAnIsin() throws Exception {
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree("""
                {"data":{"security":[
                  {"symbol":"VALL:LSE:GBP","name":"Vanguard ETF","xid":"1102699246","assetClass":"ETFs"},
                  {"symbol":"VOD:LSE","name":"Vodafone","xid":"281891","assetClass":"Equities"},
                  {"name":"no symbol"}]}}""");

        List<FtClient.Quote> quotes = FtClient.parseSearch(json);

        assertThat(quotes).extracting(FtClient.Quote::symbol).containsExactly("VALL:LSE:GBP", "VOD:LSE");
        assertThat(quotes.get(0).assetClass()).isEqualTo("ETFs");
        assertThat(quotes.get(1).xid()).isEqualTo("281891");
    }

    @Test
    void readsTheIsinFromASummaryPage() {
        assertThat(FtClient.parseIsin("<tr><th>Domicile</th><td>Ireland</td></tr><tr><th>ISIN</th><td>IE000VAHT5T0</td></tr>"))
                .contains("IE000VAHT5T0");
        assertThat(FtClient.parseIsin("<tr><th>Domicile</th><td>UK</td></tr>")).isEmpty();
        assertThat(FtClient.parseIsin(null)).isEmpty();
    }
}
