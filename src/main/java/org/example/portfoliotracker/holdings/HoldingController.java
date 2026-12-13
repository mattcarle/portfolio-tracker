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
    private final HoldingTotalsService totals;

    public HoldingController(HoldingService holdings, HoldingTotalsService totals) {
        this.holdings = holdings;
        this.totals = totals;
    }

    @GetMapping
    @Operation(summary = "List the holdings of a portfolio and its sub-portfolios",
            description = "Holdings of one of the current user's portfolios and of all its sub-portfolios, at any depth, by security name then start date; each holding carries the id and name of the portfolio it belongs to (they are not added up across portfolios). "
                    + "Without asOfDate: every holding period, past and current (a null toDate means current), "
                    + "with no valuation. With asOfDate (yyyy-mm-dd): only the holdings in force on that date, each "
                    + "with marketValue = quantity x the latest closing price on or before that date, in the "
                    + "security's currency (price and priceDate show which price was used; all three are null if the "
                    + "price table has none). bookValue is the cost of the quantity still held, by the average cost "
                    + "method: the portfolio BUY and SELL trades in the security up to asOfDate are replayed, a buy "
                    + "adding quantity x price and a sale removing the units sold at the average cost at the time. "
                    + "averagePrice is bookValue / quantity. Both are null if there are no such trades. previousPrice is the price before the one used, and dayGain = quantity x (price - previousPrice); both are null if there is no earlier price. "
                    + "With versusDate (yyyy-mm-dd, which needs asOfDate and must be earlier than it; otherwise 400) the holdings are compared with that date instead: "
                    + "previousPrice is the latest price on or before versusDate and dayGain the change in value since then. 404 if the "
                    + "portfolio is not yours.")
    public List<HoldingDto> list(Authentication auth, @PathVariable long portfolioId,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate versusDate) {
        return holdings.list(auth.getName(), portfolioId, asOfDate, versusDate);
    }

    @GetMapping("/totals")
    @Operation(summary = "Total the holdings of a portfolio in one currency",
            description = "The holdings of one of the current user's portfolios and of all its sub-portfolios, valued on asOfDate, added up per "
                    + "currency and then across currencies in a reference currency (referenceCurrency, else the user's own, GBP until changed; "
                    + "see /api/settings/reference-currency). Each currency is converted at the latest exchange rate on or before asOfDate "
                    + "(see /api/fx), so the totals are what the holdings are worth in the reference currency that day. marketValue and bookValue "
                    + "add in the cash balances if includeCash is true. gain is market value less book value and dayGain the change since "
                    + "versusDate (earlier than asOfDate; else the previous price), each with the base it is a gain on, so gain / gainBase is a "
                    + "percentage; both are of the holdings that have what they need. A currency with no stored rate is listed in missingRates "
                    + "and left out of the total, and complete is false if anything is left out. 400 without asOfDate; 404 if the portfolio is not yours.")
    public HoldingTotalsDto totals(Authentication auth, @PathVariable long portfolioId,
                                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
                                   @RequestParam(required = false)
                                   @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate versusDate,
                                   @RequestParam(required = false) String referenceCurrency,
                                   @RequestParam(defaultValue = "false") boolean includeCash) {
        return totals.totals(auth.getName(), portfolioId, asOfDate, versusDate, referenceCurrency, includeCash);
    }
}
