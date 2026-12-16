package org.example.portfoliotracker.holdings;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;

import java.util.List;

public interface HoldingRepository extends JpaRepository<Holding, Long> {

    /** The history of one security in a portfolio, oldest first. */
    List<Holding> findByPortfolioIdAndSecurity_IdOrderByFromDateAscIdAsc(Long portfolioId, Long securityId);

    @EntityGraph(attributePaths = {"security", "security.identifiers"})
    /** The earliest date any portfolio started holding the security; null if it has never been held. */
    @Query("select min(h.fromDate) from Holding h where h.security.id = :securityId")
    java.time.LocalDate findEarliestFromDate(@org.springframework.data.repository.query.Param("securityId") Long securityId);

    /** The ids of those of the portfolios that have ever held anything. */
    @Query("select distinct h.portfolioId from Holding h where h.portfolioId in :portfolioIds")
    List<Long> findPortfolioIdsWithHoldings(@Param("portfolioIds") java.util.Collection<Long> portfolioIds);

    List<Holding> findByPortfolioIdOrderBySecurityNameAscFromDateAsc(Long portfolioId);

    /** The currencies of the securities that have ever been held. */
    @Query("select distinct h.security.currency from Holding h where h.security.currency is not null")
    List<String> findHeldCurrencies();

    /** The earliest date any portfolio started holding a security in the currency; null if there is none. */
    @Query("select min(h.fromDate) from Holding h where h.security.currency = :currency")
    LocalDate findEarliestFromDateInCurrency(@Param("currency") String currency);

    /** A holding row together with the portfolio it belongs to. */
    interface HoldingRow {
        Long getId();
        Long getPortfolioId();
        String getPortfolioName();
        Long getSecurityId();
        LocalDate getFromDate();
        LocalDate getToDate();
        BigDecimal getQuantity();
    }

    /**
     * The holding rows of a portfolio and of every portfolio below it, at any depth, in one query: a recursive
     * common table expression walks down from the portfolio through parent_id. Each row carries the id and name of
     * the portfolio it belongs to.
     */
    @Query(nativeQuery = true, value = """
            WITH RECURSIVE tree(id) AS (
                SELECT id FROM portfolio WHERE id = :portfolioId
                UNION ALL
                SELECT c.id FROM portfolio c JOIN tree t ON c.parent_id = t.id WHERE c.is_active)
            SELECT h.id AS "id", h.portfolio_id AS "portfolioId", p.name AS "portfolioName",
                   h.security_id AS "securityId", h.from_date AS "fromDate", h.to_date AS "toDate",
                   h.quantity AS "quantity"
            FROM holding h
            JOIN tree ON tree.id = h.portfolio_id
            JOIN portfolio p ON p.id = h.portfolio_id
            """)
    List<HoldingRow> findUnderPortfolio(@Param("portfolioId") Long portfolioId);
}
