package org.example.portfoliotracker.securities;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A place daily closing prices can be fetched from (Yahoo Finance, FT.com, ...). */
public interface PriceSource {

    /**
     * One trading day's closing price, in the units the source quotes (e.g. pence for London). {@code asOf} is the
     * time the price is as of, when the source says (a price while the market is open, or delayed); otherwise null.
     */
    record DailyClose(LocalDate date, BigDecimal close, java.time.Instant asOf) {
        public DailyClose(LocalDate date, BigDecimal close) {
            this(date, close, null);
        }
    }

    /** Closing prices for a symbol; currency is as the source reports it (e.g. "GBp"), null if there was no data. */
    record ClosingPrices(String currency, List<DailyClose> closes) {
    }

    /**
     * Daily closing prices for the dates from..to inclusive, oldest first. Only days with a price are returned.
     * The symbol is in the source's own format. Throws RestClientException if the source cannot be reached; an
     * unknown symbol gives no closes.
     */
    ClosingPrices closingPrices(String symbol, LocalDate from, LocalDate to);
}
