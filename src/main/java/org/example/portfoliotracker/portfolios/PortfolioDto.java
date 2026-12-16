package org.example.portfoliotracker.portfolios;

/** holdingCount: how many different securities the portfolio has held on any date; if any, it cannot have sub-portfolios. */
public record PortfolioDto(Long id, Long parentId, String name, String description, boolean active, int holdingCount) {

    static PortfolioDto from(Portfolio p, int holdingCount) {
        return new PortfolioDto(p.getId(), p.getParentId(), p.getName(), p.getDescription(), p.isActive(), holdingCount);
    }
}
