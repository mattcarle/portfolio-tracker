package org.example.portfoliotracker.cash;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The recorded cash transaction and the portfolio's cash balance after it. */
public record CashDto(Long transactionId, Long portfolioId, LocalDate date, String type, BigDecimal amount,
                      String currency, BigDecimal cashBalance, String description) {
}
