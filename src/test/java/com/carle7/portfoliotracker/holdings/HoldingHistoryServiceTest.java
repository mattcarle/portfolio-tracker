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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HoldingHistoryServiceTest extends DatabaseTestSupport {

    @Autowired HoldingHistoryService history;
    @Autowired HoldingRepository holdingRepository;
    @Autowired PriceRepository priceRepository;
    @Autowired FxRateRepository fxRates;

    String owner = "history-owner";
    long pf;

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
    }

    @Test
    void shortPeriodsSampleEveryWorkingDayAndLongOnesAtAStep() {
        // Mon 2026-03-02 .. Sun 2026-03-08: five working days
        assertThat(HoldingHistoryService.sampleDates(LocalDate.parse("2026-03-02"), LocalDate.parse("2026-03-08")))
                .hasSize(6)   // the end date (a Sunday) is always included
                .first().isEqualTo(LocalDate.parse("2026-03-02"));
        List<LocalDate> year = HoldingHistoryService.sampleDates(LocalDate.parse("2025-03-02"), LocalDate.parse("2026-03-02"));
        assertThat(year.size()).isLessThanOrEqualTo(HoldingHistoryService.MAX_POINTS + 2);
        assertThat(year.get(year.size() - 1)).isEqualTo(LocalDate.parse("2026-03-02"));
    }

    @Test
    void valuesTheHoldingsOnEachDateInTheReferenceCurrency() {
        Security gbp = newSecurity("Alpha", "GBP");
        Security usd = newSecurity("Acme", "USD");
        holdingRepository.save(new Holding(pf, gbp, LocalDate.parse("2026-03-01"), null, d("10")));
        holdingRepository.save(new Holding(pf, usd, LocalDate.parse("2026-03-01"), null, d("10")));
        for (String day : List.of("2026-03-02", "2026-03-03")) {
            priceRepository.save(new Price(gbp.getId(), LocalDate.parse(day), d("5")));
            priceRepository.save(new Price(usd.getId(), LocalDate.parse(day), d(day.endsWith("02") ? "10" : "20")));
            fxRates.save(new FxRate("USD", "GBP", LocalDate.parse(day), d("0.5"), FxRate.SOURCE_YAHOO));
        }

        HoldingHistoryDto h = history.history(owner, pf, LocalDate.parse("2026-03-02"), LocalDate.parse("2026-03-03"), null, false, null);

        assertThat(h.referenceCurrency()).isEqualTo("GBP");
        assertThat(h.points()).hasSize(2);
        assertThat(h.points().get(0).marketValue()).isEqualByComparingTo("100.00");   // 50 + 100 * 0.5
        assertThat(h.points().get(1).marketValue()).isEqualByComparingTo("150.00");   // 50 + 200 * 0.5
        assertThat(h.points().get(1).items()).extracting(HoldingHistoryDto.Item::name).containsExactly("Acme", "Alpha");
        assertThat(h.points().get(1).items().get(0).price()).isEqualByComparingTo("20");   // in USD, not converted
        assertThat(h.missingRates()).isEmpty();
    }

    @Test
    void aBadPeriodIsRejected() {
        assertThatThrownBy(() -> history.history(owner, pf, LocalDate.parse("2026-03-03"), LocalDate.parse("2026-03-02"), null, false, null))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void onlyTheIncludedHoldingsAreCounted() {
        Security a = newSecurity("Alpha", "GBP");
        Security b = newSecurity("Beta", "GBP");
        holdingRepository.save(new Holding(pf, a, LocalDate.parse("2026-03-01"), null, d("10")));
        holdingRepository.save(new Holding(pf, b, LocalDate.parse("2026-03-01"), null, d("10")));
        priceRepository.save(new Price(a.getId(), LocalDate.parse("2026-03-02"), d("5")));
        priceRepository.save(new Price(b.getId(), LocalDate.parse("2026-03-02"), d("7")));

        HoldingHistoryDto h = history.history(owner, pf, LocalDate.parse("2026-03-02"), LocalDate.parse("2026-03-02"), null, false,
                java.util.Set.of(pf + ":" + b.getId()));

        assertThat(h.points().get(0).marketValue()).isEqualByComparingTo("70.00");
        assertThat(h.points().get(0).items()).extracting(HoldingHistoryDto.Item::name).containsExactly("Beta");
    }
}
