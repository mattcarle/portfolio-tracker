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

    /**
     * The portfolio trades (BUY and SELL) in the given securities dated on or before asOf, grouped by security
     * and in the order they happened (by date, then by when they were recorded).
     */
    @Query("select new org.example.portfoliotracker.trades.TransactionRepository$TradeLine("
            + "t.securityId, t.quantity, t.price) from PortfolioTransaction t "
            + "where t.portfolioId = :portfolioId and t.securityId in :securityIds "
            + "and t.type in ('BUY', 'SELL') and t.date <= :asOf order by t.securityId, t.date, t.id")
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

    /** Adds amount to the running balance of the portfolio's transactions in a currency dated after a date. */
    @Modifying(flushAutomatically = true)
    @Query("update PortfolioTransaction t set t.runningBalance = t.runningBalance + :amount "
            + "where t.portfolioId = :portfolioId and t.currency = :currency and t.date > :date")
    int shiftRunningBalances(@Param("portfolioId") Long portfolioId, @Param("currency") String currency,
                             @Param("date") LocalDate date, @Param("amount") BigDecimal amount);

    /** Every transaction of a portfolio in a currency, in the order they happened (by date, then id). */
    List<PortfolioTransaction> findByPortfolioIdAndCurrencyOrderByDateAscIdAsc(Long portfolioId, String currency);
}
