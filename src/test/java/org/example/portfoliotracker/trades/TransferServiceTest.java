package org.example.portfoliotracker.trades;

import org.example.portfoliotracker.DatabaseTestSupport;
import org.example.portfoliotracker.cash.CashRequest;
import org.example.portfoliotracker.cash.CashService;
import org.example.portfoliotracker.holdings.HoldingService;
import org.example.portfoliotracker.portfolios.Portfolio;
import org.example.portfoliotracker.securities.Security;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TransferServiceTest extends DatabaseTestSupport {

    @Autowired TransferService transfers;
    @Autowired TransactionService transactionService;
    @Autowired CashService cash;
    @Autowired TradeService trades;
    @Autowired HoldingService holdingService;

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
        assertThat(out.type()).isEqualTo("TRANSFER_INTERNAL_CASH");
        assertAmount(out.amount(), "-40");
        assertThat(out.reference()).isEqualTo("T-REF");
        TransactionDto in = transactionService.list(owner, to, "GBP").transactions().get(0);
        assertThat(in.type()).isEqualTo("TRANSFER_INTERNAL_CASH");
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

    // ---- transfers of a holding

    Security alpha() {
        return newSecurity("Alpha", "GBP");
    }

    void trade(Security security, long portfolio, String date, String quantity, String price) {
        trades.create(owner, new TradeRequest(portfolio, security.getId(), day(date), null, d(quantity), d(price), null, null));
    }

    HoldingTransferDto transferHolding(Security security, String date) {
        return transfers.createHolding(owner, new HoldingTransferRequest(from, to, security.getId(), day(date), null, null, "H-REF"));
    }

    @Test
    void aHoldingTransferMovesTheWholeHoldingAndItsCost() {
        Security alpha = alpha();
        trade(alpha, from, "2026-03-02", "10", "5");   // costs 50 of the 100

        HoldingTransferDto result = transferHolding(alpha, "2026-03-05");

        assertAmount(result.quantity(), "10");
        assertAmount(result.averageCost(), "5");
        assertThat(holdings(from)).isEqualTo("[2026-03-02..2026-03-05=10]");
        assertThat(holdings(to)).isEqualTo("[2026-03-05..null=10]");
        var arrived = holdingService.list(owner, to, day("2026-03-06")).get(0);
        assertAmount(arrived.quantity(), "10");
        assertAmount(arrived.bookValue(), "50");   // the units kept their cost
        assertAmount(arrived.averagePrice(), "5");
        TransactionDto in = transactionService.list(owner, to, "GBP").transactions().get(0);
        assertThat(in.type()).isEqualTo("TRANSFER_INTERNAL_HOLDING");
        assertAmount(in.quantity(), "10");
        assertAmount(in.amount(), "0");
        assertThat(in.reference()).isEqualTo("H-REF");
        TransactionDto out = transactionService.list(owner, from, "GBP").transactions().get(0);
        assertAmount(out.quantity(), "-10");
        assertThat(balances(from)).isEqualTo("[50, 50, 100]");   // no cash moved
    }

    @Test
    void aHoldingTransferNeedsAHoldingOnTheDate() {
        Security alpha = alpha();
        trade(alpha, from, "2026-03-10", "10", "5");

        assertRejected(() -> transferHolding(alpha, "2026-03-05"), 400, "holds no Alpha");
        assertThat(holdings(to)).isEqualTo("[]");
    }

    @Test
    void aHoldingTransferThatWouldLeaveALaterSaleShortIsRejected() {
        Security alpha = alpha();
        trade(alpha, from, "2026-03-02", "10", "5");
        trade(alpha, from, "2026-03-08", "-4", "6");

        assertRejected(() -> transferHolding(alpha, "2026-03-05"), 400, "negative holding");
        assertThat(holdings(from)).isEqualTo("[2026-03-02..2026-03-08=10, 2026-03-08..null=6]");
        assertThat(holdings(to)).isEqualTo("[]");
    }

    @Test
    void deletingAHoldingTransferPutsTheHoldingBack() {
        Security alpha = alpha();
        trade(alpha, from, "2026-03-02", "10", "5");
        HoldingTransferDto result = transferHolding(alpha, "2026-03-05");

        transactionService.delete(owner, to, result.toTransactionId());

        assertThat(holdings(from)).isEqualTo("[2026-03-02..null=10]");
        assertThat(holdings(to)).isEqualTo("[]");
        assertThat(transactionService.list(owner, to, "GBP").transactions()).isEmpty();
        assertThat(balances(from)).isEqualTo("[50, 100]");
    }

    @Test
    void aHoldingCannotBeTransferredToTheSamePortfolio() {
        Security alpha = alpha();
        trade(alpha, from, "2026-03-02", "10", "5");

        assertRejected(() -> transfers.createHolding(owner,
                new HoldingTransferRequest(from, from, alpha.getId(), day("2026-03-05"), null, null, null)), 400, "different portfolio");
    }
}
