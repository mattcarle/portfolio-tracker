package org.example.portfoliotracker;

import org.example.portfoliotracker.securities.FtClient;
import org.example.portfoliotracker.securities.YahooFinanceClient;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** Replaces the Yahoo Finance client with a mock in every test, so no test touches the network. */
@TestConfiguration
public class TestYahooConfig {

    @Bean
    @Primary
    public YahooFinanceClient stubYahooFinanceClient() {
        YahooFinanceClient yahoo = mock(YahooFinanceClient.class);
        quiet(yahoo);
        return yahoo;
    }

    @Bean
    @Primary
    public FtClient stubFtClient() {
        FtClient ft = mock(FtClient.class);
        quiet(ft);
        return ft;
    }

    /** Makes FT.com answer "no data" unless a test says otherwise. */
    public static void quiet(FtClient ft) {
        reset(ft);
        when(ft.closingPrices(any(), any(), any())).thenReturn(new FtClient.ClosingPrices(null, List.of()));
    }

    /** Clears earlier stubbing and makes the client answer "no data" unless a test says otherwise. */
    public static void quiet(YahooFinanceClient yahoo) {
        reset(yahoo);
        when(yahoo.closingPrices(any(), any(), any()))
                .thenReturn(new YahooFinanceClient.ClosingPrices(null, List.of()));
        when(yahoo.search(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
    }
}
