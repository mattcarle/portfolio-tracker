package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityServicePriceDataTest extends DatabaseTestSupport {

    @Autowired SecurityService service;
    @Autowired PriceRepository priceRepository;

    @Test
    void securitiesShowTheDatesAndCountsOfTheirPrices() {
        Security fund = newSecurity("Fund", "GBP");
        Security bare = newSecurity("Bare", "GBP");
        priceRepository.save(new Price(fund.getId(), LocalDate.parse("2026-03-02"), new BigDecimal("1.2345")));
        priceRepository.save(new Price(fund.getId(), LocalDate.parse("2026-03-03"), new BigDecimal("1.2")));
        priceRepository.save(new Price(fund.getId(), LocalDate.parse("2026-03-04"), new BigDecimal("1.3"), Price.SOURCE_FT));

        SecurityDto.PriceData data = service.get(fund.getId()).prices();

        assertThat(data.fromDate()).isEqualTo(LocalDate.parse("2026-03-02"));
        assertThat(data.toDate()).isEqualTo(LocalDate.parse("2026-03-04"));
        assertThat(data.yahooCount()).isEqualTo(2);
        assertThat(data.ftCount()).isEqualTo(1);
        assertThat(data.totalCount()).isEqualTo(3);
        assertThat(service.list().stream().filter(s -> s.id().equals(fund.getId())).findFirst().orElseThrow().prices())
                .isEqualTo(data);
        SecurityDto.PriceData none = service.get(bare.getId()).prices();
        assertThat(none.fromDate()).isNull();
        assertThat(none.totalCount()).isZero();
    }
}
