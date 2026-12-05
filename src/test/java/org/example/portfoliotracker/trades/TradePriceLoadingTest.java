package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.securities.YahooFinanceClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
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

/** Recording a trade loads the security's prices from the trade date (Yahoo is a mock here). */
class TradePriceLoadingTest extends DatabaseTestSupport {

    @Autowired TradeService trades;
    @Autowired CashService cash;

    String owner = "price-owner";
    long pf;
    Security alpha;
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    LocalDate tradeDate = today.minusDays(3);

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
        alpha = newSecurity("Alpha", "GBP");
        cash.create(owner, new CashRequest(pf, tradeDate.minusDays(1), d("1000"), "GBP", null, null, null));
    }

    TradeDto trade(String quantity) {
        return trades.create(owner, new TradeRequest(pf, alpha.getId(), tradeDate, null, d(quantity), d("10"), null, null));
    }

    String prices() {
        return jdbc.queryForList("select date, price from price where security_id = ? order by date", alpha.getId())
                .stream().map(r -> r.get("date") + "=" + ((BigDecimal) r.get("price")).stripTrailingZeros().toPlainString())
                .toList().toString();
    }

    @Test
    void aTradeLoadsPricesFromTheTradeDateAndALaterTradeFindsThemAlreadyThere() {
        when(yahoo.closingPrices(eq("ALPHA"), eq(tradeDate), eq(today.plusDays(1)))).thenReturn(
                new YahooFinanceClient.ClosingPrices("GBP", List.of(
                        new YahooFinanceClient.DailyClose(tradeDate, new BigDecimal("10.10")),
                        new YahooFinanceClient.DailyClose(tradeDate.plusDays(1), new BigDecimal("10.20")),
                        new YahooFinanceClient.DailyClose(today, new BigDecimal("10.30")))));

        trade("2");

        assertThat(prices()).isEqualTo("[" + tradeDate + "=10.1, " + tradeDate.plusDays(1) + "=10.2, " + today + "=10.3]");

        trade("1");   // the table now runs up to today: no second request
        verify(yahoo, times(1)).closingPrices(any(), any(), any());
    }

    @Test
    void aTradeIsRecordedEvenIfYahooCannotBeReached() {
        when(yahoo.closingPrices(any(), any(), any())).thenThrow(new ResourceAccessException("timed out"));

        TradeDto result = trade("2");

        assertThat(result.transactionId()).isNotNull();
        assertThat(holdings(pf)).isEqualTo("[" + tradeDate + "..null=2]");
        assertThat(prices()).isEqualTo("[]");
    }

    @Test
    void aRejectedTradeLoadsNoPrices() {
        assertRejected(() -> trade("1000"), 400, "Insufficient GBP cash");   // 10,000 against 1,000 of cash

        verify(yahoo, never()).closingPrices(any(), any(), any());
        assertThat(prices()).isEqualTo("[]");
    }
}
