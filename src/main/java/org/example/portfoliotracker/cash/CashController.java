package org.example.portfoliotracker.cash;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/cash")
@Tag(name = "Cash")
public class CashController {

    private final CashService cash;

    public CashController(CashService cash) {
        this.cash = cash;
    }

    @GetMapping
    @Operation(summary = "Get the cash balances and cash transactions of a portfolio and its sub-portfolios",
            description = "For the portfolio and all its sub-portfolios, at any depth: the latest cash balance in each "
                    + "currency (empty if none), each with the id and name of its portfolio and not added up, and the "
                    + "100 most recent deposits and withdrawals, newest first. With asOfDate (yyyy-mm-dd), the balances are those in "
                    + "force on that date. 404 if the portfolio is not yours.")
    public CashSummaryDto get(Authentication auth, @RequestParam long portfolioId,
                              @RequestParam(required = false)
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        return cash.summary(auth.getName(), portfolioId, asOfDate);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a cash transaction",
            description = "A positive amount records a DEPOSIT, a negative amount a WITHDRAWAL (or, with type INTEREST and a positive amount, INTEREST), and the cash balance "
                    + "in that currency moves by the amount from the given date onwards (each currency has its own "
                    + "balance history; the date may be in the past). Rejected (400) if the balance would go below "
                    + "zero on any date. 404 if the portfolio is not yours.")
    public CashDto create(Authentication auth, @Valid @RequestBody CashRequest request) {
        return cash.create(auth.getName(), request);
    }
}
