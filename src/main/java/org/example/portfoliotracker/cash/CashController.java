package org.example.portfoliotracker.cash;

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
@RequestMapping("/api/cash")
@Tag(name = "Cash")
public class CashController {

    private final CashService cash;

    public CashController(CashService cash) {
        this.cash = cash;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a cash transaction",
            description = "A positive amount records a DEPOSIT, a negative amount a WITHDRAWAL, and the cash balance "
                    + "moves by the amount. Rejected (400) if a withdrawal would take the balance below zero or the "
                    + "currency differs from the portfolio's. 404 if the portfolio is not yours.")
    public CashDto create(Authentication auth, @Valid @RequestBody CashRequest request) {
        return cash.create(auth.getName(), request);
    }
}
