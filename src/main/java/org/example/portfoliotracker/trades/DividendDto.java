package org.example.portfoliotracker.trades;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The recorded dividend: {@code currency} is the security's and {@code cashBalance} the portfolio's balance in that
 * currency at the end of the dividend's date.
 */
public record DividendDto(Long transactionId, Long portfolioId, Long securityId, LocalDate date,
                          LocalDate settlementDate, BigDecimal amount, String currency, BigDecimal cashBalance,
                          String description, String reference) {
}
