package org.example.portfoliotracker.trades;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/transactions")
@Tag(name = "Transactions")
public class TransactionController {

    private final TransactionService transactions;

    public TransactionController(TransactionService transactions) {
        this.transactions = transactions;
    }

    @GetMapping
    @Operation(summary = "List a portfolio's transactions in one currency",
            description = "The 500 most recent transactions (buys, sells, deposits and withdrawals) of one of the "
                    + "current user's portfolios in a currency, newest first, each with the signed cash amount and the "
                    + "running cash balance in that currency after it. Without a currency, the one of the latest "
                    + "transaction is used. The result also lists every currency the portfolio has transactions in. "
                    + "404 if the portfolio is not yours.")
    public TransactionListDto list(Authentication auth, @PathVariable long portfolioId,
                                   @RequestParam(required = false) String currency) {
        return transactions.list(auth.getName(), portfolioId, currency);
    }
}
