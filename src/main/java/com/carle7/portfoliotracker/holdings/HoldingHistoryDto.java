package com.carle7.portfoliotracker.holdings;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * How the value of a portfolio's holdings (including its sub-portfolios) changed over a period, in a reference currency:
 * one point for each date sampled, oldest first.
 *
 * @param referenceCurrency the currency of every amount
 * @param points            the dates sampled, with the amounts on each
 * @param missingRates      currencies with no exchange rate on some date, whose holdings are left out of those points
 */
public record HoldingHistoryDto(String referenceCurrency, List<Point> points, List<String> missingRates) {

    /**
     * @param marketValue the holdings' value (plus the cash if it was asked for)
     * @param bookValue   their cost (plus the cash)
     * @param gain        market value less book value, of the holdings that have both
     * @param items       the market value of each security (added up over the portfolios holding it), largest first, and
     *                    a "Cash" item (null securityId) if cash was asked for. An item's price is the security's
     *                    closing price in its own currency, not converted (null for cash)
     */
    public record Point(LocalDate date, BigDecimal marketValue, BigDecimal bookValue, BigDecimal gain, List<Item> items) {
    }

    public record Item(Long securityId, String name, BigDecimal marketValue, BigDecimal price) {
    }
}
