package org.example.portfoliotracker.trades;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The recorded trade plus its effects: {@code cashAmount} is the signed change to cash (negative for a buy),
 * {@code currency} that cash's currency (the security's), {@code cashBalance} the balance in that currency
 * afterwards and {@code holdingQuantity} the quantity now held.
 */
public record TradeDto(Long transactionId, Long portfolioId, Long securityId, LocalDate date,
                       LocalDate settlementDate, BigDecimal quantity, BigDecimal price, String description,
                       String reference, BigDecimal cashAmount, String currency, BigDecimal cashBalance,
                       BigDecimal holdingQuantity) {
}
