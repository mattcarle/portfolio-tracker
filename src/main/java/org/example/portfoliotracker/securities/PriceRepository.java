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

    List<Price> findBySecurityIdAndDateBetween(Long securityId, LocalDate from, LocalDate to);

    /** For each of the securities, its latest price dated on or before asOf (none if it has no such price). */
    @Query("select p from Price p where p.securityId in :securityIds and p.date = "
            + "(select max(p2.date) from Price p2 where p2.securityId = p.securityId and p2.date <= :asOf)")
    List<Price> findLatestOnOrBefore(@Param("securityIds") Collection<Long> securityIds, @Param("asOf") LocalDate asOf);

    /**
     * For each of the securities, the price before its latest one on or before asOf: the latest price dated strictly
     * before the date of that latest price (none if it has fewer than two such prices).
     */
    @Query("select p from Price p where p.securityId in :securityIds and p.date = "
            + "(select max(p2.date) from Price p2 where p2.securityId = p.securityId and p2.date < "
            + "(select max(p3.date) from Price p3 where p3.securityId = p.securityId and p3.date <= :asOf))")
    List<Price> findPreviousBefore(@Param("securityIds") Collection<Long> securityIds, @Param("asOf") LocalDate asOf);
}
