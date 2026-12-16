package org.example.portfoliotracker.portfolios;

/** hasHoldings: the portfolio has held something, so it cannot have sub-portfolios. */
public record PortfolioDto(Long id, Long parentId, String name, String description, boolean active, boolean hasHoldings) {

    static PortfolioDto from(Portfolio p, boolean hasHoldings) {
        return new PortfolioDto(p.getId(), p.getParentId(), p.getName(), p.getDescription(), p.isActive(), hasHoldings);
    }
}
