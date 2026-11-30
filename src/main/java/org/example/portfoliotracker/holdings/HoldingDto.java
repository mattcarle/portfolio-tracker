package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.securities.IdentifierType;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.Security;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * One holding period of a security. When the list was requested as of a date, {@code price} is the latest
 * closing price on or before that date, {@code priceDate} the date it is for, and {@code marketValue} the
 * quantity times that price in the security's currency. All three are null if no date was asked for or the
 * security has no price on or before it.
 */
public record HoldingDto(Long id, Long securityId, String securityName, String symbol, String currency,
                         LocalDate fromDate, LocalDate toDate, BigDecimal quantity,
                         BigDecimal price, LocalDate priceDate, BigDecimal marketValue) {

    /**
     * @param price         the price to value the holding at, or null
     * @param valueDecimals decimal places for the market value (the currency's minor units), or null for 4
     */
    static HoldingDto from(Holding h, Price price, Integer valueDecimals) {
        Security s = h.getSecurity();
        BigDecimal marketValue = price == null ? null
                : h.getQuantity().multiply(price.getPrice())
                        .setScale(valueDecimals == null ? 4 : valueDecimals, RoundingMode.HALF_UP);
        return new HoldingDto(h.getId(), s.getId(), s.getName(), s.identifier(IdentifierType.TICKER), s.getCurrency(),
                h.getFromDate(), h.getToDate(), h.getQuantity(),
                price == null ? null : price.getPrice(), price == null ? null : price.getDate(), marketValue);
    }
}
