package org.example.portfoliotracker.trades;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @PutMapping("/{id}")
    @Operation(summary = "Edit a transaction",
            description = "Changes the date, settlement date, reference and quantity and price (a buy or sell: the "
                    + "security cannot change) or amount and currency (a deposit or withdrawal) of a transaction, "
                    + "and corrects the holding and cash history to match. Rejected (400) if the holding or the cash "
                    + "balance would go negative on any date. 404 if the portfolio or transaction is not yours.")
    public TransactionDto update(Authentication auth, @PathVariable long portfolioId, @PathVariable long id,
                                 @Valid @RequestBody TransactionUpdateRequest request) {
        return transactions.update(auth.getName(), portfolioId, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a transaction",
            description = "Deletes the transaction and undoes its effect on the holding and cash history. Rejected "
                    + "(400) if that would make the holding or the cash balance negative on any date. 404 if the "
                    + "portfolio or transaction is not yours.")
    public void delete(Authentication auth, @PathVariable long portfolioId, @PathVariable long id) {
        transactions.delete(auth.getName(), portfolioId, id);
    }
}
