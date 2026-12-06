package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/** A transfer of cash in one currency from one of the user's portfolios to another. */
public record TransferRequest(
        @NotNull Long fromPortfolioId,
        @NotNull Long toPortfolioId,
        @NotNull @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String currency,
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Size(max = 500) String description,
        @Size(max = 100) String reference) {
}
