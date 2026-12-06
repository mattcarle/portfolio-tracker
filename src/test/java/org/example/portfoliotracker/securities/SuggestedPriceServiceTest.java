package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Where a trade's suggested price comes from: the price table, else the market (stand-in for Yahoo). */
class SuggestedPriceServiceTest extends DatabaseTestSupport {

    @Autowired PriceRepository priceRepository;

    SuggestedPriceService suggested;
    Security apple;

    @BeforeEach
    void setUp() {
        suggested = new SuggestedPriceService(priceRepository, new PriceService(securities, yahoo, ft));
        apple = newSecurity("Apple", "USD");
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    void market(String date, String price) {
        when(yahoo.closingPrices(any(), any(), any())).thenReturn(new YahooFinanceClient.ClosingPrices("USD",
                List.of(new YahooFinanceClient.DailyClose(day(date), new BigDecimal(price)))));
    }

    @Test
    void usesThePriceTableWhenItHasThatDate() {
        priceRepository.save(new Price(apple.getId(), day("2026-03-03"), new BigDecimal("10.5")));

        SuggestedPriceDto result = suggested.suggest(apple.getId(), day("2026-03-03")).orElseThrow();

        assertThat(result.source()).isEqualTo("DATABASE");
        assertThat(result.price()).isEqualByComparingTo("10.5");
        verify(yahoo, never()).closingPrices(any(), any(), any());
    }

    @Test
    void asksTheMarketWhenTheTableHasNothingForTheDate() {
        market("2026-03-02", "11.25");

        SuggestedPriceDto result = suggested.suggest(apple.getId(), day("2026-03-03")).orElseThrow();

        assertThat(result.source()).isEqualTo("MARKET");
        assertThat(result.date()).isEqualTo(day("2026-03-02"));
        assertThat(result.price()).isEqualByComparingTo("11.25");
    }

    @Test
    void fallsBackToAnEarlierTablePriceWhenTheMarketIsUnavailable() {
        priceRepository.save(new Price(apple.getId(), day("2026-02-27"), new BigDecimal("9")));
        when(yahoo.closingPrices(any(), any(), any())).thenThrow(new RestClientException("down"));

        SuggestedPriceDto result = suggested.suggest(apple.getId(), day("2026-03-03")).orElseThrow();

        assertThat(result.source()).isEqualTo("DATABASE");
        assertThat(result.price()).isEqualByComparingTo("9");
    }

    @Test
    void hasNoSuggestionWithoutAnyPrice() {
        when(yahoo.closingPrices(any(), any(), any())).thenThrow(new RestClientException("down"));

        assertThat(suggested.suggest(apple.getId(), day("2026-03-03"))).isEmpty();
    }
}
