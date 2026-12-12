package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.securities.IdentifierType;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * One holding period of a security in one portfolio ({@code portfolioId} and {@code portfolioName}: the listing of a
 * portfolio includes the holdings of all its sub-portfolios). When the list was requested as of a date, {@code price} is the latest
 * closing price on or before that date, {@code priceDate} the date it is for, and {@code marketValue} the
 * quantity times that price in the security's currency, and {@code priceSource} where the price came from (YAHOO or
 * FT) and {@code priceAsOf} the time it is as of (null if the source gave none: a whole day's close). All are null if no date was asked for or the
 * security has no price on or before it.
 * <p>{@code bookValue} is the cost of the quantity still held by the average cost method: the trades up to that date
 * are replayed, a buy adding quantity x price and a sale removing the units sold at the average cost per unit at the
 * time. {@code averagePrice} is bookValue / quantity. Both are null if there are no such trades or no date was
 * asked for.
 * <p>{@code previousPrice} is the price before {@code price} (the latest one dated before {@code priceDate}), and
 * {@code dayGain} the change in the holding's value since then: quantity x (price - previousPrice). Both are null if
 * there is no such earlier price. It assumes the quantity held did not change in between. {@code previousPriceDate}
 * is the date of {@code previousPrice}.
 * <p>When the list was requested to be compared with an earlier date, {@code previousPrice} is instead the latest
 * price on or before that date, and {@code dayGain} the change in the holding's value since then.
 */
public record HoldingDto(Long id, Long portfolioId, String portfolioName, Long securityId, String securityName, String symbol, String currency,
                         LocalDate fromDate, LocalDate toDate, BigDecimal quantity,
                         BigDecimal price, LocalDate priceDate, String priceSource, java.time.Instant priceAsOf, BigDecimal marketValue,
                         BigDecimal bookValue, BigDecimal averagePrice,
                         BigDecimal previousPrice, LocalDate previousPriceDate, BigDecimal dayGain) {

    /**
     * @param price         the price to value the holding at, or null
     * @param previous      the price before {@code price}, or null
     * @param cost          the cost of the quantity held (average cost method, unrounded), or null
     * @param valueDecimals decimal places for the values (the currency's minor units), or null for 4
     */
    static HoldingDto from(HoldingRepository.HoldingRow h, Security s, Price price, Price previous, BigDecimal cost, Integer valueDecimals) {
        int decimals = valueDecimals == null ? 4 : valueDecimals;
        BigDecimal marketValue = price == null ? null
                : h.getQuantity().multiply(price.getPrice())
                        .setScale(decimals, RoundingMode.HALF_UP);
        BigDecimal bookValue = cost == null ? null : cost.setScale(decimals, RoundingMode.HALF_UP);
        BigDecimal averagePrice = cost == null || h.getQuantity().signum() == 0 ? null
                : cost.divide(h.getQuantity(), 6, RoundingMode.HALF_UP);
        BigDecimal dayGain = price == null || previous == null ? null
                : h.getQuantity().multiply(price.getPrice().subtract(previous.getPrice()))
                        .setScale(decimals, RoundingMode.HALF_UP);
        return new HoldingDto(h.getId(), h.getPortfolioId(), h.getPortfolioName(), s.getId(), s.getName(), s.identifier(IdentifierType.TICKER), s.getCurrency(),
                h.getFromDate(), h.getToDate(), h.getQuantity(),
                price == null ? null : price.getPrice(), price == null ? null : price.getDate(), price == null ? null : price.getSource(), price == null ? null : price.getAsOf(), marketValue,
                bookValue, averagePrice, previous == null ? null : previous.getPrice(), previous == null ? null : previous.getDate(), dayGain);
    }
}
