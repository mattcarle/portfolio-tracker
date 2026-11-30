package org.example.portfoliotracker.holdings;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.securities.Price;
import org.example.portfoliotracker.securities.PriceRepository;
import org.example.portfoliotracker.securities.Security;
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
}
