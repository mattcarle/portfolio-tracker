package org.example.portfoliotracker.securities;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A closing price, in the security's currency (major units: pounds, not pence), and where it came from (YAHOO or FT).
 * {@code asOf} is the time the price is as of, if the source gave one; otherwise null.
 */
public record PriceDto(LocalDate date, BigDecimal price, String source, Instant asOf) {
    public PriceDto(LocalDate date, BigDecimal price, String source) {
        this(date, price, source, null);
    }
}
