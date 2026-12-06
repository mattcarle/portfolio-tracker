package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What gets fetched for a traded security, given what the price table already holds. Today is 1 Dec 2026. */
class PriceHistoryServiceTest extends DatabaseTestSupport {

    @Autowired PriceRepository priceRepository;
    @Autowired PlatformTransactionManager transactionManager;

    static final LocalDate TODAY = LocalDate.parse("2026-12-01");
    static final LocalDate END = TODAY.plusDays(1);   // markets ahead of UTC may already be on the next date

    PriceHistoryService history;
    Security alpha;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);
        history = new PriceHistoryService(securities, priceRepository, new PriceService(securities, yahoo, ft), clock,
                transactionManager, true);
        alpha = newSecurity("Alpha", "USD");
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    void stored(Security security, String date, String price) {
        priceRepository.save(new Price(security.getId(), day(date), new BigDecimal(price)));
    }

    void yahooReturns(String symbol, LocalDate from, LocalDate to, String... dateAndPrice) {
        List<YahooFinanceClient.DailyClose> closes = new java.util.ArrayList<>();
        for (int i = 0; i < dateAndPrice.length; i += 2) {
            closes.add(new YahooFinanceClient.DailyClose(day(dateAndPrice[i]), new BigDecimal(dateAndPrice[i + 1])));
        }
        when(yahoo.closingPrices(symbol, from, to)).thenReturn(new YahooFinanceClient.ClosingPrices("USD", closes));
    }

    String prices(Security security) {
        return jdbc.queryForList("select date, price from price where security_id = ? order by date", security.getId())
                .stream().map(r -> r.get("date") + "=" + ((BigDecimal) r.get("price")).stripTrailingZeros().toPlainString())
                .toList().toString();
    }

    @Test
    void withNoPricesItFetchesFromTheTradeDateToTheLatestDate() {
        yahooReturns("ALPHA", day("2026-11-26"), END, "2026-11-26", "10.00", "2026-11-27", "11.50", "2026-11-30", "12.25");

        int written = history.loadHistory(alpha.getId(), day("2026-11-26"));

        assertThat(written).isEqualTo(3);
        assertThat(prices(alpha)).isEqualTo("[2026-11-26=10, 2026-11-27=11.5, 2026-11-30=12.25]");
        verify(yahoo, times(1)).closingPrices(any(), any(), any());
    }

    @Test
    void whenThePricesAlreadyRunUpToTodayNothingIsFetched() {
        stored(alpha, "2026-11-25", "9.00");
        stored(alpha, "2026-11-30", "12.00");
        stored(alpha, "2026-12-01", "12.50");

        int written = history.loadHistory(alpha.getId(), day("2026-11-27"));

        assertThat(written).isZero();
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void aTradeBeforeTheEarliestStoredPriceFetchesOnlyTheEarlierDates() {
        stored(alpha, "2026-11-30", "12.00");
        stored(alpha, "2026-12-01", "12.50");
        yahooReturns("ALPHA", day("2026-11-24"), day("2026-11-29"), "2026-11-24", "9.00", "2026-11-25", "9.50");

        history.loadHistory(alpha.getId(), day("2026-11-24"));

        assertThat(prices(alpha)).isEqualTo("[2026-11-24=9, 2026-11-25=9.5, 2026-11-30=12, 2026-12-01=12.5]");
        verify(yahoo, times(1)).closingPrices(any(), any(), any());
    }

    @Test
    void missingRecentDatesAreFetchedAndTheLastStoredDayIsRefreshed() {
        stored(alpha, "2026-11-26", "10.00");
        stored(alpha, "2026-11-27", "10.40");   // saved while the market was open: not final
        yahooReturns("ALPHA", day("2026-11-27"), END, "2026-11-27", "10.55", "2026-11-30", "11.00", "2026-12-01", "11.20");

        int written = history.loadHistory(alpha.getId(), day("2026-11-26"));

        assertThat(written).isEqualTo(3);   // one corrected, two new
        assertThat(prices(alpha)).isEqualTo("[2026-11-26=10, 2026-11-27=10.55, 2026-11-30=11, 2026-12-01=11.2]");
        verify(yahoo, times(1)).closingPrices(any(), any(), any());   // 26 Nov was not asked for again
    }

    @Test
    void bothEndsAreFilledWhenTheTradeIsEarlierAndTheDataIsOld() {
        stored(alpha, "2026-11-25", "9.00");
        stored(alpha, "2026-11-26", "9.50");
        yahooReturns("ALPHA", day("2026-11-20"), day("2026-11-24"), "2026-11-20", "8.00");
        yahooReturns("ALPHA", day("2026-11-26"), END, "2026-11-26", "9.50", "2026-12-01", "10.00");

        int written = history.loadHistory(alpha.getId(), day("2026-11-20"));

        assertThat(written).isEqualTo(2);   // 20 Nov and 1 Dec are new, 26 Nov was unchanged
        assertThat(prices(alpha)).isEqualTo("[2026-11-20=8, 2026-11-25=9, 2026-11-26=9.5, 2026-12-01=10]");
    }

    @Test
    void pricesQuotedInPenceAreStoredInPounds() {
        Security london = securities.save(new Security("London Fund", SecurityType.ETF, "GBP", "LSE", 100, true));
        london.setIdentifier(IdentifierType.TICKER, "LNDN.L");
        london = securities.save(london);
        when(yahoo.closingPrices("LNDN.L", day("2026-11-27"), END)).thenReturn(new YahooFinanceClient.ClosingPrices("GBp",
                List.of(new YahooFinanceClient.DailyClose(day("2026-11-27"), new BigDecimal("4512.50")))));

        history.loadHistory(london.getId(), day("2026-11-27"));

        assertThat(prices(london)).isEqualTo("[2026-11-27=45.125]");
    }

    @Test
    void aSecurityWithoutATickerOrAFutureTradeDateFetchesNothing() {
        Security noTicker = securities.save(new Security("No Ticker", SecurityType.OTHER, "USD", null, 1, true));

        assertThat(history.loadHistory(noTicker.getId(), day("2026-11-27"))).isZero();
        assertThat(history.loadHistory(alpha.getId(), day("2026-12-10"))).isZero();   // after tomorrow
        assertThat(history.loadHistory(999_999L, day("2026-11-27"))).isZero();         // unknown security

        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void aVeryLongRangeIsFetchedInChunks() {
        history.loadHistory(alpha.getId(), day("2000-01-01"));

        ArgumentCaptor<LocalDate> from = ArgumentCaptor.forClass(LocalDate.class);
        ArgumentCaptor<LocalDate> to = ArgumentCaptor.forClass(LocalDate.class);
        verify(yahoo, times(3)).closingPrices(eq("ALPHA"), from.capture(), to.capture());
        assertThat(from.getAllValues().get(0)).isEqualTo(day("2000-01-01"));
        assertThat(to.getAllValues().get(2)).isEqualTo(END);
        for (int i = 0; i < 3; i++) {   // each chunk fits the limit and starts the day after the previous one
            assertThat(java.time.temporal.ChronoUnit.DAYS.between(from.getAllValues().get(i), to.getAllValues().get(i)))
                    .isLessThanOrEqualTo(PriceService.MAX_DAYS);
            if (i > 0) assertThat(from.getAllValues().get(i)).isEqualTo(to.getAllValues().get(i - 1).plusDays(1));
        }
    }
}
