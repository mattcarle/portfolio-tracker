package org.example.portfoliotracker.trades;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/trades")
@Tag(name = "Trades")
public class TradeController {

    private final TradeService trades;

    public TradeController(TradeService trades) {
        this.trades = trades;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a trade",
            description = "Records a BUY (positive quantity) or SELL (negative quantity) transaction, updates the holding "
                    + "history and moves the cash balance by -(quantity x price), both from the trade date onwards. The "
                    + "date may be in the past. Rejected (400) if the holding or the cash balance would go negative on "
                    + "any date. 404 if the portfolio is not yours.")
    public TradeDto create(Authentication auth, @Valid @RequestBody TradeRequest request) {
        return trades.create(auth.getName(), request);
    }
}
