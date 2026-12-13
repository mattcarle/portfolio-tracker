package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.trades.TransactionRepository.TradeLine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The average cost method for the book value of what is still held. Trades are replayed in order, tracking the
 * quantity held and its total cost: a buy adds quantity x price to the cost, and a sale removes the cost of the
 * units sold at the average cost per unit at that moment (cost / quantity held), whatever price they sold at.
 * What remains is the cost of the units still held. A holding transferred between portfolios is a sale in the
 * portfolio it leaves and a purchase, at the cost per unit it had there, in the portfolio it arrives in.
 */
public final class AverageCost {

    private AverageCost() {
    }

    /** Digits kept while replaying, so rounding errors from many sales stay far below any currency precision. */
    private static final int SCALE = 10;

    private static final class Position {
        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
    }

    /**
     * @param trades every trade of the securities, ordered by security and then in the order they happened
     * @return the cost of the units still held after those trades, for each security that has trades
     */
    public static Map<Long, BigDecimal> bookValues(List<TradeLine> trades) {
        Map<Long, Position> positions = new HashMap<>();
        for (TradeLine trade : trades) {
            Position p = positions.computeIfAbsent(trade.securityId(), id -> new Position());
            if (trade.quantity().signum() > 0) {
                if (trade.price() == null) continue;          // a holding transferred in with no known cost
                p.quantity = p.quantity.add(trade.quantity());
                p.cost = p.cost.add(trade.quantity().multiply(trade.price()));
            } else {
                BigDecimal sold = trade.quantity().negate();
                if (sold.compareTo(p.quantity) >= 0) {        // everything is sold (never more, in a valid history)
                    p.quantity = BigDecimal.ZERO;
                    p.cost = BigDecimal.ZERO;
                } else {                                      // remove the sold units' share of the cost
                    BigDecimal removed = p.cost.multiply(sold).divide(p.quantity, SCALE, RoundingMode.HALF_UP);
                    p.cost = p.cost.subtract(removed);
                    p.quantity = p.quantity.subtract(sold);
                }
            }
        }
        Map<Long, BigDecimal> bookValues = new HashMap<>();
        positions.forEach((securityId, p) -> bookValues.put(securityId, p.cost));
        return bookValues;
    }
}
