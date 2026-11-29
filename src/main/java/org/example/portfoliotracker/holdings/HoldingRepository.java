package org.example.portfoliotracker.holdings;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    /** The open-ended (current) holding of a security in a portfolio, if any. */
    Optional<Holding> findByPortfolioIdAndSecurity_IdAndToDateIsNull(Long portfolioId, Long securityId);

    @EntityGraph(attributePaths = {"security", "security.identifiers"})
    List<Holding> findByPortfolioIdOrderBySecurityNameAscFromDateAsc(Long portfolioId);
}
