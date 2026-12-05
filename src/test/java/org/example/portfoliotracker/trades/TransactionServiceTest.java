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
}
