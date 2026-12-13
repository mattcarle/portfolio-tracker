package org.example.portfoliotracker.holdings;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The value of a portfolio's holdings (and optionally its cash), including its sub-portfolios, added up across currencies
 * in one reference currency.
 *
 * @param referenceCurrency the currency of {@code total}
 * @param asOfDate          the date the holdings are valued at, and the date of the exchange rates used
 * @param versusDate        the earlier date the day gain compares with
 * @param total             the currencies' amounts in the reference currency, added up (those with no exchange rate are left out)
 * @param currencies        one entry for each currency, by currency code
 * @param missingRates      the currencies with no exchange rate to the reference currency, so left out of {@code total}
 * @param complete          false if anything is left out of the totals: a holding with no price, no trades or no earlier price, or a
 *                          currency with no exchange rate
 */
public record HoldingTotalsDto(String referenceCurrency, LocalDate asOfDate, LocalDate versusDate, Amounts total,
                               List<CurrencyTotal> currencies, List<String> missingRates, boolean complete) {

    /**
     * Amounts in one currency. {@code marketValue} and {@code bookValue} include the cash if it was asked for. {@code gain}
     * (market value less book value) and {@code dayGain} (the change since the versus date) are of the holdings that
     * have what they need, and {@code gainBase} and {@code dayBase} are what each is a gain on (the book value of those holdings plus
     * the cash, and their value at the versus date), so that a gain divided by its base is a percentage.
     */
    public record Amounts(BigDecimal marketValue, BigDecimal bookValue, BigDecimal cash, BigDecimal gain,
                          BigDecimal gainBase, BigDecimal dayGain, BigDecimal dayBase) {
    }

    /**
     * One currency's holdings. {@code fxRate} is the number of units of the reference currency one unit of this
     * currency buys on {@code fxRateDate} (the latest day on or before the as-of date that has a rate); {@code reference} is
     * {@code local} converted at that rate. Both are null if there is no rate.
     */
    public record CurrencyTotal(String currency, Amounts local, BigDecimal fxRate, LocalDate fxRateDate,
                                Amounts reference, boolean complete) {
    }
}
