package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface TransactionRepository extends JpaRepository<PortfolioTransaction, Long> {

    /** The 100 most recent transactions of the given types in a portfolio, newest first. */
    List<PortfolioTransaction> findTop100ByPortfolioIdAndTypeInOrderByDateDescIdDesc(
            Long portfolioId, Collection<String> types);
}
