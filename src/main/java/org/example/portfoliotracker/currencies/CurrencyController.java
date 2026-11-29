package org.example.portfoliotracker.currencies;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/currencies")
@Tag(name = "Currencies")
public class CurrencyController {

    private final CurrencyRepository currencies;

    public CurrencyController(CurrencyRepository currencies) {
        this.currencies = currencies;
    }

    @GetMapping
    @Operation(summary = "List currencies",
            description = "ISO 4217 currencies usable for cash, by code. Excludes fund codes and codes with no "
                    + "minor units (precious metals, SDR, the test and no-currency codes).")
    @Transactional(readOnly = true)
    public List<CurrencyDto> list() {
        return currencies.findByFundFalseAndMinorUnitsNotNullOrderByCode().stream().map(CurrencyDto::from).toList();
    }
}
