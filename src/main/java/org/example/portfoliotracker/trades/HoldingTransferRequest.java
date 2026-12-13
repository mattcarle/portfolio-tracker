package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** A transfer of a whole holding of a security from one of the user's portfolios to another. */
public record HoldingTransferRequest(
        @NotNull Long fromPortfolioId,
        @NotNull Long toPortfolioId,
        @NotNull Long securityId,
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @Size(max = 500) String description,
        @Size(max = 100) String reference) {
}
