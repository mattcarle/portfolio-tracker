package org.example.portfoliotracker.securities;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A closing price, in the security's currency (major units: pounds, not pence). */
public record PriceDto(LocalDate date, BigDecimal price) {
}
