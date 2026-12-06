package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * New values for a transaction. For a trade (BUY or SELL) give quantity (positive buys, negative sells) and
 * price; its currency is the security's and the security cannot be changed. For a deposit or withdrawal give
 * amount (positive deposits, negative withdraws) and currency. For a dividend give a positive amount; its currency
 * is the security's. The fields that do not apply are ignored.
 */
public record TransactionUpdateRequest(
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @Digits(integer = 14, fraction = 6) BigDecimal quantity,
        @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal price,
        @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String currency,
        @Size(max = 100) String reference) {
}
