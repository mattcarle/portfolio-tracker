package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The price service with a stand-in for Yahoo (no network); securities come from the H2 database. */
class PriceServiceTest extends DatabaseTestSupport {

    PriceService prices;

    @BeforeEach
    void setUp() {
        prices = new PriceService(securities, yahoo, ft);
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    static YahooFinanceClient.DailyClose close(String date, String price) {
        return new YahooFinanceClient.DailyClose(day(date), new BigDecimal(price));
    }

    @Test
    void returnsTheClosingPricesForARangeOfDates() {
        Security apple = newSecurity("Apple", "USD");
        when(yahoo.closingPrices("APPLE", day("2025-11-28"), day("2025-12-02"))).thenReturn(
                new YahooFinanceClient.ClosingPrices("USD",
                        List.of(close("2025-11-28", "278.85"), close("2025-12-01", "283.10"))));

        SecurityPricesDto result = prices.closingPrices(apple.getId(), day("2025-11-28"), day("2025-12-02"));

        assertThat(result.securityId()).isEqualTo(apple.getId());
        assertThat(result.symbol()).isEqualTo("APPLE");
        assertThat(result.currency()).isEqualTo("USD");
        assertThat(result.priceDivisor()).isEqualTo(1);
        assertThat(result.prices()).extracting(PriceDto::date).containsExactly(day("2025-11-28"), day("2025-12-01"));
        assertThat(result.prices().get(0).price()).isEqualByComparingTo("278.85");
        assertThat(result.prices().get(1).price()).isEqualByComparingTo("283.10");
    }

    @Test
    void aSingleDateIsARangeOfOneDay() {
        Security apple = newSecurity("Apple", "USD");
        when(yahoo.closingPrices("APPLE", day("2025-12-01"), day("2025-12-01"))).thenReturn(
                new YahooFinanceClient.ClosingPrices("USD", List.of(close("2025-12-01", "283.10"))));

        SecurityPricesDto result = prices.closingPrices(apple.getId(), day("2025-12-01"), day("2025-12-01"));

        assertThat(result.prices()).hasSize(1);
        assertThat(result.prices().get(0).date()).isEqualTo(day("2025-12-01"));
    }

    @Test
    void aDayWithoutTradingGivesAnEmptyList() {
        Security apple = newSecurity("Apple", "USD");
        when(yahoo.closingPrices(any(), any(), any()))
                .thenReturn(new YahooFinanceClient.ClosingPrices("USD", List.of()));

        SecurityPricesDto result = prices.closingPrices(apple.getId(), day("2025-11-29"), day("2025-11-29"));   // a Saturday

        assertThat(result.prices()).isEmpty();
    }

    @Test
    void pencePricesAreConvertedToPoundsUsingThePriceDivisor() {
        Security london = new Security("London Fund", SecurityType.ETF, "GBP", "LSE", 100, true);
        london.setIdentifier(IdentifierType.TICKER, "LNDN.L");
        london = securities.save(london);
        when(yahoo.closingPrices("LNDN.L", day("2025-11-28"), day("2025-11-28"))).thenReturn(
                new YahooFinanceClient.ClosingPrices("GBp", List.of(close("2025-11-28", "4512.50"))));

        SecurityPricesDto result = prices.closingPrices(london.getId(), day("2025-11-28"), day("2025-11-28"));

        assertThat(result.currency()).isEqualTo("GBP");
        assertThat(result.priceDivisor()).isEqualTo(100);
        assertThat(result.prices().get(0).price()).isEqualByComparingTo("45.125");
    }

    @Test
    void anUnknownSecurityIsNotFound() {
        assertRejected(() -> prices.closingPrices(999_999L, day("2025-12-01"), day("2025-12-01")), 404, "not found");
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void aSecurityWithoutATickerIsPricedByFtFromItsFtSymbol() {
        Security fund = securities.save(new Security("Pension Fund", SecurityType.OTHER, "GBP", null, 1, true));
        fund.setIdentifier(IdentifierType.ISIN, "GB00B4W9CK61");
        fund.setIdentifier(IdentifierType.FT, "GB00B4W9CK61:GBP");
        securities.save(fund);
        LocalDate day = LocalDate.of(2025, 12, 5);
        when(ft.closingPrices("GB00B4W9CK61:GBP", day, day)).thenReturn(new PriceSource.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day, new BigDecimal("4.00")))));

        List<PriceDto> result = prices.closingPrices(fund.getId(), day, day).prices();

        assertThat(result).extracting(PriceDto::source).containsExactly("FT");
        assertThat(result.get(0).price()).isEqualByComparingTo("4.00");
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void aSecurityWithoutATickerCannotBePriced() {
        Security noTicker = securities.save(new Security("No Ticker", SecurityType.OTHER, "USD", null, 1, true));

        assertRejected(() -> prices.closingPrices(noTicker.getId(), day("2025-12-01"), day("2025-12-01")),
                400, "no ticker");
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void theEndDateCannotBeBeforeTheStartDate() {
        Security apple = newSecurity("Apple", "USD");

        assertRejected(() -> prices.closingPrices(apple.getId(), day("2025-12-02"), day("2025-12-01")),
                400, "before the start");
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void theRangeIsLimited() {
        Security apple = newSecurity("Apple", "USD");
        LocalDate from = day("2000-01-01");
        when(yahoo.closingPrices(any(), any(), any()))
                .thenReturn(new YahooFinanceClient.ClosingPrices("USD", List.of()));

        assertRejected(() -> prices.closingPrices(apple.getId(), from, from.plusDays(PriceService.MAX_DAYS + 1)),
                400, "at most");
        prices.closingPrices(apple.getId(), from, from.plusDays(PriceService.MAX_DAYS));   // the limit itself is fine
        verify(yahoo).closingPrices(eq("APPLE"), eq(from), eq(from.plusDays(PriceService.MAX_DAYS)));
    }

    Security fund() {
        Security fund = newSecurity("Fund", "GBP");
        fund.setIdentifier(IdentifierType.ISIN, "GB00B4PQW151");
        return securities.save(fund);
    }

    @Test
    void ftIsAlwaysAskedAndYahooWinsForADayBothHave() {
        Security fund = fund();
        LocalDate friday = LocalDate.of(2025, 12, 5);
        LocalDate saturday = friday.plusDays(1);
        when(yahoo.closingPrices("FUND", friday, saturday)).thenReturn(new YahooFinanceClient.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(friday, new BigDecimal("1.2345")))));
        when(ft.closingPrices("GB00B4PQW151:GBP", friday, saturday)).thenReturn(new PriceSource.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(friday, new BigDecimal("1.23")))));

        List<PriceDto> preferred = prices.closingPrices(fund.getId(), friday, saturday).prices();
        List<PriceDto> all = prices.allClosingPrices(fund.getId(), friday, saturday).prices();

        assertThat(preferred).extracting(PriceDto::source).containsExactly("YAHOO");
        assertThat(preferred.get(0).price()).isEqualByComparingTo("1.2345");
        assertThat(all).extracting(PriceDto::source).containsExactly("YAHOO", "FT");
        verify(ft, org.mockito.Mockito.times(2)).closingPrices("GB00B4PQW151:GBP", friday, saturday);
    }

    @Test
    void ftSuppliesTheDaysYahooLacks() {
        Security fund = fund();
        LocalDate from = LocalDate.of(2025, 12, 4);
        LocalDate to = LocalDate.of(2025, 12, 5);
        when(yahoo.closingPrices("FUND", from, to)).thenReturn(new YahooFinanceClient.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(from, new BigDecimal("1.2345")))));
        when(ft.closingPrices("GB00B4PQW151:GBP", from, to)).thenReturn(new PriceSource.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(from, new BigDecimal("1.23")),
                        new PriceSource.DailyClose(to, new BigDecimal("1.30")))));

        List<PriceDto> result = prices.closingPrices(fund.getId(), from, to).prices();

        assertThat(result).extracting(PriceDto::source).containsExactly("YAHOO", "FT");
        assertThat(result.get(1).price()).isEqualByComparingTo("1.30");
    }

    @Test
    void yahooPricesStandWhenFtFails() {
        Security fund = fund();
        LocalDate day = LocalDate.of(2025, 12, 5);
        when(yahoo.closingPrices("FUND", day, day)).thenReturn(new YahooFinanceClient.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day, new BigDecimal("1.2345")))));
        when(ft.closingPrices(any(), any(), any())).thenThrow(new org.springframework.web.client.ResourceAccessException("down"));

        assertThat(prices.closingPrices(fund.getId(), day, day).prices()).extracting(PriceDto::source).containsExactly("YAHOO");
    }

    @Test
    void ftPricesQuotedInPenceAreConvertedToPounds() {
        Security fund = fund();
        LocalDate day = LocalDate.of(2025, 12, 5);
        when(ft.closingPrices("GB00B4PQW151:GBP", day, day)).thenReturn(new PriceSource.ClosingPrices("GBX",
                List.of(new PriceSource.DailyClose(day, new BigDecimal("123.58")))));

        PriceDto price = prices.allClosingPrices(fund.getId(), day, day).prices().get(0);

        assertThat(price.source()).isEqualTo("FT");
        assertThat(price.price()).isEqualByComparingTo("1.2358");
    }

    @Test
    void aSecuritysOwnFtSymbolIsUsedInsteadOfItsIsin() {
        Security etf = newSecurity("Etf", "GBP");
        etf.setIdentifier(IdentifierType.FT, "VALL:LSE:GBP");
        securities.save(etf);
        LocalDate day = LocalDate.of(2025, 12, 5);
        when(ft.closingPrices("VALL:LSE:GBP", day, day)).thenReturn(new PriceSource.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day, new BigDecimal("3.64")))));

        assertThat(prices.allClosingPrices(etf.getId(), day, day).prices()).extracting(PriceDto::source).containsExactly("FT");
    }
}
