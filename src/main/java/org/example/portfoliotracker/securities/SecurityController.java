package org.example.portfoliotracker.securities;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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

    public SecurityController(SecurityLookupService lookup) {
        this.lookup = lookup;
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
}
