package com.carle7.portfoliotracker.securities;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/securities")
@Tag(name = "Securities")
public class SecurityController {

    private final SecurityLookupService lookup;
    private final SecurityService securities;
    private final PriceService prices;
    private final SuggestedPriceService suggestedPrices;
    private final PriceRefreshService refresh;
    private final FtClient ft;

    public SecurityController(SecurityLookupService lookup, SecurityService securities, PriceService prices,
                              SuggestedPriceService suggestedPrices, PriceRefreshService refresh, FtClient ft) {
        this.refresh = refresh;
        this.ft = ft;
        this.lookup = lookup;
        this.securities = securities;
        this.prices = prices;
        this.suggestedPrices = suggestedPrices;
    }

    @GetMapping("/search")
    @Operation(summary = "Search for securities",
            description = "Looks up securities (via Yahoo Finance) by name, partial name, symbol, ISIN, SEDOL or CUSIP. "
                    + "Returns zero or more matches (max 10).")
    public List<SecurityResult> search(@RequestParam("q") String q) {
        if (q.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a name or identifier to search for.");
        }
        if (q.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search text is too long.");
        }
        try {
            return lookup.search(q);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "The market data provider is unavailable. Please try again.");
        }
    }

    @GetMapping("/ft-search")
    @Operation(summary = "Search FT.com",
            description = "Looks up securities at FT.com by name, ticker or ISIN: one result per listing, with the "
                    + "FT symbol that can be stored on a security to fetch its prices from FT. Results have no ISIN: "
                    + "see ft-isin.")
    public List<FtClient.Quote> ftSearch(@RequestParam("q") String q) {
        if (q.isBlank() || q.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a name or identifier to search for.");
        }
        try {
            return ft.search(q.trim());
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "FT.com is unavailable. Please try again.");
        }
    }

    public record FtIsin(String isin) {
    }

    @GetMapping("/ft-isin")
    @Operation(summary = "Get the ISIN of an FT.com result",
            description = "Read from FT's summary page of the instrument, so only for funds and ETFs (assetClass "
                    + "Funds or ETFs); the isin is null for anything else or when FT does not show it.")
    public FtIsin ftIsin(@RequestParam String symbol, @RequestParam String assetClass) {
        return new FtIsin(ft.isin(new FtClient.Quote(symbol, symbol, assetClass, null)).orElse(null));
    }

    @GetMapping
    @Operation(summary = "List securities", description = "All securities in the security table (the watchlist), by name.")
    public List<SecurityDto> list() {
        return securities.list();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a security")
    public SecurityDto get(@PathVariable long id) {
        return securities.get(id);
    }

    @GetMapping("/{id}/prices")
    @Operation(summary = "Get closing prices from Yahoo Finance",
            description = "Daily closing prices of a security, fetched live from Yahoo Finance (nothing is stored). "
                    + "Give either date (one day) or from and to (inclusive, at most 3660 days). Only days the market "
                    + "traded are returned, so a weekend or holiday gives an empty list. Prices are in the security's "
                    + "currency; a market quoted in pence is converted using the security's priceDivisor. The latest "
                    + "day's close is the last price while that market is still open.")
    public SecurityPricesDto closingPrices(
            @PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        if (date != null && (from != null || to != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give either date, or from and to, not both.");
        }
        if (date != null) {
            from = date;
            to = date;
        } else if (from == null || to == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give a date, or both from and to.");
        }
        try {
            return prices.closingPrices(id, from, to);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "The market data provider is unavailable. Please try again.");
        }
    }

    @GetMapping("/{id}/suggested-price")
    @Operation(summary = "Suggest a price for a trade",
            description = "The latest closing price on or before the date (default today), in the security's "
                    + "currency: from the price table if it has one for that date, otherwise fetched from Yahoo "
                    + "Finance (nothing is stored), otherwise the table's latest earlier price. 404 if there is none.")
    public SuggestedPriceDto suggestedPrice(
            @PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        securities.get(id);   // 404 if there is no such security
        return suggestedPrices.suggest(id, date == null ? LocalDate.now() : date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No price available."));
    }

    @PostMapping("/prices/refresh")
    @Operation(summary = "Get the latest prices of all securities",
            description = "Does what the daily 23:00 (London) schedule does, now: for every security and each price "
                    + "source, fetches the prices from the day after the latest stored one up to today (from the earliest "
                    + "holding date if there are none). Returns the number of prices stored and of securities that failed.")
    public PriceRefreshService.Result refreshPrices() {
        return refresh.refreshAll();
    }

    @PostMapping("/prices/refresh-history")
    @Operation(summary = "Refresh the historical prices of all securities",
            description = "For every security and each price source, fetches the prices again from the date of the "
                    + "security's earliest holding up to today, correcting any stored price that differs (a security "
                    + "never held is skipped). Returns the number of prices stored and of securities that failed.")
    public PriceRefreshService.Result refreshPriceHistory() {
        return refresh.refreshAllHistory();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a security",
            description = "Fails with 409 if any identifier already belongs to another security.")
    public SecurityDto create(Authentication auth, @Valid @RequestBody SecurityRequest request) {
        return securities.create(request, auth.getName());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a security", description = "Replaces the security's fields and identifiers.")
    public SecurityDto update(@PathVariable long id, @Valid @RequestBody SecurityRequest request) {
        return securities.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a security",
            description = "Fails with 409 if holdings or transactions reference the security.")
    public void delete(@PathVariable long id) {
        securities.delete(id);
    }
}
