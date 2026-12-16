package org.example.portfoliotracker.portfolios;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body for creating or replacing a portfolio. The parentId is required: the only top-level portfolio is the user's "All". */
public record PortfolioRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 200) String description,
        Long parentId,
        Boolean active) {
}
