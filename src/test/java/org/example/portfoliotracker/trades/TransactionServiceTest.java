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

class TransactionServiceTest extends DatabaseTestSupport {

    @Autowired TransactionService transactionService;
    @Autowired TradeService trades;
    @Autowired CashService cash;

    String owner = "tx-owner";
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

    void deposit(String date, String amount, String currency) {
        cash.create(owner, new CashRequest(pf, day(date), d(amount), currency, null, null, null));
    }

    void buy(String date, String quantity, String price) {
        trades.create(owner, new TradeRequest(pf, alpha.getId(), day(date), day(date).plusDays(2),
                d(quantity), d(price), null, "REF-" + date));
    }

    @Test
    void listsTheTransactionsOfACurrencyNewestFirstWithRunningBalances() {
        deposit("2026-03-01", "1000", "GBP");
        buy("2026-03-03", "10", "12.50");           // -125.00
        deposit("2026-03-05", "50", "GBP");
        deposit("2026-03-04", "200", "USD");        // another currency: not listed with GBP

        TransactionListDto result = transactionService.list(owner, pf, "GBP");

        assertThat(result.currency()).isEqualTo("GBP");
        assertThat(result.transactions()).extracting(TransactionDto::type)
                .containsExactly("DEPOSIT", "BUY", "DEPOSIT");
        assertThat(result.transactions()).extracting(t -> t.runningBalance().stripTrailingZeros().toPlainString())
                .containsExactly("925", "875", "1000");

        TransactionDto bought = result.transactions().get(1);
        assertThat(bought.securityName()).isEqualTo("Alpha");
        assertThat(bought.quantity()).isEqualByComparingTo("10");
        assertThat(bought.price()).isEqualByComparingTo("12.50");
        assertAmount(bought.amount(), "-125.00");
        assertThat(bought.settlementDate()).isEqualTo(day("2026-03-05"));
        assertThat(bought.reference()).isEqualTo("REF-2026-03-03");

        TransactionDto deposited = result.transactions().get(0);
        assertThat(deposited.securityId()).isNull();
        assertThat(deposited.securityName()).isNull();
        assertThat(deposited.quantity()).isNull();
    }

    @Test
    void withoutACurrencyTheOneOfTheLatestTransactionIsListed() {
        deposit("2026-03-01", "1000", "GBP");
        deposit("2026-03-04", "200", "USD");

        TransactionListDto result = transactionService.list(owner, pf, null);

        assertThat(result.currency()).isEqualTo("USD");
        assertThat(result.currencies()).containsExactly("USD", "GBP");
        assertThat(result.transactions()).hasSize(1);
    }

    @Test
    void aBackdatedTransactionShiftsTheBalancesAfterIt() {
        deposit("2026-03-05", "100", "GBP");
        deposit("2026-03-01", "40", "GBP");

        assertThat(transactionService.list(owner, pf, "GBP").transactions())
                .extracting(t -> t.runningBalance().stripTrailingZeros().toPlainString())
                .containsExactly("140", "40");
    }

    @Test
    void aPortfolioWithNoTransactionsHasNothingToList() {
        TransactionListDto result = transactionService.list(owner, pf, null);

        assertThat(result.currency()).isNull();
        assertThat(result.currencies()).isEmpty();
        assertThat(result.transactions()).isEmpty();
        assertThat(transactionService.list(owner, pf, "gbp").transactions()).isEmpty();
    }

    @Test
    void aPortfolioThatIsNotTheUsersIsNotFound() {
        newUser("someone-else");
        assertRejected(() -> transactionService.list("someone-else", pf, null), 404, "not found");
    }

    long idOf(String type, String date) {
        return transactionService.list(owner, pf, "GBP").transactions().stream()
                .filter(t -> t.type().equals(type) && t.date().equals(day(date))).findFirst().orElseThrow().id();
    }

    String balances() {
        return transactionService.list(owner, pf, "GBP").transactions().stream().map(TransactionDto::runningBalance)
                .map(b -> b.stripTrailingZeros().toPlainString()).toList().toString();
    }

    @Test
    void editingATradeCorrectsTheCashAndRunningBalances() {
        deposit("2026-03-01", "1000", "GBP");
        buy("2026-03-03", "10", "12.50");           // -125
        deposit("2026-03-05", "50", "GBP");

        TransactionDto edited = transactionService.update(owner, pf, idOf("BUY", "2026-03-03"),
                new TransactionUpdateRequest(day("2026-03-04"), null, d("20"), d("10"), null, null, "R2"));

        assertAmount(edited.amount(), "-200");
        assertThat(edited.reference()).isEqualTo("R2");
        assertThat(balances()).isEqualTo("[850, 800, 1000]");
    }

    @Test
    void editingATradeIntoASaleFlipsItsType() {
        deposit("2026-03-01", "1000", "GBP");
        buy("2026-03-02", "10", "10");
        buy("2026-03-03", "5", "10");

        TransactionDto edited = transactionService.update(owner, pf, idOf("BUY", "2026-03-03"),
                new TransactionUpdateRequest(day("2026-03-03"), null, d("-5"), d("12"), null, null, null));

        assertThat(edited.type()).isEqualTo("SELL");
        assertAmount(edited.amount(), "60");
        assertThat(balances()).isEqualTo("[960, 900, 1000]");
    }

    @Test
    void anEditThatWouldLeaveNegativeCashIsRejected() {
        deposit("2026-03-01", "100", "GBP");
        buy("2026-03-02", "5", "10");
        long id = idOf("DEPOSIT", "2026-03-01");

        assertRejected(() -> transactionService.update(owner, pf, id,
                new TransactionUpdateRequest(day("2026-03-01"), null, null, null, d("40"), "GBP", null)),
                400, "Insufficient GBP cash");
        assertThat(balances()).isEqualTo("[50, 100]");
    }

    @Test
    void deletingATradeRestoresTheCash() {
        deposit("2026-03-01", "1000", "GBP");
        buy("2026-03-03", "10", "12.50");

        transactionService.delete(owner, pf, idOf("BUY", "2026-03-03"));

        assertThat(balances()).isEqualTo("[1000]");
    }

    @Test
    void deletingADepositThatPaysForATradeIsRejected() {
        deposit("2026-03-01", "1000", "GBP");
        buy("2026-03-03", "10", "12.50");
        long id = idOf("DEPOSIT", "2026-03-01");

        assertRejected(() -> transactionService.delete(owner, pf, id), 400, "Insufficient GBP cash");
        assertThat(transactionService.list(owner, pf, "GBP").transactions()).hasSize(2);
    }

    @Test
    void aTransactionOfAnotherPortfolioIsNotFound() {
        deposit("2026-03-01", "1000", "GBP");
        long id = idOf("DEPOSIT", "2026-03-01");
        long other = newPortfolio(newUser("tx-other"));

        assertRejected(() -> transactionService.delete("tx-other", other, id), 404, "not found");
        assertRejected(() -> transactionService.delete(owner, pf, id + 1000), 404, "not found");
    }
}
