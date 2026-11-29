package org.example.portfoliotracker.holdings;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    @EntityGraph(attributePaths = {"security", "security.identifiers"})
    List<Holding> findByPortfolioIdOrderBySecurityNameAscFromDateAsc(Long portfolioId);
}
