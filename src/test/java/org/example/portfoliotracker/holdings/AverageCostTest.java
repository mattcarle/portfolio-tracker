package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.trades.TransactionRepository.TradeLine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The average cost replay on its own (no database). */
class AverageCostTest {

    static TradeLine trade(long securityId, String quantity, String price) {
        return new TradeLine(securityId, new BigDecimal(quantity), new BigDecimal(price));
    }

    static BigDecimal bookValue(Map<Long, BigDecimal> values, long securityId) {
        return values.get(securityId);
    }

    @Test
    void buysAddTheirFullCost() {
        var values = AverageCost.bookValues(List.of(trade(1, "10", "10.00"), trade(1, "5", "12.00")));

        assertThat(bookValue(values, 1)).isEqualByComparingTo("160");
    }

    @Test
    void aSaleRemovesTheAverageCostOfTheUnitsSoldWhateverThePrice() {
        // 10 @ 10 then 10 @ 20: average 15; selling 5 at 99 removes 75, leaving 225 for 15 units
        var values = AverageCost.bookValues(List.of(
                trade(1, "10", "10"), trade(1, "10", "20"), trade(1, "-5", "99")));

        assertThat(bookValue(values, 1)).isEqualByComparingTo("225");
    }

    @Test
    void sellingEverythingLeavesNoCostAndTheNextBuyStartsFresh() {
        var values = AverageCost.bookValues(List.of(
                trade(1, "3", "10"), trade(1, "4", "11"), trade(1, "2", "5"), trade(1, "-9", "50")));
        assertThat(bookValue(values, 1)).isEqualByComparingTo("0");

        var again = AverageCost.bookValues(List.of(
                trade(1, "3", "10"), trade(1, "-3", "12"), trade(1, "2", "7")));
        assertThat(bookValue(again, 1)).isEqualByComparingTo("14");   // only the last buy remains
    }

    @Test
    void divisionsThatDoNotTerminateStayAccurate() {
        // 3 @ 10 + 4 @ 11 = 74 for 7 units; selling 2 removes 74 x 2 / 7 = 21.1428571429
        var values = AverageCost.bookValues(List.of(
                trade(1, "3", "10"), trade(1, "4", "11"), trade(1, "-2", "20")));
        assertThat(bookValue(values, 1)).isEqualByComparingTo("52.8571428571");

        // selling the remaining 5 removes it all, with no rounding crumbs left behind
        var sold = AverageCost.bookValues(List.of(
                trade(1, "3", "10"), trade(1, "4", "11"), trade(1, "-2", "20"), trade(1, "-5", "20")));
        assertThat(bookValue(sold, 1)).isEqualByComparingTo("0");
    }

    @Test
    void securitiesAreKeptApart() {
        var values = AverageCost.bookValues(List.of(
                trade(1, "10", "10"), trade(1, "-5", "10"), trade(2, "4", "25")));

        assertThat(bookValue(values, 1)).isEqualByComparingTo("50");
        assertThat(bookValue(values, 2)).isEqualByComparingTo("100");
        assertThat(values).doesNotContainKey(3L);
    }

    @Test
    void fractionalQuantitiesWork() {
        var values = AverageCost.bookValues(List.of(trade(1, "1.5", "1.005"), trade(1, "-0.5", "9")));

        assertThat(bookValue(values, 1)).isEqualByComparingTo("1.005");   // 1.5075 less a third of it
    }

    @Test
    void aSaleOfMoreThanIsHeldIsTreatedAsSellingEverything() {
        // cannot happen with a valid history; the replay clamps instead of going negative
        var values = AverageCost.bookValues(List.of(trade(1, "2", "10"), trade(1, "-5", "10")));

        assertThat(bookValue(values, 1)).isEqualByComparingTo("0");
    }
}
