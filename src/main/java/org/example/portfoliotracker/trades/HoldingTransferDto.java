package org.example.portfoliotracker.trades;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The recorded transfer of a holding: one transaction in each portfolio, the quantity moved, and the cost per unit
 * it carried (the average cost in the portfolio it left; null if that was not known).
 */
public record HoldingTransferDto(Long fromTransactionId, Long toTransactionId, Long fromPortfolioId,
                                 Long toPortfolioId, Long securityId, LocalDate date, LocalDate settlementDate,
                                 BigDecimal quantity, BigDecimal averageCost) {
}
