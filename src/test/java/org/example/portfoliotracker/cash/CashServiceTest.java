package org.example.portfoliotracker.cash;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CashServiceTest extends DatabaseTestSupport {

    @Autowired CashService cash;

    String owner = "cash-owner";
    long pf;

    @BeforeEach
    void setUp() {
        AppUser user = newUser(owner);
        pf = newPortfolio(user);
    }

    CashDto move(String date, String amount, String currency) {
        return cash.create(owner, new CashRequest(pf, LocalDate.parse(date), d(amount), currency, null, null, null));
    }

    Runnable moving(String date, String amount, String currency) {
        return () -> move(date, amount, currency);
    }

    @Test
    void storesTheSettlementDateAndReference() {
        cash.create(owner, new CashRequest(pf, LocalDate.parse("2026-02-01"), d("10"), "GBP", null,
                LocalDate.parse("2026-02-03"), "  REF-9 "));

        Map<String, Object> row = transactions(pf).get(0);
        assertThat(row.get("settlement_date").toString()).isEqualTo("2026-02-03");
        assertThat(row.get("reference")).isEqualTo("REF-9");
    }

    @Test
    void interestIsRecordedLikeADepositButWithItsOwnType() {
        CashDto dto = cash.create(owner, new CashRequest(pf, LocalDate.parse("2026-02-01"), d("12.50"), "GBP", null,
                null, null, "INTEREST"));

        assertThat(dto.type()).isEqualTo("INTEREST");
        assertAmount(dto.cashBalance(), "12.50");
        assertThat(transactions(pf).get(0).get("type")).isEqualTo("INTEREST");
        assertThat(cash.summary(owner, pf).transactions()).hasSize(1);
        assertRejected(() -> cash.create(owner, new CashRequest(pf, LocalDate.parse("2026-02-02"), d("-1"), "GBP",
                null, null, null, "INTEREST")), 400, "Interest must be a positive amount");
    }

    @Test
    void rejectsASettlementDateBeforeTheDate() {
        assertRejected(() -> cash.create(owner, new CashRequest(pf, LocalDate.parse("2026-02-05"), d("10"), "GBP",
                null, LocalDate.parse("2026-02-01"), null)), 400, "settlement date");
        assertThat(transactions(pf)).isEmpty();
    }

    @Test
    void depositRecordsATransactionAndABalance() {
        CashDto result = cash.create(owner,
                new CashRequest(pf, LocalDate.parse("2026-02-01"), d("250.50"), "usd", "  Salary  ", null, null));

        assertThat(result.type()).isEqualTo("DEPOSIT");
        assertThat(result.currency()).isEqualTo("USD");
        assertThat(result.description()).isEqualTo("Salary");
        assertAmount(result.cashBalance(), "250.50");

        Map<String, Object> tx = transactions(pf).get(0);
        assertThat(tx.get("type")).isEqualTo("DEPOSIT");
        assertAmount(tx.get("cash_amount"), "250.50");
        assertThat(tx.get("currency")).isEqualTo("USD");
        assertAmount(tx.get("running_balance"), "250.50");
        assertThat(tx.get("description")).isEqualTo("Salary");
        assertThat(tx.get("security_id")).isNull();
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=250.5]");
    }

    @Test
    void withdrawalReducesTheBalance() {
        move("2026-02-01", "500", "USD");
        CashDto result = move("2026-02-02", "-120.25", "USD");

        assertThat(result.type()).isEqualTo("WITHDRAWAL");
        assertAmount(result.cashBalance(), "379.75");
        Map<String, Object> tx = transactions(pf).get(1);
        assertThat(tx.get("type")).isEqualTo("WITHDRAWAL");
        assertAmount(tx.get("cash_amount"), "-120.25");
        assertAmount(tx.get("running_balance"), "379.75");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=500, 2026-02-02=379.75]");
    }

    @Test
    void movementsOnTheSameDayShareARowAndEachNewDayKeepsHistory() {
        move("2026-02-01", "100", "USD");
        move("2026-02-01", "50", "USD");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=150]");

        move("2026-02-03", "25", "USD");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=150, 2026-02-03=175]");
        assertThat(transactions(pf)).hasSize(3);
    }

    @Test
    void eachCurrencyHasItsOwnBalance() {
        move("2026-02-01", "100", "USD");
        move("2026-02-01", "40", "GBP");

        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=100]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-02-01=40]");
        // 50 is available in USD but not in GBP
        assertRejected(moving("2026-02-02", "-50", "GBP"), 400, "Insufficient GBP cash");
        move("2026-02-02", "-50", "USD");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=100, 2026-02-02=50]");
    }

    @Test
    void aWithdrawalThatOverdrawsIsRejectedAndWritesNothing() {
        move("2026-02-01", "100", "USD");

        assertRejected(moving("2026-02-02", "-100.01", "USD"), 400, "Insufficient USD cash");

        assertThat(transactions(pf)).hasSize(1);
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=100]");
        move("2026-02-02", "-100", "USD");   // the whole balance may be withdrawn
        assertThat(balances(pf, "USD")).isEqualTo("[2026-02-01=100, 2026-02-02=0]");
    }

    @Test
    void aBackdatedDepositShiftsLaterBalancesAndRunningBalances() {
        move("2026-01-05", "100", "USD");
        move("2026-01-10", "200", "USD");

        move("2026-01-07", "50", "USD");

        assertThat(balances(pf, "USD")).isEqualTo("[2026-01-05=100, 2026-01-07=150, 2026-01-10=350]");
        assertThat(runningBalances(pf)).isEqualTo("[100, 150, 350]");
    }

    @Test
    void aBackdatedWithdrawalIsRejectedIfALaterBalanceWouldGoNegative() {
        move("2026-01-05", "100", "USD");
        move("2026-01-10", "-80", "USD");   // balance 20 from the 10th

        // fine on the 6th (70 left) but 20 - 30 would be negative on the 10th
        assertRejected(moving("2026-01-06", "-30", "USD"), 400, "2026-01-10");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-01-05=100, 2026-01-10=20]");
        assertThat(runningBalances(pf)).isEqualTo("[100, 20]");

        // 20 is exactly what the later balance can absorb
        move("2026-01-06", "-20", "USD");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-01-05=100, 2026-01-06=80, 2026-01-10=0]");
        assertThat(runningBalances(pf)).isEqualTo("[100, 80, 0]");
    }

    @Test
    void aBackdatedWithdrawalIsRejectedIfItOverdrawsOnItsOwnDate() {
        move("2026-01-05", "100", "USD");
        move("2026-01-10", "100", "USD");

        assertRejected(moving("2026-01-06", "-150", "USD"), 400, "Insufficient USD cash");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-01-05=100, 2026-01-10=200]");
    }

    @Test
    void theAmountMustMatchTheCurrencysMinorUnits() {
        assertRejected(moving("2026-02-01", "10.555", "USD"), 400, "up to 2 decimal places");
        move("2026-02-01", "10.50", "USD");
        move("2026-02-01", "10.5000", "USD");   // trailing zeros do not count

        assertRejected(moving("2026-02-01", "100.5", "JPY"), 400, "whole numbers only");
        move("2026-02-01", "100", "JPY");

        assertRejected(moving("2026-02-01", "1.2345", "KWD"), 400, "up to 3 decimal places");
        move("2026-02-01", "1.234", "KWD");

        assertThat(transactions(pf)).hasSize(4);
    }

    @Test
    void unknownAndUnusableCurrenciesAreRejected() {
        assertRejected(moving("2026-02-01", "1", "ZZZ"), 400, "Unknown currency");
        assertRejected(moving("2026-02-01", "1", "XAU"), 400, "cannot be used for cash");   // no minor units
        assertRejected(moving("2026-02-01", "1", "CLF"), 400, "cannot be used for cash");   // fund code
        assertThat(transactions(pf)).isEmpty();
    }

    @Test
    void aZeroAmountIsRejected() {
        assertRejected(moving("2026-02-01", "0", "USD"), 400, "zero");
        assertThat(transactions(pf)).isEmpty();
    }

    @Test
    void anotherUsersPortfolioIsNotFound() {
        newUser("someone-else");
        assertRejected(() -> cash.create("someone-else",
                new CashRequest(pf, LocalDate.parse("2026-02-01"), d("10"), "USD", null, null, null)), 404, "not found");
        assertRejected(() -> cash.summary("someone-else", pf), 404, "not found");
        assertThat(transactions(pf)).isEmpty();
    }

    @Test
    void theSummaryShowsTheLatestBalancePerCurrencyAndTheNewestTransactionsFirst() {
        move("2026-02-01", "100", "USD");
        move("2026-02-02", "40", "GBP");
        move("2026-02-03", "-30", "USD");

        CashSummaryDto summary = cash.summary(owner, pf);

        assertThat(summary.balances()).extracting(CashSummaryDto.Balance::currency).containsExactly("GBP", "USD");
        assertThat(summary.balances().get(0).asOfDate()).isEqualTo(LocalDate.parse("2026-02-02"));
        assertThat(summary.balances().get(0).amount()).isEqualByComparingTo("40");
        assertThat(summary.balances().get(1).asOfDate()).isEqualTo(LocalDate.parse("2026-02-03"));
        assertThat(summary.balances().get(1).amount()).isEqualByComparingTo("70");
        assertThat(summary.transactions()).extracting(CashDto::date).containsExactly(
                LocalDate.parse("2026-02-03"), LocalDate.parse("2026-02-02"), LocalDate.parse("2026-02-01"));
    }

    long subPortfolio(long parent, String name) {
        return portfolios.save(new org.example.portfoliotracker.portfolios.Portfolio(
                users.findByUsername(owner).orElseThrow().getId(), parent, name, null, true)).getId();
    }

    void depositIn(long portfolio, String date, String amount, String currency) {
        cash.create(owner, new CashRequest(portfolio, LocalDate.parse(date), d(amount), currency, null, null, null));
    }

    @Test
    void theSummaryOfAPortfolioIncludesAllItsSubPortfoliosAtAnyDepth() {
        long child = subPortfolio(pf, "Child");
        long grandchild = subPortfolio(child, "Grandchild");
        long sibling = subPortfolio(pf, "Sibling");
        long unrelated = newPortfolio(newUser("someone-else"));
        move("2026-02-01", "10", "GBP");
        depositIn(child, "2026-02-02", "20", "GBP");
        depositIn(grandchild, "2026-02-03", "30", "GBP");
        depositIn(grandchild, "2026-02-04", "40", "USD");
        depositIn(sibling, "2026-02-05", "50", "GBP");
        cash.create("someone-else", new CashRequest(unrelated, LocalDate.parse("2026-02-06"), d("99"), "GBP", null, null, null));

        CashSummaryDto all = cash.summary(owner, pf);

        assertThat(all.balances()).extracting(CashSummaryDto.Balance::portfolioName, CashSummaryDto.Balance::currency)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Child", "GBP"),
                        org.assertj.core.groups.Tuple.tuple("Grandchild", "GBP"),
                        org.assertj.core.groups.Tuple.tuple("Grandchild", "USD"),
                        org.assertj.core.groups.Tuple.tuple("Sibling", "GBP"),
                        org.assertj.core.groups.Tuple.tuple("Test portfolio", "GBP"));
        assertThat(all.balances()).filteredOn(b -> b.portfolioId() == grandchild && b.currency().equals("GBP"))
                .singleElement().satisfies(b -> assertThat(b.amount()).isEqualByComparingTo("30"));
        assertThat(all.transactions()).extracting(CashDto::portfolioName)
                .containsExactly("Sibling", "Grandchild", "Grandchild", "Child", "Test portfolio");

        // as of a date, and for a sub-portfolio only its own subtree
        assertThat(cash.summary(owner, pf, LocalDate.parse("2026-02-02")).balances())
                .extracting(CashSummaryDto.Balance::portfolioName).containsExactly("Child", "Test portfolio");
        assertThat(cash.summary(owner, child).balances()).extracting(CashSummaryDto.Balance::portfolioName)
                .containsExactly("Child", "Grandchild", "Grandchild");
    }
}
