package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.portfolios.Portfolio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TransferServiceTest extends DatabaseTestSupport {

    @Autowired TransferService transfers;
    @Autowired TransactionService transactionService;
    @Autowired CashService cash;

    String owner = "transfer-owner";
    long from;
    long to;

    @BeforeEach
    void setUp() {
        var user = newUser(owner);
        from = newPortfolio(user);
        to = portfolios.save(new Portfolio(user.getId(), null, "Second", null, true)).getId();
        deposit(from, "2026-03-01", "100");
    }

    static LocalDate day(String date) {
        return LocalDate.parse(date);
    }

    void deposit(long portfolio, String date, String amount) {
        cash.create(owner, new CashRequest(portfolio, day(date), d(amount), "GBP", null, null, null));
    }

    TransferDto transfer(String date, String amount) {
        return transfers.create(owner, new TransferRequest(from, to, "GBP", day(date), day(date).plusDays(1),
                d(amount), null, "T-REF"));
    }

    String balances(long portfolio) {
        return transactionService.list(owner, portfolio, "GBP").transactions().stream()
                .map(t -> t.runningBalance().stripTrailingZeros().toPlainString()).toList().toString();
    }

    @Test
    void aTransferMovesCashFromOnePortfolioToTheOther() {
        TransferDto result = transfer("2026-03-05", "40");

        assertAmount(result.fromCashBalance(), "60");
        assertAmount(result.toCashBalance(), "40");
        TransactionDto out = transactionService.list(owner, from, "GBP").transactions().get(0);
        assertThat(out.type()).isEqualTo("TRANSFER");
        assertAmount(out.amount(), "-40");
        assertThat(out.reference()).isEqualTo("T-REF");
        TransactionDto in = transactionService.list(owner, to, "GBP").transactions().get(0);
        assertThat(in.type()).isEqualTo("TRANSFER");
        assertAmount(in.amount(), "40");
        assertThat(balances(from)).isEqualTo("[60, 100]");
        assertThat(balances(to)).isEqualTo("[40]");
    }

    @Test
    void anAmountAboveTheAvailableBalanceIsRejectedAndNothingIsWritten() {
        assertRejected(() -> transfer("2026-03-05", "100.01"), 400, "Insufficient GBP cash");
        assertThat(balances(from)).isEqualTo("[100]");
        assertThat(transactionService.list(owner, to, "GBP").transactions()).isEmpty();
    }

    @Test
    void aBackdatedTransferThatWouldOverdrawALaterDateIsRejected() {
        cash.create(owner, new CashRequest(from, day("2026-03-10"), d("-90"), "GBP", null, null, null));

        assertRejected(() -> transfer("2026-03-05", "20"), 400, "Insufficient GBP cash");   // 10 left from the 10th
        transfer("2026-03-05", "10");
        assertThat(balances(from)).isEqualTo("[0, 90, 100]");
    }

    @Test
    void otherInvalidTransfersAreRejected() {
        assertRejected(() -> transfers.create(owner, new TransferRequest(from, from, "GBP", day("2026-03-05"), null,
                d("1"), null, null)), 400, "different portfolio");
        assertRejected(() -> transfers.create(owner, new TransferRequest(from, to, "GBP", day("2026-03-05"),
                day("2026-03-01"), d("1"), null, null)), 400, "settlement date");
        assertRejected(() -> transfers.create(owner, new TransferRequest(from, to, "GBP", day("2026-03-05"), null,
                d("1.001"), null, null)), 400, "GBP amounts allow up to 2 decimal places");
        for (String amount : new String[] {"0", "-5"}) {
            assertRejected(() -> transfers.create(owner, new TransferRequest(from, to, "GBP", day("2026-03-05"),
                    null, d(amount), null, null)), 400, "greater than zero");
        }
        long strangers = newPortfolio(newUser("someone-else"));
        assertRejected(() -> transfers.create(owner, new TransferRequest(from, strangers, "GBP", day("2026-03-05"),
                null, d("1"), null, null)), 404, "not found");
    }

    @Test
    void deletingEitherLegDeletesBothAndRestoresTheBalances() {
        TransferDto result = transfer("2026-03-05", "40");

        transactionService.delete(owner, to, result.toTransactionId());

        assertThat(balances(from)).isEqualTo("[100]");
        assertThat(transactionService.list(owner, to, "GBP").transactions()).isEmpty();
    }

    @Test
    void aTransferCannotBeDeletedOnceTheMoneyHasBeenSpent() {
        TransferDto result = transfer("2026-03-05", "40");
        cash.create(owner, new CashRequest(to, day("2026-03-06"), d("-30"), "GBP", null, null, null));

        assertRejected(() -> transactionService.delete(owner, from, result.fromTransactionId()), 400, "Insufficient GBP cash");
        assertThat(balances(from)).isEqualTo("[60, 100]");
    }

    @Test
    void aTransferCannotBeEdited() {
        TransferDto result = transfer("2026-03-05", "40");

        assertRejected(() -> transactionService.update(owner, from, result.fromTransactionId(),
                new TransactionUpdateRequest(day("2026-03-05"), null, null, null, d("-10"), "GBP", null)),
                400, "cannot be edited");
    }
}
