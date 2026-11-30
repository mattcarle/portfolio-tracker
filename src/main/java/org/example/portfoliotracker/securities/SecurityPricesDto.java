package org.example.portfoliotracker.securities;

import java.util.List;

/**
 * Closing prices of a security for the days it traded within the requested dates, oldest first. Prices are in
 * {@code currency}; when the market quotes in a minor unit ({@code priceDivisor} 100) they are already converted.
 */
public record SecurityPricesDto(Long securityId, String symbol, String currency, int priceDivisor,
                                List<PriceDto> prices) {
}
