package org.example.portfoliotracker.trades;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A trade: positive quantity buys, negative quantity sells. With a type of TRANSFER_IN (positive quantity) or
 * TRANSFER_OUT (negative quantity) the holding is brought in from, or sent out to, outside the portfolios instead:
 * the quantity and the price (the cost per unit) are recorded as for a buy or sell, but no cash moves.
 */
public record TradeRequest(
        @NotNull Long portfolioId,
        @NotNull Long securityId,
        @NotNull LocalDate date,
        LocalDate settlementDate,
        @NotNull @Digits(integer = 14, fraction = 6) BigDecimal quantity,
        @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 6) BigDecimal price,
        @Size(max = 500) String description,
        @Size(max = 100) String reference,
        @Pattern(regexp = "TRANSFER_IN|TRANSFER_OUT", message = "must be TRANSFER_IN or TRANSFER_OUT") String type) {

    /** A BUY or SELL, by the sign of the quantity. */
    public TradeRequest(Long portfolioId, Long securityId, LocalDate date, LocalDate settlementDate,
                        BigDecimal quantity, BigDecimal price, String description, String reference) {
        this(portfolioId, securityId, date, settlementDate, quantity, price, description, reference, null);
    }
}
