package org.example.portfoliotracker.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.example.portfoliotracker.currencies.Currency;
import org.example.portfoliotracker.currencies.CurrencyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

@RestController
@RequestMapping("/api/settings")
@Tag(name = "Settings")
@Transactional
public class SettingsController {

    public record ReferenceCurrency(@NotNull @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code")
                                    String referenceCurrency) {
    }

    private final AppUserRepository users;
    private final CurrencyRepository currencies;

    public SettingsController(AppUserRepository users, CurrencyRepository currencies) {
        this.users = users;
        this.currencies = currencies;
    }

    @GetMapping("/reference-currency")
    @Operation(summary = "Get the reference currency",
            description = "The currency the current user's totals across currencies are shown in (GBP until changed).")
    @Transactional(readOnly = true)
    public ReferenceCurrency get(Authentication auth) {
        return new ReferenceCurrency(user(auth).getReferenceCurrency());
    }

    @PutMapping("/reference-currency")
    @Operation(summary = "Set the reference currency",
            description = "Must be an ordinary currency (not a fund code, with minor units). The exchange rates to it are fetched "
                    + "by the next rate refresh.")
    public ReferenceCurrency set(Authentication auth, @Valid @RequestBody ReferenceCurrency request) {
        String code = request.referenceCurrency().toUpperCase(Locale.ROOT);
        Currency currency = currencies.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown currency: " + code + "."));
        if (currency.isFund() || currency.getMinorUnits() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, code + " cannot be used as the reference currency.");
        }
        AppUser user = user(auth);
        user.setReferenceCurrency(code);
        return new ReferenceCurrency(code);
    }

    private AppUser user(Authentication auth) {
        return users.findByUsername(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in."));
    }
}
