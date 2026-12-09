package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.holdings.Holding;
import org.example.portfoliotracker.holdings.HoldingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PriceRefreshServiceTest extends DatabaseTestSupport {

    @Autowired PriceRepository priceRepository;
    @Autowired HoldingRepository holdingRepository;
    @Autowired PlatformTransactionManager transactionManager;

    static final LocalDate TODAY = LocalDate.parse("2026-12-04");

    static LocalDate day(String d) {
        return LocalDate.parse(d);
    }

    PriceRefreshService service() {
        PriceService priceService = new PriceService(securities, yahoo, ft);
        var history = new PriceHistoryService(securities, priceRepository, priceService, Clock.systemUTC(),
                transactionManager, true);
        return new PriceRefreshService(securities, priceRepository, holdingRepository, priceService, history);
    }

    Security fund() {
        Security fund = newSecurity("Fund", "GBP");
        fund.setIdentifier(IdentifierType.ISIN, "GB00B4PQW151");
        return securities.save(fund);
    }

    static PriceSource.ClosingPrices closes(String date, String price) {
        return new PriceSource.ClosingPrices("GBP", List.of(new PriceSource.DailyClose(day(date), new BigDecimal(price))));
    }

    @Test
    void eachSourceContinuesFromItsLatestDay() {
        Security fund = fund();
        priceRepository.save(new Price(fund.getId(), day("2026-12-01"), new BigDecimal("1.2"), Price.SOURCE_YAHOO));
        priceRepository.save(new Price(fund.getId(), day("2026-12-03"), new BigDecimal("1.3"), Price.SOURCE_FT));
        when(yahoo.closingPrices("FUND", day("2026-12-01"), TODAY)).thenReturn(
                new YahooFinanceClient.ClosingPrices("GBP", List.of(new PriceSource.DailyClose(day("2026-12-02"), new BigDecimal("1.25")))));
        when(ft.closingPrices("GB00B4PQW151:GBP", day("2026-12-03"), TODAY)).thenReturn(closes("2026-12-04", "1.31"));

        assertThat(service().refresh(fund.getId(), TODAY)).isEqualTo(2);

        assertThat(priceRepository.findAll()).extracting(p -> p.getDate() + " " + p.getSource()).containsExactlyInAnyOrder(
                "2026-12-01 YAHOO", "2026-12-02 YAHOO", "2026-12-03 FT", "2026-12-04 FT");
    }

    @Test
    void theLatestStoredDayIsFetchedAgainAndCorrectedWithItsAsOfTime() {
        Security fund = fund();
        priceRepository.save(new Price(fund.getId(), day("2026-12-03"), new BigDecimal("1.20"), Price.SOURCE_YAHOO));
        var asOf = java.time.Instant.parse("2026-12-03T11:45:00Z");
        when(yahoo.closingPrices("FUND", day("2026-12-03"), TODAY)).thenReturn(new YahooFinanceClient.ClosingPrices("GBP",
                List.of(new PriceSource.DailyClose(day("2026-12-03"), new BigDecimal("1.25"), asOf))));

        assertThat(service().refresh(fund.getId(), TODAY)).isEqualTo(1);

        Price p = priceRepository.findAll().get(0);
        assertThat(p.getPrice()).isEqualByComparingTo("1.25");
        assertThat(p.getAsOf()).isEqualTo(asOf);
    }

    @Test
    void refreshingTheHistoryStartsAtTheEarliestHoldingWhateverIsStored() {
        Security fund = fund();
        long portfolio = newPortfolio(newUser("history-owner"));
        holdingRepository.save(new Holding(portfolio, fund, day("2026-03-02"), day("2026-07-01"), BigDecimal.ONE));
        priceRepository.save(new Price(fund.getId(), day("2026-12-01"), new BigDecimal("1.2"), Price.SOURCE_YAHOO));
        priceRepository.save(new Price(fund.getId(), day("2026-12-03"), new BigDecimal("1.3"), Price.SOURCE_FT));

        service().refreshAllHistory();

        verify(yahoo).closingPrices("FUND", day("2026-03-02"), LocalDate.now(PriceRefreshService.LONDON));
        verify(ft).closingPrices("GB00B4PQW151:GBP", day("2026-03-02"), LocalDate.now(PriceRefreshService.LONDON));
    }

    @Test
    void withoutPricesTheEarliestHoldingDateIsTheStart() {
        Security fund = fund();
        long portfolio = newPortfolio(newUser("refresh-owner"));
        holdingRepository.save(new Holding(portfolio, fund, day("2026-06-10"), day("2026-07-01"), BigDecimal.TEN));
        holdingRepository.save(new Holding(portfolio, fund, day("2026-03-02"), day("2026-06-10"), BigDecimal.ONE));

        service().refresh(fund.getId(), TODAY);

        verify(yahoo).closingPrices("FUND", day("2026-03-02"), TODAY);
        verify(ft).closingPrices("GB00B4PQW151:GBP", day("2026-03-02"), TODAY);
    }

    @Test
    void aSecurityNeverHeldAndWithoutPricesIsSkipped() {
        Security fund = fund();

        assertThat(service().refresh(fund.getId(), TODAY)).isZero();

        verify(yahoo, never()).closingPrices(any(), any(), any());
        verify(ft, never()).closingPrices(any(), any(), any());
    }

    @Test
    void aSourceFailingDoesNotStopTheOther() {
        Security fund = fund();
        priceRepository.save(new Price(fund.getId(), day("2026-12-01"), new BigDecimal("1.2"), Price.SOURCE_YAHOO));
        priceRepository.save(new Price(fund.getId(), day("2026-12-01"), new BigDecimal("1.2"), Price.SOURCE_FT));
        when(yahoo.closingPrices(any(), any(), any())).thenThrow(new org.springframework.web.client.ResourceAccessException("down"));
        when(ft.closingPrices(eq("GB00B4PQW151:GBP"), any(), any())).thenReturn(closes("2026-12-02", "1.4"));

        assertThat(service().refresh(fund.getId(), TODAY)).isEqualTo(1);
    }
}
