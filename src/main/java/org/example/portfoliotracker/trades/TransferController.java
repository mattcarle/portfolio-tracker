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
                    + "a TRANSFER_INTERNAL_CASH transaction (negative) in the from portfolio and one (positive) in the to portfolio, "
                    + "each moving that portfolio's cash balance from the date onwards. The date may be in the past. "
                    + "Rejected (400) if the amount exceeds the from portfolio's available cash on the date or on any "
                    + "later date, or if both portfolios are the same. 404 if either portfolio is not yours. Deleting "
                    + "either transaction deletes both.")
    public TransferDto create(Authentication auth, @Valid @RequestBody TransferRequest request) {
        return transfers.create(auth.getName(), request);
    }

    @PostMapping("/holding")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Transfer a holding between portfolios",
            description = "Moves the whole holding of a security from one of your portfolios to another: the quantity the from "
                    + "portfolio holds on the date leaves it that day and arrives in the to portfolio. A TRANSFER_INTERNAL_HOLDING transaction "
                    + "(negative quantity) is recorded in the from portfolio and one (positive quantity) in the to portfolio; no "
                    + "cash moves. The units keep their cost: the price on both is the average cost per unit in the from portfolio "
                    + "on the date. The date may be in the past. Rejected (400) if the from portfolio holds none of the "
                    + "security on the date, if a later sale would be left short, or if both portfolios are the same. 404 if "
                    + "either portfolio is not yours. Deleting either transaction deletes both.")
    public HoldingTransferDto createHolding(Authentication auth, @Valid @RequestBody HoldingTransferRequest request) {
        return transfers.createHolding(auth.getName(), request);
    }
}
