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
@RequestMapping("/api/transfers")
@Tag(name = "Transfers")
public class TransferController {

    private final TransferService transfers;

    public TransferController(TransferService transfers) {
        this.transfers = transfers;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Transfer cash between portfolios",
            description = "Moves a positive amount of cash in one currency from one of your portfolios to another: "
                    + "a TRANSFER transaction (negative) in the from portfolio and one (positive) in the to portfolio, "
                    + "each moving that portfolio's cash balance from the date onwards. The date may be in the past. "
                    + "Rejected (400) if the amount exceeds the from portfolio's available cash on the date or on any "
                    + "later date, or if both portfolios are the same. 404 if either portfolio is not yours. Deleting "
                    + "either transaction deletes both.")
    public TransferDto create(Authentication auth, @Valid @RequestBody TransferRequest request) {
        return transfers.create(auth.getName(), request);
    }
}
