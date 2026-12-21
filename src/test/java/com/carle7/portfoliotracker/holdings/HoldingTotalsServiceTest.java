package com.carle7.portfoliotracker.holdings;

import com.carle7.portfoliotracker.DatabaseTestSupport;
import com.carle7.portfoliotracker.fx.FxRate;
import com.carle7.portfoliotracker.fx.FxRateRepository;
import com.carle7.portfoliotracker.securities.Price;
import com.carle7.portfoliotracker.securities.PriceRepository;
import com.carle7.portfoliotracker.securities.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldingTotalsServiceTest extends DatabaseTestSupport {

    @Autowired HoldingTotalsService totals;
    @Autowired HoldingRepository holdingRepository;
    @Autowired PriceRepository priceRepository;
    @Autowired FxRateRepository fxRates;

    String owner = "totals-owner";
    long pf;
    static final LocalDate DAY = LocalDate.parse("2026-03-10");

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
    }

    void held(Security s, String quantity, String price) {
        holdingRepository.save(new Holding(pf, s, LocalDate.parse("2026-03-03"), null, d(quantity)));
        priceRepository.save(new Price(s.getId(), DAY, d(price)));
    }

    void rate(String base, String quote, String rate) {
        fxRates.save(new FxRate(base, quote, DAY, d(rate), FxRate.SOURCE_YAHOO));
    }

    @Test
    void addsUpCurrenciesInTheReferenceCurrency() {
        held(newSecurity("Alpha", "GBP"), "10", "5");     // 50 GBP
        held(newSecurity("Acme", "USD"), "10", "10");     // 100 USD = 80 GBP
        rate("USD", "GBP", "0.8");

        HoldingTotalsDto t = totals.totals(owner, pf, DAY, null, null, false);

        assertThat(t.referenceCurrency()).isEqualTo("GBP");
        assertAmount(t.total().marketValue(), "130.00");
        assertThat(t.currencies()).hasSize(2);
        assertThat(t.missingRates()).isEmpty();
    }

    @Test
    void aCurrencyWithoutARateIsLeftOutAndReported() {
        held(newSecurity("Alpha", "GBP"), "10", "5");
        held(newSecurity("Acme", "USD"), "10", "10");

        HoldingTotalsDto t = totals.totals(owner, pf, DAY, null, null, false);

        assertAmount(t.total().marketValue(), "50.00");
        assertThat(t.missingRates()).containsExactly("USD");
        assertThat(t.complete()).isFalse();
    }

    @Test
    void anotherReferenceCurrencyCanBeAskedFor() {
        held(newSecurity("Alpha", "GBP"), "10", "5");
        rate("GBP", "USD", "1.25");

        HoldingTotalsDto t = totals.totals(owner, pf, DAY, null, "usd", false);

        assertThat(t.referenceCurrency()).isEqualTo("USD");
        assertAmount(t.total().marketValue(), "62.50");
    }

    @Test
    void aFundCurrencyCodeCannotBeTheReference() {
        assertThatThrownBy(() -> totals.totals(owner, pf, DAY, null, "XAU", false))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void onlyTheIncludedHoldingsAreAddedUp() {
        Security alpha = newSecurity("Alpha", "GBP");
        held(alpha, "10", "5");
        held(newSecurity("Beta", "GBP"), "10", "7");

        HoldingTotalsDto t = totals.totals(owner, pf, DAY, null, null, false, java.util.Set.of(pf + ":" + alpha.getId()));

        assertAmount(t.total().marketValue(), "50.00");
    }
}
