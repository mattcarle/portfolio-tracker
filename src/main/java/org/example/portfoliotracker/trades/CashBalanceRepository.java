package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CashBalanceRepository extends JpaRepository<CashBalance, Long> {

    /** The balance row in force the day before a date: the latest one dated strictly earlier. */
    Optional<CashBalance> findFirstByPortfolioIdAndCurrencyAndAsOfDateLessThanOrderByAsOfDateDesc(
            Long portfolioId, String currency, LocalDate date);

    /** The balance rows dated on or after a date, oldest first. */
    List<CashBalance> findByPortfolioIdAndCurrencyAndAsOfDateGreaterThanEqualOrderByAsOfDateAsc(
            Long portfolioId, String currency, LocalDate date);

    /** The most recent balance row for each currency a portfolio holds, by currency. */
    @Query("select b from CashBalance b where b.portfolioId = :portfolioId and b.asOfDate = "
            + "(select max(b2.asOfDate) from CashBalance b2 where b2.portfolioId = b.portfolioId "
            + "and b2.currency = b.currency) order by b.currency")
    List<CashBalance> findLatestPerCurrency(@Param("portfolioId") Long portfolioId);

    /** For each currency a portfolio holds, the balance row in force on a date (none if it has none by then). */
    @Query("select b from CashBalance b where b.portfolioId = :portfolioId and b.asOfDate = "
            + "(select max(b2.asOfDate) from CashBalance b2 where b2.portfolioId = b.portfolioId "
            + "and b2.currency = b.currency and b2.asOfDate <= :asOf) order by b.currency")
    List<CashBalance> findLatestOnOrBefore(@Param("portfolioId") Long portfolioId, @Param("asOf") LocalDate asOf);
}
