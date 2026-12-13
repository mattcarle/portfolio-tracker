package org.example.portfoliotracker.fx;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/fx")
@Tag(name = "FX rates")
public class FxController {

    /** The rate between two currencies on a date. */
    public record RateDto(String from, String to, LocalDate date, BigDecimal rate, LocalDate rateDate) {
    }

    private final FxRateService fx;
    private final java.time.Clock clock;

    public FxController(FxRateService fx, java.time.Clock clock) {
        this.fx = fx;
        this.clock = clock;
    }

    @GetMapping("/rate")
    @Operation(summary = "Get an exchange rate",
            description = "The number of units of currency `to` that one unit of `from` buys on the date (the latest day: today), "
                    + "taken from the latest rate stored on or before it; rateDate says which day that is. 404 if no rate is stored "
                    + "for the pair.")
    public RateDto rate(@RequestParam String from, @RequestParam String to,
                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate on = date == null ? LocalDate.now(clock) : date;
        FxRateService.Rate rate = fx.rate(from, to, on).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "No exchange rate is stored for " + from + " to " + to + " on or before " + on + "."));
        return new RateDto(from.trim().toUpperCase(), to.trim().toUpperCase(), on, rate.rate(), rate.date());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Get the latest exchange rates",
            description = "Fetches the rates of every currency held (securities and cash) against the reference currency of each user, from the "
                    + "latest day already stored up to today. A pair that fails is skipped and counted.")
    public FxRateService.Result refresh() {
        return fx.refreshAll(false);
    }

    @PostMapping("/refresh-history")
    @Operation(summary = "Refresh the historical exchange rates",
            description = "As refresh, but from the date each currency was first held, whatever is already stored.")
    public FxRateService.Result refreshHistory() {
        return fx.refreshAll(true);
    }
}
