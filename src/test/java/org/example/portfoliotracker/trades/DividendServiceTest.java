package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.securities.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DividendServiceTest extends DatabaseTestSupport {

    @Autowired DividendService dividends;
    @Autowired TransactionService transactionService;
    @Autowired TradeService trades;
    @Autowired CashService cash;

    String owner = "div-owner";
    long pf;
    Security alpha;   // GBP

    @BeforeEach
    void setUp() {
        pf = newPortfolio(newUser(owner));
        alpha = newSecurity("Alpha", "GBP");
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    DividendDto dividend(String date, String amount) {
        return dividends.create(owner, new DividendRequest(pf, alpha.getId(), day(date), day(date).plusDays(2),
                d(amount), null, "DIV"));
    }

    String balances() {
        return transactionService.list(owner, pf, "GBP").transactions().stream().map(TransactionDto::runningBalance)
                .map(b -> b.stripTrailingZeros().toPlainString()).toList().toString();
    }

    @Test
    void aDividendAddsItsAmountToTheCashBalanceInTheSecuritysCurrency() {
        DividendDto result = dividend("2026-03-03", "12.34");

        assertThat(result.currency()).isEqualTo("GBP");
        assertAmount(result.cashBalance(), "12.34");
        TransactionDto listed = transactionService.list(owner, pf, "GBP").transactions().get(0);
        assertThat(listed.type()).isEqualTo("DIVIDEND");
        assertThat(listed.securityName()).isEqualTo("Alpha");
        assertThat(listed.quantity()).isNull();
        assertAmount(listed.amount(), "12.34");
        assertThat(listed.reference()).isEqualTo("DIV");
        assertThat(listed.settlementDate()).isEqualTo(day("2026-03-05"));
    }

    @Test
    void aBackdatedDividendShiftsTheLaterBalances() {
        cash.create(owner, new CashRequest(pf, day("2026-03-10"), d("100"), "GBP", null, null, null));

        dividend("2026-03-01", "5");

        assertThat(balances()).isEqualTo("[105, 5]");
    }

    @Test
    void invalidDividendsAreRejected() {
        assertRejected(() -> dividends.create(owner, new DividendRequest(pf, alpha.getId(), day("2026-03-03"),
                day("2026-03-01"), d("5"), null, null)), 400, "settlement date");
        assertRejected(() -> dividends.create(owner, new DividendRequest(pf, alpha.getId(), day("2026-03-03"),
                null, d("5.001"), null, null)), 400, "GBP amounts allow up to 2 decimal places");
        assertRejected(() -> dividends.create(owner, new DividendRequest(pf, 99999L, day("2026-03-03"),
                null, d("5"), null, null)), 400, "security does not exist");
        newUser("someone-else");
        assertRejected(() -> dividends.create("someone-else", new DividendRequest(pf, alpha.getId(),
                day("2026-03-03"), null, d("5"), null, null)), 404, "not found");
    }

    @Test
    void aDividendCanBeEditedAndDeleted() {
        cash.create(owner, new CashRequest(pf, day("2026-03-01"), d("100"), "GBP", null, null, null));
        DividendDto created = dividend("2026-03-03", "10");

        TransactionDto edited = transactionService.update(owner, pf, created.transactionId(),
                new TransactionUpdateRequest(day("2026-03-04"), null, null, null, d("25"), null, "R2"));

        assertThat(edited.type()).isEqualTo("DIVIDEND");
        assertAmount(edited.amount(), "25");
        assertThat(balances()).isEqualTo("[125, 100]");

        transactionService.delete(owner, pf, created.transactionId());
        assertThat(balances()).isEqualTo("[100]");
    }
}
