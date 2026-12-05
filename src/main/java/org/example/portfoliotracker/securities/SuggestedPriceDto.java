package org.example.portfoliotracker.securities;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A price to suggest for a security on a date: the latest close on or before it, in the security's currency
 * (major units). {@code source} is DATABASE (the price table) or MARKET (fetched from Yahoo Finance).
 */
public record SuggestedPriceDto(LocalDate date, BigDecimal price, String source) {
}
