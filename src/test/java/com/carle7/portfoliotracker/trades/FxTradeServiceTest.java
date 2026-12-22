package com.carle7.portfoliotracker.trades;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import com.carle7.portfoliotracker.cash.CashRequest;
import com.carle7.portfoliotracker.cash.CashService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FxTradeServiceTest extends DatabaseTestSupport {

    @Autowired FxTradeService fxTrades;
    @Autowired TransactionService transactionService;
    @Autowired CashService cash;

    String owner = "fx-owner";
    long portfolio;

    @BeforeEach
    void setUp() {
        portfolio = newPortfolio(newUser(owner));
        cash.create(owner, new CashRequest(portfolio, day("2026-03-01"), d("100"), "GBP", null, null, null));
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    FxTradeRequest request(String from, String to, String rate, String fromAmount, String toAmount) {
        return new FxTradeRequest(day("2026-03-05"), day("2026-03-09"), from, to, d(rate), d(fromAmount), d(toAmount), "FX-REF");
    }

    TransactionDto only(String currency) {
        return transactionService.list(owner, portfolio, currency).transactions().get(0);
    }

    @Test
    void movesCashFromOneCurrencyToTheOther() {
        fxTrades.create(owner, portfolio, request("GBP", "USD", "1.25", "40", "50"));

        assertAmount(only("GBP").runningBalance(), "60");
        assertAmount(only("USD").runningBalance(), "50");
        assertThat(only("USD").fx().fromCurrency()).isEqualTo("GBP");
        assertAmount(only("USD").fx().fromAmount(), "40");
        assertAmount(only("USD").price(), "1.25");
    }

    @Test
    void cannotSellMoreThanIsHeld() {
        assertThatThrownBy(() -> fxTrades.create(owner, portfolio, request("GBP", "USD", "1.25", "200", "250")))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Insufficient GBP");
    }

    @Test
    void anEditCorrectsBothBalances() {
        TransactionDto made = fxTrades.create(owner, portfolio, request("GBP", "USD", "1.25", "40", "50"));

        fxTrades.update(owner, portfolio, made.id(), request("GBP", "EUR", "1.2", "100", "120"));

        assertAmount(only("GBP").runningBalance(), "0");
        assertAmount(only("EUR").runningBalance(), "120");
        assertThat(transactionService.list(owner, portfolio, "USD").transactions()).isEmpty();
    }

    @Test
    void deletingOneLegDeletesBoth() {
        TransactionDto made = fxTrades.create(owner, portfolio, request("GBP", "USD", "1.25", "40", "50"));

        transactionService.delete(owner, portfolio, made.id());

        assertAmount(only("GBP").runningBalance(), "100");
        assertThat(transactionService.list(owner, portfolio, "USD").transactions()).isEmpty();
    }
}
