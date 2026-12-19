package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.securities.SecurityResult.Identifiers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityFtSymbolTest extends DatabaseTestSupport {

    @Autowired SecurityService service;

    SecurityRequest request(String ftSymbol) {
        return new SecurityRequest("Vanguard ETF", SecurityType.ETF, "GBP", "London", 1, true, null,
                new Identifiers("VALL.L", null, null, null, ftSymbol));
    }

    @Test
    void theFtSymbolIsStoredReplacedAndRemoved() {
        SecurityDto created = service.create(request(" vall:lse:gbp "));
        assertThat(created.identifiers().ftSymbol()).isEqualTo("VALL:LSE:GBP");

        assertThat(service.update(created.id(), request("VALL:MIL:EUR")).identifiers().ftSymbol()).isEqualTo("VALL:MIL:EUR");
        assertThat(service.update(created.id(), request(null)).identifiers().ftSymbol()).isNull();
        assertThat(service.get(created.id()).identifiers().symbol()).isEqualTo("VALL.L");
    }
}
