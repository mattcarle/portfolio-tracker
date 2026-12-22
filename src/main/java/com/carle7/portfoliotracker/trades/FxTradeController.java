package com.carle7.portfoliotracker.trades;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/fx-trades")
@Tag(name = "FX trades")
public class FxTradeController {

    private final FxTradeService trades;

    public FxTradeController(FxTradeService trades) {
        this.trades = trades;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Exchange one currency for another",
            description = "Records two linked FX transactions: fromAmount out of the fromCurrency balance and toAmount "
                    + "into the toCurrency balance. Rejected (400) if the fromCurrency balance would go negative on any "
                    + "date. Deleting either transaction deletes both.")
    public TransactionDto create(Authentication auth, @PathVariable long portfolioId,
                                 @Valid @RequestBody FxTradeRequest request) {
        return trades.create(auth.getName(), portfolioId, request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit an FX trade", description = "id is that of either of its two transactions.")
    public TransactionDto update(Authentication auth, @PathVariable long portfolioId, @PathVariable long id,
                                 @Valid @RequestBody FxTradeRequest request) {
        return trades.update(auth.getName(), portfolioId, id, request);
    }
}
