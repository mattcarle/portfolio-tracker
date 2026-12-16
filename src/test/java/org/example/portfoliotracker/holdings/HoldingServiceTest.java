package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.PriceRepository;
import org.example.portfoliotracker.securities.Security;
import org.example.portfoliotracker.trades.PortfolioTransaction;
import org.example.portfoliotracker.trades.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HoldingServiceTest extends DatabaseTestSupport {

    @Autowired HoldingService holdingService;
    @Autowired HoldingRepository holdingRepository;
    @Autowired PriceRepository priceRepository;
    @Autowired TransactionRepository transactionRepository;

    String owner = "holdings-owner";
    long pf;
    Security alpha;   // GBP, held 10 from 3 Mar and 15 from 8 Mar

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
        alpha = newSecurity("Alpha", "GBP");
        holding(alpha, "2026-03-03", "2026-03-08", "10");
        holding(alpha, "2026-03-08", null, "15");
        price(alpha, "2026-03-03", "10.00");
        price(alpha, "2026-03-05", "11.00");
        price(alpha, "2026-03-10", "12.50");
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    void holding(Security security, String from, String to, String quantity) {
        holdingRepository.save(new Holding(pf, security, day(from), to == null ? null : day(to), d(quantity)));
    }

    void price(Security security, String date, String price) {
        priceRepository.save(new Price(security.getId(), day(date), d(price)));
    }

    /** A recorded trade; a negative quantity is a sale. Only quantity, price and date matter to book value. */
    void trade(long portfolio, Security security, String date, String quantity, String price) {
        transactionRepository.save(new PortfolioTransaction(portfolio, day(date), security.getId(), null,
                d(quantity).signum() > 0 ? "BUY" : "SELL", null, d(quantity), d(price), null,
                d(quantity).multiply(d(price)).negate(), security.getCurrency(), d("0")));
    }

    List<HoldingDto> asOf(String date) {
        return holdingService.list(owner, pf, day(date));
    }

    @Test
    void valuesTheHoldingAtThePriceOnTheDate() {
        List<HoldingDto> result = asOf("2026-03-05");

        assertThat(result).hasSize(1);
        HoldingDto h = result.get(0);
        assertThat(h.securityName()).isEqualTo("Alpha");
        assertThat(h.quantity()).isEqualByComparingTo("10");
        assertThat(h.price()).isEqualByComparingTo("11.00");
        assertThat(h.priceDate()).isEqualTo(day("2026-03-05"));
        assertThat(h.marketValue()).isEqualByComparingTo("110.00");   // 10 x 11
    }

    @Test
    void dayGainIsTheChangeSinceTheEarlierPrice() {
        // on the 7th the latest price is the 5th (11.00) and the one before it the 3rd (10.00): 10 x (11 - 10)
        HoldingDto h = asOf("2026-03-07").get(0);
        assertThat(h.previousPrice()).isEqualByComparingTo("10.00");
        assertThat(h.dayGain()).isEqualByComparingTo("10.00");

        // on the 10th: 15 held, price 12.50 against 11.00 on the 5th
        HoldingDto later = asOf("2026-03-10").get(0);
        assertThat(later.previousPrice()).isEqualByComparingTo("11.00");
        assertThat(later.dayGain()).isEqualByComparingTo("22.50");
    }

    @Test
    void comparesWithTheLatestPriceOnOrBeforeTheVersusDate() {
        // 10 held on 5 Mar at 11.00; on 3 Mar the price was 10.00 (a day with no price falls back to the one before)
        HoldingDto h = holdingService.list(owner, pf, day("2026-03-05"), day("2026-03-04")).get(0);

        assertThat(h.previousPrice()).isEqualByComparingTo("10.00");
        assertThat(h.previousPriceDate()).isEqualTo(day("2026-03-03"));
        assertThat(h.dayGain()).isEqualByComparingTo("10.00");   // 10 x (11 - 10)
    }

    @Test
    void comparesTheLatestPriceWithTheOneBeforeWhenItIsNotNewerThanTheVersusDate() {
        // on the 11th the latest price is the 10th (12.50); comparing with the 10th would show no change, so the
        // comparison is with the 5th (11.00) instead
        HoldingDto h = holdingService.list(owner, pf, day("2026-03-11"), day("2026-03-10")).get(0);

        assertThat(h.price()).isEqualByComparingTo("12.50");
        assertThat(h.previousPrice()).isEqualByComparingTo("11.00");
        assertThat(h.previousPriceDate()).isEqualTo(day("2026-03-05"));
        assertThat(h.dayGain()).isEqualByComparingTo("22.50");   // 15 x (12.50 - 11.00)
    }

    @Test
    void comparesAnyTwoDates() {
        HoldingDto h = holdingService.list(owner, pf, day("2026-03-10"), day("2026-03-03")).get(0);

        assertThat(h.price()).isEqualByComparingTo("12.50");
        assertThat(h.previousPrice()).isEqualByComparingTo("10.00");
        assertThat(h.dayGain()).isEqualByComparingTo("37.50");   // 15 x (12.50 - 10.00)
    }

    @Test
    void hasNoGainWhenThereIsNoPriceOnOrBeforeTheVersusDate() {
        HoldingDto h = holdingService.list(owner, pf, day("2026-03-05"), day("2026-03-01")).get(0);

        assertThat(h.previousPrice()).isNull();
        assertThat(h.dayGain()).isNull();
    }

    @Test
    void rejectsAVersusDateThatIsNotEarlierThanTheAsOfDate() {
        assertRejected(() -> holdingService.list(owner, pf, day("2026-03-05"), day("2026-03-05")), 400, "earlier");
        assertRejected(() -> holdingService.list(owner, pf, day("2026-03-05"), day("2026-03-06")), 400, "earlier");
    }

    @Test
    void rejectsAVersusDateWithoutAnAsOfDate() {
        assertRejected(() -> holdingService.list(owner, pf, null, day("2026-03-05")), 400, "asOfDate");
    }

    @Test
    void dayGainIsEmptyWithOnlyOnePrice() {
        HoldingDto h = asOf("2026-03-03").get(0);   // the 3rd is the first price
        assertThat(h.price()).isEqualByComparingTo("10.00");
        assertThat(h.previousPrice()).isNull();
        assertThat(h.dayGain()).isNull();
    }

    @Test
    void usesTheMostRecentPriceBeforeTheDateWhenThereIsNoneOnIt() {
        HoldingDto h = asOf("2026-03-07").get(0);   // no price on the 7th: the 5th is the latest before it

        assertThat(h.priceDate()).isEqualTo(day("2026-03-05"));
        assertThat(h.marketValue()).isEqualByComparingTo("110.00");
    }

    @Test
    void usesTheQuantityHeldOnTheDateNotTheCurrentQuantity() {
        // 15 held from the 8th; the latest price on or before it is still the 5th (11.00)
        HoldingDto onTheEighth = asOf("2026-03-08").get(0);
        assertThat(onTheEighth.quantity()).isEqualByComparingTo("15");
        assertThat(onTheEighth.marketValue()).isEqualByComparingTo("165.00");

        HoldingDto later = asOf("2026-03-12").get(0);
        assertThat(later.quantity()).isEqualByComparingTo("15");
        assertThat(later.priceDate()).isEqualTo(day("2026-03-10"));
        assertThat(later.marketValue()).isEqualByComparingTo("187.50");   // 15 x 12.50

        assertThat(asOf("2026-03-07").get(0).quantity()).isEqualByComparingTo("10");   // before the increase
    }

    @Test
    void aHoldingIsInForceFromItsStartDateUpToButNotIncludingItsEndDate() {
        assertThat(asOf("2026-03-02")).isEmpty();                          // before it was bought
        assertThat(asOf("2026-03-03")).hasSize(1);                         // the day it starts
        assertThat(asOf("2026-03-08")).extracting(HoldingDto::quantity)    // the old period ends on the 8th
                .singleElement().satisfies(q -> assertThat(q).isEqualByComparingTo("15"));
    }

    @Test
    void aSoldHoldingIsNotListedAfterItEnds() {
        Security beta = newSecurity("Beta", "GBP");
        holding(beta, "2026-02-01", "2026-03-04", "5");
        price(beta, "2026-02-01", "3.00");

        assertThat(asOf("2026-03-03")).extracting(HoldingDto::securityName).containsExactly("Alpha", "Beta");
        assertThat(asOf("2026-03-04")).extracting(HoldingDto::securityName).containsExactly("Alpha");
    }

    @Test
    void withNoPriceOnOrBeforeTheDateTheValueIsLeftEmpty() {
        Security gamma = newSecurity("Gamma", "GBP");
        holding(gamma, "2026-02-01", null, "4");
        price(gamma, "2026-03-03", "7.00");           // first price is after 15 Feb
        Security delta = newSecurity("Delta", "GBP");  // no prices at all
        holding(delta, "2026-02-01", null, "6");

        List<HoldingDto> result = asOf("2026-02-15");

        assertThat(result).extracting(HoldingDto::securityName).containsExactly("Delta", "Gamma");
        assertThat(result).allSatisfy(h -> {
            assertThat(h.price()).isNull();
            assertThat(h.priceDate()).isNull();
            assertThat(h.marketValue()).isNull();
        });
    }

    @Test
    void eachSecurityIsValuedAtItsOwnPrice() {
        Security beta = newSecurity("Beta", "GBP");
        holding(beta, "2026-03-01", null, "2");
        price(beta, "2026-03-01", "100.00");
        price(beta, "2026-03-06", "101.50");

        List<HoldingDto> result = asOf("2026-03-09");

        assertThat(result).extracting(HoldingDto::securityName).containsExactly("Alpha", "Beta");
        assertThat(result.get(0).marketValue()).isEqualByComparingTo("165.00");   // 15 x 11.00 (the 5th)
        assertThat(result.get(1).marketValue()).isEqualByComparingTo("203.00");   // 2 x 101.50 (the 6th)
    }

    @Test
    void marketValueIsRoundedToTheCurrencysMinorUnits() {
        Security gbp = newSecurity("Pounds", "GBP");
        holding(gbp, "2026-03-01", null, "1.5");
        price(gbp, "2026-03-01", "1.005");   // 1.5075 -> 1.51
        Security yen = newSecurity("Yen Corp", "JPY");
        holding(yen, "2026-03-01", null, "3");
        price(yen, "2026-03-01", "33.5");    // 100.5 -> 101
        Security dinar = newSecurity("Dinar Corp", "KWD");
        holding(dinar, "2026-03-01", null, "1");
        price(dinar, "2026-03-01", "0.12349");   // -> 0.123

        List<HoldingDto> result = asOf("2026-03-02");

        assertThat(valueOf(result, "Pounds")).isEqualTo("1.51");
        assertThat(valueOf(result, "Yen Corp")).isEqualTo("101");
        assertThat(valueOf(result, "Dinar Corp")).isEqualTo("0.123");
    }

    private static String valueOf(List<HoldingDto> holdings, String name) {
        return holdings.stream().filter(h -> h.securityName().equals(name)).findFirst().orElseThrow()
                .marketValue().toPlainString();
    }

    @Test
    void withoutADateEveryPeriodIsListedUnvalued() {
        List<HoldingDto> result = holdingService.list(owner, pf, null);

        assertThat(result).hasSize(2);   // both periods, past and current
        assertThat(result.get(0).toDate()).isEqualTo(day("2026-03-08"));
        assertThat(result.get(1).toDate()).isNull();
        assertThat(result).allSatisfy(h -> {
            assertThat(h.price()).isNull();
            assertThat(h.marketValue()).isNull();
        });
    }

    @Test
    void anotherUsersPortfolioIsNotFound() {
        newUser("someone-else");

        assertRejected(() -> holdingService.list("someone-else", pf, day("2026-03-05")), 404, "not found");
    }

    @Test
    void bookValueAndAveragePriceComeFromTheTradesUpToTheDate() {
        trade(pf, alpha, "2026-03-03", "10", "10.00");   // 100
        trade(pf, alpha, "2026-03-08", "5", "12.00");    // 60

        HoldingDto before = asOf("2026-03-05").get(0);
        assertThat(before.quantity()).isEqualByComparingTo("10");
        assertThat(before.bookValue()).isEqualByComparingTo("100.00");
        assertThat(before.averagePrice()).isEqualByComparingTo("10");

        HoldingDto after = asOf("2026-03-08").get(0);     // the second trade is dated that day, so it counts
        assertThat(after.quantity()).isEqualByComparingTo("15");
        assertThat(after.bookValue()).isEqualByComparingTo("160.00");
        assertThat(after.averagePrice()).isEqualByComparingTo("10.666667");   // 160 / 15
    }

    @Test
    void aSaleRemovesCostAtTheAverageCostNotAtTheSalePrice() {
        // the holdings are 10 until the 6th, then 6 (see below); setUp's periods are replaced
        holdingRepository.deleteAll();
        holding(alpha, "2026-03-03", "2026-03-06", "10");
        holding(alpha, "2026-03-06", null, "6");
        trade(pf, alpha, "2026-03-03", "10", "10.00");   // cost 100, average 10
        trade(pf, alpha, "2026-03-06", "-4", "15.00");   // sold at a profit: 4 x the average cost of 10 leaves

        HoldingDto h = asOf("2026-03-07").get(0);

        assertThat(h.quantity()).isEqualByComparingTo("6");
        assertThat(h.bookValue()).isEqualByComparingTo("60.00");        // not 100 - 4 x 15
        assertThat(h.averagePrice()).isEqualByComparingTo("10");
        assertThat(asOf("2026-03-05").get(0).bookValue()).isEqualByComparingTo("100.00");   // before the sale
    }

    @Test
    void theAverageCostCarriesThroughSeveralBuysAndSales() {
        holdingRepository.deleteAll();
        holding(alpha, "2026-03-03", "2026-03-04", "10");
        holding(alpha, "2026-03-04", "2026-03-05", "20");
        holding(alpha, "2026-03-05", "2026-03-06", "15");
        holding(alpha, "2026-03-06", null, "20");
        trade(pf, alpha, "2026-03-03", "10", "10.00");   // cost 100
        trade(pf, alpha, "2026-03-04", "10", "20.00");   // cost 300 for 20, average 15
        trade(pf, alpha, "2026-03-05", "-5", "30.00");   // 5 x 15 removed: cost 225 for 15
        trade(pf, alpha, "2026-03-06", "5", "25.00");    // cost 350 for 20, average 17.50

        assertThat(asOf("2026-03-04").get(0).bookValue()).isEqualByComparingTo("300.00");
        assertThat(asOf("2026-03-05").get(0).bookValue()).isEqualByComparingTo("225.00");
        HoldingDto last = asOf("2026-03-06").get(0);
        assertThat(last.bookValue()).isEqualByComparingTo("350.00");
        assertThat(last.averagePrice()).isEqualByComparingTo("17.5");
    }

    @Test
    void onlyThisPortfoliosTradesInThisSecurityCount() {
        Security beta = newSecurity("Beta", "GBP");
        holding(beta, "2026-03-01", null, "2");
        long otherPortfolio = newPortfolio(newUser("other-owner"));

        trade(pf, alpha, "2026-03-03", "10", "10.00");
        trade(pf, beta, "2026-03-01", "2", "50.00");
        trade(otherPortfolio, alpha, "2026-03-03", "99", "1.00");   // someone else's trade in the same security

        List<HoldingDto> result = asOf("2026-03-05");

        assertThat(result).extracting(HoldingDto::securityName).containsExactly("Alpha", "Beta");
        assertThat(result.get(0).bookValue()).isEqualByComparingTo("100.00");
        assertThat(result.get(1).bookValue()).isEqualByComparingTo("100.00");
        assertThat(result.get(1).averagePrice()).isEqualByComparingTo("50");
    }

    @Test
    void aHoldingWithNoTradesHasNoBookValue() {
        HoldingDto h = asOf("2026-03-05").get(0);   // setUp created the holding without any trade

        assertThat(h.marketValue()).isNotNull();
        assertThat(h.bookValue()).isNull();
        assertThat(h.averagePrice()).isNull();
    }

    @Test
    void tradesAfterTheDateAreIgnored() {
        trade(pf, alpha, "2026-03-03", "10", "10.00");
        trade(pf, alpha, "2026-03-09", "5", "20.00");

        assertThat(asOf("2026-03-05").get(0).bookValue()).isEqualByComparingTo("100.00");
    }

    @Test
    void bookValueIsRoundedToTheCurrencysMinorUnits() {
        Security yen = newSecurity("Yen Corp", "JPY");
        holding(yen, "2026-03-01", null, "3");
        trade(pf, yen, "2026-03-01", "3", "33.5");   // 100.5 -> 101; average 100.5 / 3 = 33.5
        Security pounds = newSecurity("Pounds", "GBP");
        holding(pounds, "2026-03-01", null, "1.5");
        trade(pf, pounds, "2026-03-01", "1.5", "1.005");   // 1.5075 -> 1.51

        List<HoldingDto> result = asOf("2026-03-02");

        HoldingDto jpy = result.stream().filter(h -> h.securityName().equals("Yen Corp")).findFirst().orElseThrow();
        assertThat(jpy.bookValue().toPlainString()).isEqualTo("101");
        assertThat(jpy.averagePrice()).isEqualByComparingTo("33.5");
        HoldingDto gbp = result.stream().filter(h -> h.securityName().equals("Pounds")).findFirst().orElseThrow();
        assertThat(gbp.bookValue().toPlainString()).isEqualTo("1.51");
        assertThat(gbp.averagePrice()).isEqualByComparingTo("1.005");
    }

    @Test
    void withoutADateThereIsNoBookValue() {
        trade(pf, alpha, "2026-03-03", "10", "10.00");

        assertThat(holdingService.list(owner, pf, null)).allSatisfy(h -> {
            assertThat(h.bookValue()).isNull();
            assertThat(h.averagePrice()).isNull();
        });
    }

    long subPortfolio(long parent, String name) {
        return portfolios.save(new org.example.portfoliotracker.portfolios.Portfolio(
                users.findByUsername(owner).orElseThrow().getId(), parent, name, null, true)).getId();
    }

    void holdingIn(long portfolio, Security security, String from, String quantity) {
        holdingRepository.save(new Holding(portfolio, security, day(from), null, d(quantity)));
    }

    @Test
    void aPortfolioListsTheHoldingsOfAllItsSubPortfoliosAtAnyDepth() {
        Security beta = newSecurity("Beta", "GBP");
        long child = subPortfolio(pf, "Child");
        long grandchild = subPortfolio(child, "Grandchild");
        long sibling = subPortfolio(pf, "Sibling");
        long unrelated = newPortfolio(newUser("someone-else"));
        holdingIn(child, beta, "2026-03-01", "4");
        holdingIn(grandchild, beta, "2026-03-01", "6");
        holdingIn(sibling, alpha, "2026-03-01", "1");
        holdingIn(unrelated, beta, "2026-03-01", "99");
        price(beta, "2026-03-01", "2.00");
        trade(grandchild, beta, "2026-03-01", "6", "1.50");

        List<HoldingDto> all = holdingService.list(owner, pf, day("2026-03-05"));

        assertThat(all).extracting(HoldingDto::portfolioName)
                .containsExactlyInAnyOrder("Test portfolio", "Sibling", "Child", "Grandchild");
        HoldingDto inGrandchild = all.stream().filter(h -> h.portfolioId() == grandchild).findFirst().orElseThrow();
        assertThat(inGrandchild.securityName()).isEqualTo("Beta");
        assertThat(inGrandchild.quantity()).isEqualByComparingTo("6");
        assertAmount(inGrandchild.marketValue(), "12.00");
        assertAmount(inGrandchild.bookValue(), "9.00");   // from the trades of that portfolio only
        assertThat(all.stream().filter(h -> h.portfolioId() == child).findFirst().orElseThrow().bookValue()).isNull();

        // listing a sub-portfolio gives only its own subtree
        assertThat(holdingService.list(owner, child, day("2026-03-05"))).extracting(HoldingDto::portfolioName)
                .containsExactlyInAnyOrder("Child", "Grandchild");
    }
}
