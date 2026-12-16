package org.example.portfoliotracker.trades;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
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

    /** The currencies that any portfolio has held cash in. */
    @Query("select distinct b.currency from CashBalance b")
    List<String> findCurrencies();

    /** The earliest date any portfolio has a balance in the currency; null if none has. */
    @Query("select min(b.asOfDate) from CashBalance b where b.currency = :currency")
    LocalDate findEarliestDate(@Param("currency") String currency);

    /** A balance row together with the portfolio it belongs to. */
    interface BalanceRow {
        Long getPortfolioId();
        String getPortfolioName();
        LocalDate getAsOfDate();
        BigDecimal getBalance();
        String getCurrency();
    }

    /**
     * For a portfolio and every portfolio below it, at any depth, the balance in force on a date in each currency
     * (the latest row dated on or before it), by portfolio name then currency. One query: a recursive common table
     * expression walks down from the portfolio through parent_id.
     */
    @Query(nativeQuery = true, value = """
            WITH RECURSIVE tree(id) AS (
                SELECT id FROM portfolio WHERE id = :portfolioId
                UNION ALL
                SELECT c.id FROM portfolio c JOIN tree t ON c.parent_id = t.id WHERE c.is_active)
            SELECT b.portfolio_id AS "portfolioId", p.name AS "portfolioName", b.as_of_date AS "asOfDate",
                   b.balance AS "balance", b.currency AS "currency"
            FROM cash_balance b
            JOIN tree ON tree.id = b.portfolio_id
            JOIN portfolio p ON p.id = b.portfolio_id
            WHERE b.as_of_date = (SELECT MAX(b2.as_of_date) FROM cash_balance b2
                                  WHERE b2.portfolio_id = b.portfolio_id AND b2.currency = b.currency
                                    AND b2.as_of_date <= :asOf)
            ORDER BY p.name, b.currency
            """)
    List<BalanceRow> findUnderPortfolioAsOf(@Param("portfolioId") Long portfolioId, @Param("asOf") LocalDate asOf);
}
