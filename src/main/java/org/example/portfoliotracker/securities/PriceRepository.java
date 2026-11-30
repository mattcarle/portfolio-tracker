package org.example.portfoliotracker.securities;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface PriceRepository extends JpaRepository<Price, Long> {

    /** The first and last dates with a stored price; both null if the security has none. */
    record DateRange(LocalDate first, LocalDate last) {
    }

    @Query("select new org.example.portfoliotracker.securities.PriceRepository$DateRange(min(p.date), max(p.date)) "
            + "from Price p where p.securityId = :securityId")
    DateRange findDateRange(@Param("securityId") Long securityId);

    List<Price> findBySecurityIdAndDateBetween(Long securityId, LocalDate from, LocalDate to);
}
