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

    /** How many different securities each of the portfolios has held, on any date; portfolios that never held any are not listed. */
    @Query("select h.portfolioId as portfolioId, count(distinct h.security.id) as securities from Holding h "
            + "where h.portfolioId in :portfolioIds group by h.portfolioId")
    List<HoldingCount> countSecuritiesHeld(@Param("portfolioIds") java.util.Collection<Long> portfolioIds);

    interface HoldingCount {
        Long getPortfolioId();
        long getSecurities();
    }

    /** Of the given securities, the ids of those the portfolio has held on any date. */
    @Query("select distinct h.security.id from Holding h where h.portfolioId = :portfolioId and h.security.id in :securityIds")
    List<Long> findSecurityIdsHeld(@Param("portfolioId") Long portfolioId,
                                   @Param("securityIds") java.util.Collection<Long> securityIds);

    /** Moves every holding row of the given securities from one portfolio to another. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "UPDATE holding SET portfolio_id = :toId "
            + "WHERE portfolio_id = :fromId AND security_id IN (:securityIds)")
    int moveSecurities(@Param("fromId") Long fromId, @Param("toId") Long toId,
                       @Param("securityIds") java.util.Collection<Long> securityIds);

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
