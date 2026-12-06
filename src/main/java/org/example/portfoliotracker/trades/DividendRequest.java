package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A dividend received on a security, in the security's currency. The settlement date and reference are optional. */
public record DividendRequest(
        @NotNull Long portfolioId,
        @NotNull Long securityId,
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Size(max = 500) String description,
        @Size(max = 100) String reference) {
}
