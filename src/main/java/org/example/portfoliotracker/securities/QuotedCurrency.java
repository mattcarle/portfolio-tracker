package org.example.portfoliotracker.securities;

import java.util.Map;

/**
 * Some markets quote prices in a minor unit of their currency, e.g. London in pence ("GBp"). The application
 * keeps such securities in the major currency (cash and trades settle in GBP) and records the scale in
 * {@code priceDivisor}: a Yahoo price divided by it is in the major currency.
 */
record QuotedCurrency(String currency, int priceDivisor) {

    /** Yahoo's codes are case sensitive: "GBp" is pence but "GBP" is pounds. */
    private static final Map<String, QuotedCurrency> MINOR_UNITS = Map.of(
            "GBp", new QuotedCurrency("GBP", 100),
            "GBX", new QuotedCurrency("GBP", 100),
            "ZAc", new QuotedCurrency("ZAR", 100),
            "ZAC", new QuotedCurrency("ZAR", 100),
            "ILA", new QuotedCurrency("ILS", 100));

    /** The major currency and divisor for a currency as Yahoo reports it; null stays null with divisor 1. */
    static QuotedCurrency of(String yahooCurrency) {
        if (yahooCurrency == null) return new QuotedCurrency(null, 1);
        QuotedCurrency minor = MINOR_UNITS.get(yahooCurrency.trim());
        return minor != null ? minor : new QuotedCurrency(yahooCurrency.trim(), 1);
    }
}
