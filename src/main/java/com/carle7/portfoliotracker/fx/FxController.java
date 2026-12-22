package com.carle7.portfoliotracker.fx;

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

    /** The rates stored for a currency pair. */
    public record PairDto(String baseCurrency, String quoteCurrency, LocalDate fromDate, LocalDate toDate, long count) {
    }

    private final FxRateService fx;
    private final FxRateRepository rates;
    private final java.time.Clock clock;

    public FxController(FxRateService fx, FxRateRepository rates, java.time.Clock clock) {
        this.fx = fx;
        this.rates = rates;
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

    @GetMapping("/quote")
    @Operation(summary = "Look up an exchange rate",
            description = "As rate, but asked of Yahoo Finance now rather than read from what is stored (which is used "
                    + "only if Yahoo has nothing). Nothing is saved. 404 if there is no rate.")
    public RateDto quote(@RequestParam String from, @RequestParam String to,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        if (!from.matches("[A-Za-z]{3}") || !to.matches("[A-Za-z]{3}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Currencies are 3-letter codes.");
        }
        FxRateService.Rate rate = fx.quote(from, to, date).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "No exchange rate found for " + from + " to " + to + " on " + date + "."));
        return new RateDto(from.toUpperCase(), to.toUpperCase(), date, rate.rate(), rate.date());
    }

    @GetMapping("/pairs")
    @Operation(summary = "List the currency pairs with rates",
            description = "Each pair that has rates stored: the first and last dates and how many rates there are.")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.List<PairDto> pairs() {
        return rates.findPairStats().stream()
                .map(p -> new PairDto(p.getBaseCurrency().trim(), p.getQuoteCurrency().trim(), p.getFirstDate(),
                        p.getLastDate(), p.getCount()))
                .toList();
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
