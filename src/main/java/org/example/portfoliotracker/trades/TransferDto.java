package org.example.portfoliotracker.trades;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The recorded transfer: one transaction in each portfolio, and each portfolio's cash balance in the currency at
 * the end of the transfer's date.
 */
public record TransferDto(Long fromTransactionId, Long toTransactionId, Long fromPortfolioId, Long toPortfolioId,
                          LocalDate date, LocalDate settlementDate, BigDecimal amount, String currency,
                          BigDecimal fromCashBalance, BigDecimal toCashBalance) {
}
