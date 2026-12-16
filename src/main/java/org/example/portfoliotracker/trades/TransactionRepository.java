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

    /** One trade: a positive quantity bought, a negative quantity sold, at the given price. */
    record TradeLine(Long securityId, BigDecimal quantity, BigDecimal price) {
    }

    /** A trade in one portfolio. */
    record PortfolioTradeLine(Long portfolioId, Long securityId, BigDecimal quantity, BigDecimal price) {
        public TradeLine line() {
            return new TradeLine(securityId, quantity, price);
        }
    }

    /**
     * The BUY and SELL trades in the given securities (and the transfers of holdings between portfolios, which move a
     * quantity at its cost), in any of the given portfolios, dated on or before asOf,
     * grouped by portfolio and security and in the order they happened (by date, then by when they were recorded).
     */
    @Query("select new org.example.portfoliotracker.trades.TransactionRepository$PortfolioTradeLine("
            + "t.portfolioId, t.securityId, t.quantity, t.price) from PortfolioTransaction t "
            + "where t.portfolioId in :portfolioIds and t.securityId in :securityIds "
            + "and t.type in ('BUY', 'SELL', 'TRANSFER_INTERNAL_HOLDING', 'TRANSFER_IN', 'TRANSFER_OUT') and t.date <= :asOf "
            + "order by t.portfolioId, t.securityId, t.date, t.id")
    List<PortfolioTradeLine> findTradesInPortfolios(@Param("portfolioIds") Collection<Long> portfolioIds,
                                                    @Param("securityIds") Collection<Long> securityIds,
                                                    @Param("asOf") LocalDate asOf);

    /**
     * The portfolio trades (BUY and SELL) in the given securities dated on or before asOf, grouped by security
     * and in the order they happened (by date, then by when they were recorded).
     */
    @Query("select new org.example.portfoliotracker.trades.TransactionRepository$TradeLine("
            + "t.securityId, t.quantity, t.price) from PortfolioTransaction t "
            + "where t.portfolioId = :portfolioId and t.securityId in :securityIds "
            + "and t.type in ('BUY', 'SELL', 'TRANSFER_INTERNAL_HOLDING', 'TRANSFER_IN', 'TRANSFER_OUT') "
            + "and t.date <= :asOf order by t.securityId, t.date, t.id")
    List<TradeLine> findTrades(@Param("portfolioId") Long portfolioId,
                                 @Param("securityIds") Collection<Long> securityIds, @Param("asOf") LocalDate asOf);

    /** The 100 most recent transactions of the given types in a portfolio, newest first. */
    List<PortfolioTransaction> findTop100ByPortfolioIdAndTypeInOrderByDateDescIdDesc(
            Long portfolioId, Collection<String> types);

    /** The 500 most recent transactions in a portfolio in one currency, newest first. */
    List<PortfolioTransaction> findTop500ByPortfolioIdAndCurrencyOrderByDateDescIdDesc(Long portfolioId, String currency);

    /** The currencies a portfolio has transactions in, the one with the most recent transaction first. */
    @Query("select t.currency from PortfolioTransaction t where t.portfolioId = :portfolioId and t.currency is not null "
            + "group by t.currency order by max(t.date) desc, max(t.id) desc")
    List<String> findCurrencies(@Param("portfolioId") Long portfolioId);

    /** Moves every transaction in the given securities from one portfolio to another (cash balances are left as they are). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(nativeQuery = true, value = "UPDATE transaction SET portfolio_id = :toId "
            + "WHERE portfolio_id = :fromId AND security_id IN (:securityIds)")
    int moveSecurities(@Param("fromId") Long fromId, @Param("toId") Long toId,
                       @Param("securityIds") Collection<Long> securityIds);

    /** Adds amount to the running balance of the portfolio's transactions in a currency dated after a date. */
    @Modifying(flushAutomatically = true)
    @Query("update PortfolioTransaction t set t.runningBalance = t.runningBalance + :amount "
            + "where t.portfolioId = :portfolioId and t.currency = :currency and t.date > :date")
    int shiftRunningBalances(@Param("portfolioId") Long portfolioId, @Param("currency") String currency,
                             @Param("date") LocalDate date, @Param("amount") BigDecimal amount);

    /** Every transaction of a portfolio in a currency, in the order they happened (by date, then id). */
    List<PortfolioTransaction> findByPortfolioIdAndCurrencyOrderByDateAscIdAsc(Long portfolioId, String currency);

    /** A deposit or withdrawal together with the portfolio it belongs to. */
    interface CashRow {
        Long getId();
        Long getPortfolioId();
        String getPortfolioName();
        LocalDate getDate();
        String getType();
        BigDecimal getCashAmount();
        String getCurrency();
        BigDecimal getRunningBalance();
        String getDescription();
    }

    /**
     * The 100 most recent deposits and withdrawals of a portfolio and of every portfolio below it, at any depth,
     * newest first, in one query (a recursive common table expression walks down through parent_id).
     */
    @Query(nativeQuery = true, value = """
            WITH RECURSIVE tree(id) AS (
                SELECT id FROM portfolio WHERE id = :portfolioId
                UNION ALL
                SELECT c.id FROM portfolio c JOIN tree t ON c.parent_id = t.id WHERE c.is_active)
            SELECT t.id AS "id", t.portfolio_id AS "portfolioId", p.name AS "portfolioName", t.date AS "date",
                   t.type AS "type", t.cash_amount AS "cashAmount", t.currency AS "currency",
                   t.running_balance AS "runningBalance", t.description AS "description"
            FROM transaction t
            JOIN tree ON tree.id = t.portfolio_id
            JOIN portfolio p ON p.id = t.portfolio_id
            WHERE t.type IN ('DEPOSIT', 'WITHDRAWAL', 'INTEREST')
            ORDER BY t.date DESC, t.id DESC
            LIMIT 100
            """)
    List<CashRow> findRecentCashUnderPortfolio(@Param("portfolioId") Long portfolioId);
}
