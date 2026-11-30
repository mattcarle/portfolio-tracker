package org.example.portfoliotracker.holdings;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    /** The history of one security in a portfolio, oldest first. */
    List<Holding> findByPortfolioIdAndSecurity_IdOrderByFromDateAscIdAsc(Long portfolioId, Long securityId);

    @EntityGraph(attributePaths = {"security", "security.identifiers"})
    List<Holding> findByPortfolioIdOrderBySecurityNameAscFromDateAsc(Long portfolioId);
}
