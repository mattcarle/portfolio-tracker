package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CashBalanceRepository extends JpaRepository<CashBalance, Long> {

    /** The most recent balance row for a portfolio. */
    Optional<CashBalance> findFirstByPortfolioIdOrderByAsOfDateDesc(Long portfolioId);
}
