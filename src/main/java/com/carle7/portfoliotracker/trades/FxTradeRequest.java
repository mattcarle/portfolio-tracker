package com.carle7.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** An exchange of fromAmount of one currency for toAmount of another; rate is the units bought per unit sold. */
public record FxTradeRequest(
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @NotNull @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String fromCurrency,
        @NotNull @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String toCurrency,
        @NotNull @Positive @Digits(integer = 14, fraction = 10) BigDecimal rate,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal fromAmount,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal toAmount,
        @Size(max = 100) String reference) {
}
