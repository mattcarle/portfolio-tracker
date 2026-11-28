package org.example.portfoliotracker.securities;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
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

import java.util.List;

@RestController
@RequestMapping("/api/securities")
@Tag(name = "Securities")
public class SecurityController {

    private final SecurityLookupService lookup;
    private final SecurityService securities;

    public SecurityController(SecurityLookupService lookup, SecurityService securities) {
        this.lookup = lookup;
        this.securities = securities;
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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a security",
            description = "Fails with 409 if any identifier already belongs to another security.")
    public SecurityDto create(@Valid @RequestBody SecurityRequest request) {
        return securities.create(request);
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
