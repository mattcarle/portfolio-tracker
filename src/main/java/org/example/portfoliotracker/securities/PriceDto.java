package org.example.portfoliotracker.securities;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A closing price, in the security's currency (major units: pounds, not pence), and where it came from (YAHOO or FT). */
public record PriceDto(LocalDate date, BigDecimal price, String source) {
}
