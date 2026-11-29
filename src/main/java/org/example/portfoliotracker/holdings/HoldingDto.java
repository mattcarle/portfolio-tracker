package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.securities.IdentifierType;
import org.example.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.time.LocalDate;

public record HoldingDto(Long id, Long securityId, String securityName, String symbol, String currency,
                         LocalDate fromDate, LocalDate toDate, BigDecimal quantity) {

    static HoldingDto from(Holding h) {
        Security s = h.getSecurity();
        return new HoldingDto(h.getId(), s.getId(), s.getName(), s.identifier(IdentifierType.TICKER),
                s.getCurrency(), h.getFromDate(), h.getToDate(), h.getQuantity());
    }
}
