package org.example.portfoliotracker.portfolios;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for creating or replacing a portfolio. A null parentId makes it a top-level portfolio. */
public record PortfolioRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 200) String providerName,
        Long parentId,
        Boolean active) {
}
