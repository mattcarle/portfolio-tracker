package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A trade: positive quantity buys, negative quantity sells. */
public record TradeRequest(
        @NotNull Long portfolioId,
        @NotNull Long securityId,
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @NotNull @Digits(integer = 14, fraction = 6) BigDecimal quantity,
        @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal price,
        @Size(max = 500) String description,
        @Size(max = 100) String reference) {
}
