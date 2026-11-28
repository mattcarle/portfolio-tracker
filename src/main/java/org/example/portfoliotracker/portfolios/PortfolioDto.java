package org.example.portfoliotracker.portfolios;

public record PortfolioDto(Long id, Long parentId, String name, String providerName, boolean active) {

    static PortfolioDto from(Portfolio p) {
        return new PortfolioDto(p.getId(), p.getParentId(), p.getName(), p.getProviderName(), p.isActive());
    }
}
