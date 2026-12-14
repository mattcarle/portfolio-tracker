package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.securities.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TradeServiceTest extends DatabaseTestSupport {

    @Autowired TradeService trades;
    @Autowired CashService cash;

    String owner = "trade-owner";
    long pf;
    Security alpha;   // priced in GBP

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
        alpha = newSecurity("Alpha", "GBP");
    }

    void moveCash(String date, String amount, String currency) {
        cash.create(owner, new CashRequest(pf, LocalDate.parse(date), d(amount), currency, null, null, null));
    }

    TradeDto trade(Security security, String date, String quantity, String price) {
        return trades.create(owner, new TradeRequest(pf, security.getId(), LocalDate.parse(date), null,
                d(quantity), d(price), null, null));
    }

    TradeDto trade(String date, String quantity, String price) {
        return trade(alpha, date, quantity, price);
    }

    Runnable trading(Security security, String date, String quantity, String price) {
        return () -> trade(security, date, quantity, price);
    }

    Runnable trading(String date, String quantity, String price) {
        return trading(alpha, date, quantity, price);
    }

    @Test
    void aBuyRecordsTheTransactionTheHoldingAndTheCash() {
        moveCash("2026-03-02", "1000", "GBP");

        TradeDto result = trades.create(owner, new TradeRequest(pf, alpha.getId(), LocalDate.parse("2026-03-03"),
                LocalDate.parse("2026-03-05"), d("10"), d("12.34"), "  First buy ", "REF-1"));

        assertThat(result.currency()).isEqualTo("GBP");
        assertAmount(result.cashAmount(), "-123.40");
        assertAmount(result.cashBalance(), "876.60");
        assertAmount(result.holdingQuantity(), "10");

        Map<String, Object> tx = transactions(pf).get(1);   // [0] is the deposit
        assertThat(tx.get("type")).isEqualTo("BUY");
        assertThat(tx.get("security_id")).isEqualTo(alpha.getId());
        assertAmount(tx.get("quantity"), "10");
        assertAmount(tx.get("price"), "12.34");
        assertAmount(tx.get("cash_amount"), "-123.40");
        assertThat(tx.get("currency")).isEqualTo("GBP");
        assertAmount(tx.get("running_balance"), "876.60");
        assertThat(tx.get("description")).isEqualTo("First buy");
        assertThat(tx.get("reference")).isEqualTo("REF-1");
        assertThat(String.valueOf(tx.get("settlement_date"))).isEqualTo("2026-03-05");

        assertThat(holdings(pf)).isEqualTo("[2026-03-03..null=10]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=1000, 2026-03-03=876.6]");
    }

    @Test
    void aSellRecordsTheTransactionAndReducesTheHoldingAndRaisesTheCash() {
        moveCash("2026-03-02", "1000", "GBP");
        trade("2026-03-03", "10", "12.34");

        TradeDto result = trade("2026-03-05", "-4", "15");

        assertAmount(result.cashAmount(), "60.00");
        assertAmount(result.cashBalance(), "936.60");
        assertAmount(result.holdingQuantity(), "6");
        Map<String, Object> tx = transactions(pf).get(2);
        assertThat(tx.get("type")).isEqualTo("SELL");
        assertAmount(tx.get("quantity"), "-4");
        assertAmount(tx.get("cash_amount"), "60.00");
        assertAmount(tx.get("running_balance"), "936.60");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-05=10, 2026-03-05..null=6]");
    }

    @Test
    void cashAmountsAreRoundedToTheCurrencysMinorUnits() {
        Security yen = newSecurity("Yen Corp", "JPY");
        Security dinar = newSecurity("Dinar Corp", "KWD");
        moveCash("2026-03-01", "1000", "GBP");
        moveCash("2026-03-01", "100000", "JPY");
        moveCash("2026-03-01", "1000", "KWD");

        // 3 x 1.2345 = 3.7035 -> 3.70 (2 decimals); the balance keeps 2 decimals too
        TradeDto gbp = trade(alpha, "2026-03-02", "3", "1.2345");
        assertAmount(gbp.cashAmount(), "-3.70");
        assertThat(gbp.cashAmount().scale()).isEqualTo(2);
        assertAmount(gbp.cashBalance(), "996.30");
        // 2 x 1.2349 = 2.4698 -> 2.47
        assertAmount(trade(alpha, "2026-03-02", "2", "1.2349").cashAmount(), "-2.47");
        // selling 1.5 x 1.005 = 1.5075 -> 1.51 (rounds half up)
        assertAmount(trade(alpha, "2026-03-03", "-1.5", "1.005").cashAmount(), "1.51");

        // yen has no minor units: 3 x 33.5 = 100.5 -> 101
        TradeDto jpy = trade(yen, "2026-03-02", "3", "33.5");
        assertAmount(jpy.cashAmount(), "-101");
        assertThat(jpy.cashAmount().scale()).isZero();
        assertAmount(jpy.cashBalance(), "99899");

        // dinars have 3: 0.12349 -> 0.123
        assertAmount(trade(dinar, "2026-03-02", "1", "0.12349").cashAmount(), "-0.123");
        assertThat(balances(pf, "KWD")).isEqualTo("[2026-03-01=1000, 2026-03-02=999.877]");
    }

    @Test
    void aBuyWithTooLittleCashIsRejectedAndWritesNothing() {
        moveCash("2026-03-02", "100", "GBP");

        assertRejected(trading("2026-03-03", "10", "20"), 400, "Insufficient GBP cash");

        assertThat(holdings(pf)).isEqualTo("[]");
        assertThat(transactions(pf)).hasSize(1);   // just the deposit
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=100]");
    }

    @Test
    void aBuyUsesOnlyTheCashInTheSecuritysCurrency() {
        moveCash("2026-03-02", "5000", "USD");   // plenty of dollars, but alpha is priced in pounds

        assertRejected(trading("2026-03-03", "1", "1"), 400, "Insufficient GBP cash");
        assertThat(balances(pf, "USD")).isEqualTo("[2026-03-02=5000]");
    }

    @Test
    void aSellOfMoreThanIsHeldIsRejectedAndWritesNothing() {
        moveCash("2026-03-02", "1000", "GBP");
        trade("2026-03-03", "5", "10");

        assertRejected(trading("2026-03-04", "-6", "10"), 400, "Cannot sell 6: only 5 held");

        assertThat(holdings(pf)).isEqualTo("[2026-03-03..null=5]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=1000, 2026-03-03=950]");
        assertThat(transactions(pf)).hasSize(2);
    }

    @Test
    void aSellOfSomethingNotHeldIsRejected() {
        moveCash("2026-03-02", "1000", "GBP");

        assertRejected(trading("2026-03-03", "-1", "10"), 400, "only 0 held");
        assertThat(holdings(pf)).isEqualTo("[]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=1000]");
    }

    @Test
    void tradesOnTheSameDayMergeAndALaterDayStartsANewPeriod() {
        moveCash("2026-03-01", "10000", "GBP");

        trade("2026-03-03", "10", "10");
        trade("2026-03-03", "2", "10");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..null=12]");

        trade("2026-03-08", "5", "10");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-08=12, 2026-03-08..null=17]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-01=10000, 2026-03-03=9880, 2026-03-08=9830]");
    }

    @Test
    void sellingEverythingClosesTheHoldingAndBuyingAgainStartsANewPeriod() {
        moveCash("2026-03-01", "1000", "GBP");
        trade("2026-03-03", "5", "10");

        TradeDto sold = trade("2026-03-04", "-5", "10");
        assertAmount(sold.holdingQuantity(), "0");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-04=5]");

        trade("2026-03-06", "2", "10");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-04=5, 2026-03-06..null=2]");
    }

    @Test
    void aBackdatedTradeShiftsLaterHoldingsBalancesAndRunningBalances() {
        moveCash("2026-03-01", "10000", "GBP");
        trade("2026-03-10", "10", "10");   // -100

        TradeDto backdated = trade("2026-03-05", "3", "10");   // -30

        assertAmount(backdated.holdingQuantity(), "3");
        assertAmount(backdated.cashBalance(), "9970");
        assertThat(holdings(pf)).isEqualTo("[2026-03-05..2026-03-10=3, 2026-03-10..null=13]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-01=10000, 2026-03-05=9970, 2026-03-10=9870]");
        assertThat(runningBalances(pf)).isEqualTo("[10000, 9970, 9870]");
    }

    @Test
    void aBackdatedSaleIsRejectedIfItWouldLeaveALaterPeriodNegative() {
        moveCash("2026-03-01", "10000", "GBP");
        trade("2026-03-03", "10", "10");
        trade("2026-03-08", "-6", "10");   // 4 held from the 8th

        // 10 are held on the 5th, but selling 7 then would leave 4 - 7 < 0 from the 8th
        assertRejected(trading("2026-03-05", "-7", "10"), 400, "negative holding");

        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-08=10, 2026-03-08..null=4]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-01=10000, 2026-03-03=9900, 2026-03-08=9960]");
        assertThat(transactions(pf)).hasSize(3);

        trade("2026-03-05", "-4", "10");   // 4 is the most that can go
        // nothing is left from the 8th, so the 6 held from the 5th now end there
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..2026-03-05=10, 2026-03-05..2026-03-08=6]");
    }

    @Test
    void aBackdatedBuyIsRejectedIfItWouldOverdrawCashLater() {
        moveCash("2026-03-01", "100", "GBP");
        moveCash("2026-03-20", "-100", "GBP");   // balance 0 from the 20th

        assertRejected(trading("2026-03-10", "1", "50"), 400, "2026-03-20");

        assertThat(holdings(pf)).isEqualTo("[]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-01=100, 2026-03-20=0]");
    }

    @Test
    void aSecurityWithoutACurrencyCannotBeTraded() {
        Security noCurrency = newSecurity("No Currency", null);
        moveCash("2026-03-01", "1000", "GBP");

        assertRejected(trading(noCurrency, "2026-03-02", "1", "1"), 400, "no currency");
        assertThat(holdings(pf)).isEqualTo("[]");
    }

    @Test
    void invalidRequestsAreRejected() {
        moveCash("2026-03-01", "1000", "GBP");

        assertRejected(trading("2026-03-02", "0", "10"), 400, "Quantity cannot be zero");
        assertRejected(() -> trades.create(owner, new TradeRequest(pf, alpha.getId(), LocalDate.parse("2026-03-02"),
                LocalDate.parse("2026-03-01"), d("1"), d("10"), null, null)), 400, "settlement date");
        assertRejected(() -> trades.create(owner, new TradeRequest(pf, 999_999L, LocalDate.parse("2026-03-02"),
                null, d("1"), d("10"), null, null)), 400, "security does not exist");

        assertThat(holdings(pf)).isEqualTo("[]");
        assertThat(transactions(pf)).hasSize(1);
    }

    @Test
    void anotherUsersPortfolioIsNotFound() {
        newUser("someone-else");
        moveCash("2026-03-01", "1000", "GBP");

        assertRejected(() -> trades.create("someone-else", new TradeRequest(pf, alpha.getId(),
                LocalDate.parse("2026-03-02"), null, d("1"), d("10"), null, null)), 404, "not found");
        assertThat(holdings(pf)).isEqualTo("[]");
    }

    TradeDto external(String type, String date, String quantity, String price) {
        return trades.create(owner, new TradeRequest(pf, alpha.getId(), LocalDate.parse(date), null,
                d(quantity), d(price), null, null, type));
    }

    @Test
    void aTransferInAddsTheHoldingAtItsCostAndMovesNoCash() {
        moveCash("2026-03-02", "1000", "GBP");

        TradeDto result = external("TRANSFER_IN", "2026-03-03", "10", "12.5");

        assertAmount(result.cashAmount(), "0");
        assertAmount(result.cashBalance(), "1000");
        assertAmount(result.holdingQuantity(), "10");
        assertThat(transactions(pf).get(1).get("type")).isEqualTo("TRANSFER_IN");
        assertThat(holdings(pf)).isEqualTo("[2026-03-03..null=10]");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=1000]");
    }

    @Test
    void aTransferOutRemovesTheHoldingAndMovesNoCash() {
        moveCash("2026-03-02", "1000", "GBP");
        trade("2026-03-03", "10", "10");

        TradeDto result = external("TRANSFER_OUT", "2026-03-04", "-4", "10");

        assertAmount(result.cashAmount(), "0");
        assertAmount(result.cashBalance(), "900");
        assertAmount(result.holdingQuantity(), "6");
        assertThat(transactions(pf).get(2).get("type")).isEqualTo("TRANSFER_OUT");
        assertThat(balances(pf, "GBP")).isEqualTo("[2026-03-02=1000, 2026-03-03=900]");
    }

    @Test
    void aTransferOutCannotExceedTheHoldingAndTheSignMustMatchTheType() {
        assertRejected(() -> external("TRANSFER_OUT", "2026-03-04", "-1", "10"), 400, "");
        assertRejected(() -> external("TRANSFER_IN", "2026-03-04", "-1", "10"), 400, "positive quantity");
        assertRejected(() -> external("TRANSFER_OUT", "2026-03-04", "1", "10"), 400, "negative quantity");
    }
}
