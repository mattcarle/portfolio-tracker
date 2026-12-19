package org.example.portfoliotracker.securities;

import org.example.portfoliotracker.securities.SecurityResult.Identifiers;

import java.time.LocalDate;

/** A security as stored in the database, with a summary of the prices held for it. */
public record SecurityDto(Long id, String name, SecurityType type, String currency, String exchange,
                          int priceDivisor, boolean active, String preferredSource, Identifiers identifiers, PriceData prices) {

    /** The price table's coverage of a security: first and last dates (null if none) and the counts by source (Yahoo, FT). */
    public record PriceData(LocalDate fromDate, LocalDate toDate, long yahooCount, long ftCount) {

        static final PriceData NONE = new PriceData(null, null, 0, 0);

        static PriceData of(PriceRepository.PriceStats s) {
            return s == null ? NONE : new PriceData(s.getFirstDate(), s.getLastDate(), s.getYahooCount(),
                    s.getFtCount());
        }
    }

    static SecurityDto from(Security s, PriceRepository.PriceStats stats) {
        return new SecurityDto(s.getId(), s.getName(), s.getType(), s.getCurrency(), s.getExchange(), s.getPriceDivisor(), s.isActive(), s.getPreferredSource(),
                new Identifiers(s.identifier(IdentifierType.TICKER), s.identifier(IdentifierType.ISIN),
                        s.identifier(IdentifierType.SEDOL), s.identifier(IdentifierType.CUSIP), s.identifier(IdentifierType.FT)),
                PriceData.of(stats));
    }
}
