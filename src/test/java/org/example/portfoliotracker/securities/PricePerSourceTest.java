package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The price table holds a row per source for a date, and readers get Yahoo's if there is one, else FT's. */
class PricePerSourceTest extends DatabaseTestSupport {

    @Autowired PriceRepository priceRepository;
    @Autowired PlatformTransactionManager transactionManager;

    static LocalDate day(String d) {
        return LocalDate.parse(d);
    }

    @Test
    void historyStoresBothSourcesAndReadersPreferYahoo() {
        Security fund = newSecurity("Fund", "GBP");
        fund.setIdentifier(IdentifierType.ISIN, "GB00B4PQW151");
        securities.save(fund);
        when(yahoo.closingPrices(any(), any(), any())).thenReturn(new YahooFinanceClient.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day("2026-11-30"), new BigDecimal("1.2345")))));
        when(ft.closingPrices(any(), any(), any())).thenReturn(new PriceSource.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day("2026-11-30"), new BigDecimal("1.23")),
                        new PriceSource.DailyClose(day("2026-12-01"), new BigDecimal("1.30")))));
        var history = new PriceHistoryService(securities, priceRepository, new PriceService(securities, yahoo, ft),
                Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC), transactionManager, true);

        assertThat(history.loadHistory(fund.getId(), day("2026-11-30"))).isEqualTo(3);

        assertThat(priceRepository.findAll()).extracting(p -> p.getDate() + " " + p.getSource())
                .containsExactlyInAnyOrder("2026-11-30 YAHOO", "2026-11-30 FT", "2026-12-01 FT");
        // the latest day only has an FT price; the day before has both and gives Yahoo's
        Price latest = priceRepository.findLatestOnOrBefore(List.of(fund.getId()), day("2026-12-01")).get(0);
        assertThat(latest.getSource()).isEqualTo("FT");
        assertThat(latest.getPrice()).isEqualByComparingTo("1.30");
        Price previous = priceRepository.findPreviousBefore(List.of(fund.getId()), day("2026-12-01")).get(0);
        assertThat(previous.getSource()).isEqualTo("YAHOO");
        assertThat(previous.getPrice()).isEqualByComparingTo("1.2345");
        Price both = priceRepository.findLatestOnOrBefore(List.of(fund.getId()), day("2026-11-30")).get(0);
        assertThat(both.getSource()).isEqualTo("YAHOO");
    }

    @Test
    void readersPreferTheSecuritysPreferredSourceAndFallBackToTheOther() {
        Security fund = newSecurity("Fund", "GBP");
        fund.setPreferredSource(Price.SOURCE_FT);
        securities.save(fund);
        priceRepository.saveAll(List.of(
                new Price(fund.getId(), day("2026-11-30"), new BigDecimal("1.2345"), Price.SOURCE_YAHOO),
                new Price(fund.getId(), day("2026-11-30"), new BigDecimal("1.23"), Price.SOURCE_FT),
                new Price(fund.getId(), day("2026-11-29"), new BigDecimal("1.10"), Price.SOURCE_YAHOO)));

        Price both = priceRepository.findLatestOnOrBefore(List.of(fund.getId()), day("2026-11-30")).get(0);
        assertThat(both.getSource()).isEqualTo("FT");
        // the day before has only Yahoo's price, which is used as the fallback
        Price previous = priceRepository.findPreviousBefore(List.of(fund.getId()), day("2026-11-30")).get(0);
        assertThat(previous.getSource()).isEqualTo("YAHOO");
    }
}
