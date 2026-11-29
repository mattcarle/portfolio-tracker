package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.securities.SecurityResult.Identifiers;

/** A security as stored in the database. */
public record SecurityDto(Long id, String name, SecurityType type, String currency, String exchange,
                          int priceDivisor, boolean active, Identifiers identifiers) {

    static SecurityDto from(Security s) {
        return new SecurityDto(s.getId(), s.getName(), s.getType(), s.getCurrency(), s.getExchange(), s.getPriceDivisor(), s.isActive(),
                new Identifiers(s.identifier(IdentifierType.TICKER), s.identifier(IdentifierType.ISIN),
                        s.identifier(IdentifierType.SEDOL), s.identifier(IdentifierType.CUSIP)));
    }
}
