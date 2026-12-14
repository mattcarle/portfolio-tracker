package org.example.portfoliotracker.fx;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.holdings.Holding;
import org.example.portfoliotracker.holdings.HoldingRepository;
import org.example.portfoliotracker.securities.PriceSource.ClosingPrices;
import org.example.portfoliotracker.securities.PriceSource.DailyClose;
import org.example.portfoliotracker.securities.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.ResourceAccessException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class FxRateServiceTest extends DatabaseTestSupport {

    @Autowired FxRateService fx;
    @Autowired FxRateRepository rates;
    @Autowired HoldingRepository holdingRepository;
    @Autowired CashService cash;

    String owner = "fx-owner";
    long pf;

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));   // the user's reference currency is GBP
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    void held(Security security) {
        holdingRepository.save(new Holding(pf, security, day("2026-03-02"), null, d("10")));
    }

    void quote(String symbol, String... dateAndRate) {
        List<DailyClose> closes = new java.util.ArrayList<>();
        for (int i = 0; i < dateAndRate.length; i += 2) closes.add(new DailyClose(day(dateAndRate[i]), d(dateAndRate[i + 1])));
        when(yahoo.closingPrices(eq(symbol), any(), any())).thenReturn(new ClosingPrices("GBP", closes));
    }

    @Test
    void fetchesTheRatesOfEachHeldCurrencyAgainstTheReferenceCurrency() {
        held(newSecurity("Acme", "USD"));
        quote("USDGBP=X", "2026-03-02", "0.79", "2026-03-03", "0.80", "2026-03-04", "0.81");

        FxRateService.Result result = fx.refreshAll(false);

        assertThat(result.ratesStored()).isEqualTo(3);
        assertThat(result.pairsFailed()).isZero();
        assertAmount(fx.rate("USD", "GBP", day("2026-03-03")).orElseThrow().rate(), "0.80");
        assertThat(fx.refreshAll(false).ratesStored()).isZero();   // nothing changed
    }

    @Test
    void usesTheLatestRateOnOrBeforeTheDate() {
        held(newSecurity("Acme", "USD"));
        quote("USDGBP=X", "2026-03-02", "0.79", "2026-03-04", "0.81");
        fx.refreshAll(false);

        FxRateService.Rate rate = fx.rate("USD", "GBP", day("2026-03-06")).orElseThrow();   // 3 Mar and later have none but 4 Mar

        assertAmount(rate.rate(), "0.81");
        assertThat(rate.date()).isEqualTo(day("2026-03-04"));
        assertThat(fx.rate("USD", "GBP", day("2026-03-01"))).isEmpty();   // before the first rate
    }

    @Test
    void theInverseRateIsUsedForThePairTheOtherWayRound() {
        held(newSecurity("Acme", "USD"));
        quote("USDGBP=X", "2026-03-02", "0.80");
        fx.refreshAll(false);

        assertAmount(fx.rate("GBP", "USD", day("2026-03-02")).orElseThrow().rate(), "1.25");
    }

    @Test
    void aCurrencyIsWorthOneOfItself() {
        assertAmount(fx.rate("GBP", "GBP", day("2026-03-02")).orElseThrow().rate(), "1");
    }

    @Test
    void aPairWithNoRatesHasNoRate() {
        assertThat(fx.rate("USD", "GBP", day("2026-03-02"))).isEmpty();
    }

    @Test
    void ifYahooHasOnlyTheOtherDirectionOfAPairThatIsUsed() {
        held(newSecurity("Euro Co", "EUR"));
        quote("GBPEUR=X", "2026-03-02", "1.25");   // EURGBP=X is unknown to the stub

        assertThat(fx.refreshAll(false).ratesStored()).isEqualTo(1);

        assertAmount(fx.rate("EUR", "GBP", day("2026-03-02")).orElseThrow().rate(), "0.8");
    }

    @Test
    void cashInACurrencyNeedsItsRateToo() {
        cash.create(owner, new CashRequest(pf, day("2026-03-02"), d("100"), "EUR", null, null, null));
        quote("EURGBP=X", "2026-03-02", "0.86");

        fx.refreshAll(false);

        assertAmount(fx.rate("EUR", "GBP", day("2026-03-02")).orElseThrow().rate(), "0.86");
    }

    @Test
    void aPairThatFailsIsCountedAndDoesNotStopTheOthers() {
        held(newSecurity("Acme", "USD"));
        held(newSecurity("Euro Co", "EUR"));
        when(yahoo.closingPrices(eq("USDGBP=X"), any(), any())).thenThrow(new ResourceAccessException("down"));
        quote("EURGBP=X", "2026-03-02", "0.86");

        FxRateService.Result result = fx.refreshAll(false);

        assertThat(result.pairsFailed()).isEqualTo(1);
        assertThat(result.ratesStored()).isEqualTo(1);
    }

    @Test
    void aChangedRateIsCorrected() {
        held(newSecurity("Acme", "USD"));
        quote("USDGBP=X", "2026-03-02", "0.79");
        fx.refreshAll(false);
        quote("USDGBP=X", "2026-03-02", "0.795");

        assertThat(fx.refreshAll(false).ratesStored()).isEqualTo(1);

        assertAmount(fx.rate("USD", "GBP", day("2026-03-02")).orElseThrow().rate(), "0.795");
        assertThat(rates.count()).isEqualTo(1);
    }

    @Test
    void aTradeLoadsTheRatesFromItsDate() {
        var usd = newSecurity("Acme", "USD");
        quote("USDGBP=X", "2026-03-02", "0.79", "2026-03-03", "0.80");

        fx.onSecurityTraded(new org.example.portfoliotracker.securities.SecurityTradedEvent(usd.getId(), day("2026-03-02")));

        assertThat(rates.count()).isEqualTo(2);
        assertAmount(fx.rate("USD", "GBP", day("2026-03-03")).orElseThrow().rate(), "0.80");
    }

    @Test
    void aTradeInTheReferenceCurrencyNeedsNoRates() {
        var gbp = newSecurity("Alpha", "GBP");

        fx.onSecurityTraded(new org.example.portfoliotracker.securities.SecurityTradedEvent(gbp.getId(), day("2026-03-02")));

        assertThat(rates.count()).isZero();
    }

    @Test
    void pairStatsSayWhatIsStoredForEachPair() {
        held(newSecurity("Acme", "USD"));
        quote("USDGBP=X", "2026-03-02", "0.79", "2026-03-04", "0.81");
        fx.refreshAll(false);

        var stats = rates.findPairStats();

        assertThat(stats).hasSize(1);
        assertThat(stats.get(0).getBaseCurrency().trim()).isEqualTo("USD");
        assertThat(stats.get(0).getFirstDate()).isEqualTo(day("2026-03-02"));
        assertThat(stats.get(0).getLastDate()).isEqualTo(day("2026-03-04"));
        assertThat(stats.get(0).getCount()).isEqualTo(2);
    }
}
