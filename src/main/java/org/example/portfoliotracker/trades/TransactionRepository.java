package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionRepository extends JpaRepository<PortfolioTransaction, Long> {
}
