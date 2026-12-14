package org.example.portfoliotracker.fx;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FxRateRepository extends JpaRepository<FxRate, Long> {

    /** The latest rate of a pair dated on or before a date (a pair's source rows for that date: the first by source). */
    Optional<FxRate> findFirstByBaseCurrencyAndQuoteCurrencyAndDateLessThanEqualOrderByDateDescIdAsc(
            String baseCurrency, String quoteCurrency, LocalDate date);

    /** The date of the latest rate stored for a pair; null if there is none. */
    @Query("select max(r.date) from FxRate r where r.baseCurrency = :base and r.quoteCurrency = :quote")
    LocalDate findLatestDate(@Param("base") String base, @Param("quote") String quote);

    /** What is stored for a currency pair. */
    interface PairStats {
        String getBaseCurrency();
        String getQuoteCurrency();
        LocalDate getFirstDate();
        LocalDate getLastDate();
        long getCount();
    }

    @Query("select r.baseCurrency as baseCurrency, r.quoteCurrency as quoteCurrency, min(r.date) as firstDate, "
            + "max(r.date) as lastDate, count(r) as count from FxRate r group by r.baseCurrency, r.quoteCurrency "
            + "order by r.baseCurrency, r.quoteCurrency")
    List<PairStats> findPairStats();

    /** The date of the earliest rate stored for a pair; null if there is none. */
    @Query("select min(r.date) from FxRate r where r.baseCurrency = :base and r.quoteCurrency = :quote")
    LocalDate findEarliestDate(@Param("base") String base, @Param("quote") String quote);

    /** The rates of a pair dated from..to inclusive. */
    List<FxRate> findByBaseCurrencyAndQuoteCurrencyAndDateBetween(String baseCurrency, String quoteCurrency,
                                                                  LocalDate from, LocalDate to);
}
