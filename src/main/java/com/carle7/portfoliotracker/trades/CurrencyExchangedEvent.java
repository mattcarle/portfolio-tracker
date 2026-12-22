package com.carle7.portfoliotracker.trades;

import java.time.LocalDate;

/** Published inside an FX trade's database transaction; handled once it has committed. */
public record CurrencyExchangedEvent(String fromCurrency, String toCurrency, LocalDate date) {
}
