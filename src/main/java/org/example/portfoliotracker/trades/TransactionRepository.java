package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface TransactionRepository extends JpaRepository<PortfolioTransaction, Long> {

    /** The 100 most recent transactions of the given types in a portfolio, newest first. */
    List<PortfolioTransaction> findTop100ByPortfolioIdAndTypeInOrderByDateDescIdDesc(
            Long portfolioId, Collection<String> types);

    /** Adds amount to the running balance of the portfolio's transactions in a currency dated after a date. */
    @Modifying(flushAutomatically = true)
    @Query("update PortfolioTransaction t set t.runningBalance = t.runningBalance + :amount "
            + "where t.portfolioId = :portfolioId and t.currency = :currency and t.date > :date")
    int shiftRunningBalances(@Param("portfolioId") Long portfolioId, @Param("currency") String currency,
                             @Param("date") LocalDate date, @Param("amount") BigDecimal amount);
}
