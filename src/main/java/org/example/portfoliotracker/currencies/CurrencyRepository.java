package org.example.portfoliotracker.currencies;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CurrencyRepository extends JpaRepository<Currency, String> {

    /** Ordinary currencies: not an ISO fund code and with a defined number of minor units. */
    List<Currency> findByFundFalseAndMinorUnitsNotNullOrderByCode();
}
