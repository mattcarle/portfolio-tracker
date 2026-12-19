package org.example.portfoliotracker.securities;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface PriceRepository extends JpaRepository<Price, Long> {

    /** The first and last dates with a stored price; both null if the security has none. */
    record DateRange(LocalDate first, LocalDate last) {
    }

    @Query("select new org.example.portfoliotracker.securities.PriceRepository$DateRange(min(p.date), max(p.date)) "
            + "from Price p where p.securityId = :securityId")
    DateRange findDateRange(@Param("securityId") Long securityId);

    /** What the price table holds for a security: its first and last dates and how many prices came from each source. */
    interface PriceStats {
        Long getSecurityId();
        LocalDate getFirstDate();
        LocalDate getLastDate();
        long getYahooCount();
        long getFtCount();
    }

    String STATS = "select p.securityId as securityId, min(p.date) as firstDate, max(p.date) as lastDate, "
            + "count(case when p.source = 'YAHOO' then 1 end) as yahooCount, "
            + "count(case when p.source = 'FT' then 1 end) as ftCount from Price p ";

    @Query(STATS + "group by p.securityId")
    List<PriceStats> findStatsForAll();

    @Query(STATS + "where p.securityId = :securityId group by p.securityId")
    List<PriceStats> findStatsFor(@Param("securityId") Long securityId);

    /** The price of a date: the security's preferred source's if the date has one, otherwise the other's (for a query on alias p). */
    String PREFERRED = "(p.source = (select s.preferredSource from Security s where s.id = p.securityId) "
            + "or not exists (select 1 from Price y, Security s where y.securityId = p.securityId and s.id = p.securityId "
            + "and y.date = p.date and y.source = s.preferredSource))";

    /** The date of the latest price a source has for the security; null if it has none. */
    @Query("select max(p.date) from Price p where p.securityId = :securityId and p.source = :source")
    LocalDate findLatestDate(@Param("securityId") Long securityId, @Param("source") String source);

    List<Price> findBySecurityIdAndDateBetween(Long securityId, LocalDate from, LocalDate to);

    /**
     * For each of the securities, its latest price dated on or before asOf (none if it has no such price): the Yahoo
     * price if there is one for that date, otherwise the FT price.
     */
    @Query("select p from Price p where p.securityId in :securityIds and p.date = "
            + "(select max(p2.date) from Price p2 where p2.securityId = p.securityId and p2.date <= :asOf)"
            + " and " + PREFERRED)
    List<Price> findLatestOnOrBefore(@Param("securityIds") Collection<Long> securityIds, @Param("asOf") LocalDate asOf);

    /**
     * For each of the securities, the price before its latest one on or before asOf: the latest price dated strictly
     * before the date of that latest price (none if it has fewer than two such prices); Yahoo's price for that date
     * if there is one, otherwise FT's.
     */
    @Query("select p from Price p where p.securityId in :securityIds and p.date = "
            + "(select max(p2.date) from Price p2 where p2.securityId = p.securityId and p2.date < "
            + "(select max(p3.date) from Price p3 where p3.securityId = p.securityId and p3.date <= :asOf))"
            + " and " + PREFERRED)
    List<Price> findPreviousBefore(@Param("securityIds") Collection<Long> securityIds, @Param("asOf") LocalDate asOf);
}
