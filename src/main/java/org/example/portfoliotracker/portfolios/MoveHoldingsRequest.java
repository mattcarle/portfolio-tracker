package org.example.portfoliotracker.portfolios;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The portfolio to move to, and the securities whose holdings are moved. */
public record MoveHoldingsRequest(@NotNull Long toPortfolioId, @NotEmpty List<@NotNull Long> securityIds) {
}
