package org.example.portfoliotracker.holdings;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/holdings")
@Tag(name = "Holdings")
public class HoldingController {

    private final HoldingService holdings;

    public HoldingController(HoldingService holdings) {
        this.holdings = holdings;
    }

    @GetMapping
    @Operation(summary = "List a portfolio's holdings",
            description = "Holdings of one of the current user's portfolios, by security name then start date. "
                    + "Without asOfDate: every holding period, past and current (a null toDate means current), "
                    + "with no valuation. With asOfDate (yyyy-mm-dd): only the holdings in force on that date, each "
                    + "with marketValue = quantity x the latest closing price on or before that date, in the "
                    + "security's currency (price and priceDate show which price was used; all three are null if the "
                    + "price table has none). 404 if the portfolio is not yours.")
    public List<HoldingDto> list(Authentication auth, @PathVariable long portfolioId,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        return holdings.list(auth.getName(), portfolioId, asOfDate);
    }
}
