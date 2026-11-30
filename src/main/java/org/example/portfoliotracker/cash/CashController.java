package org.example.portfoliotracker.cash;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cash")
@Tag(name = "Cash")
public class CashController {

    private final CashService cash;

    public CashController(CashService cash) {
        this.cash = cash;
    }

    @GetMapping
    @Operation(summary = "Get a portfolio's cash balance and cash transactions",
            description = "The latest cash balance in each currency (empty if none) and the 100 most recent "
                    + "deposits and withdrawals, newest first. 404 if the portfolio is not yours.")
    public CashSummaryDto get(Authentication auth, @RequestParam long portfolioId) {
        return cash.summary(auth.getName(), portfolioId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a cash transaction",
            description = "A positive amount records a DEPOSIT, a negative amount a WITHDRAWAL, and the cash balance "
                    + "in that currency moves by the amount from the given date onwards (each currency has its own "
                    + "balance history; the date may be in the past). Rejected (400) if the balance would go below "
                    + "zero on any date. 404 if the portfolio is not yours.")
    public CashDto create(Authentication auth, @Valid @RequestBody CashRequest request) {
        return cash.create(auth.getName(), request);
    }
}
