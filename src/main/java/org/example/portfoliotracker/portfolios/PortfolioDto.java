package org.example.portfoliotracker.portfolios;

public record PortfolioDto(Long id, Long parentId, String name, String description, boolean active) {

    static PortfolioDto from(Portfolio p) {
        return new PortfolioDto(p.getId(), p.getParentId(), p.getName(), p.getDescription(), p.isActive());
    }
}
