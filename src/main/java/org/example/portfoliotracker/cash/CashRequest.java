package org.example.portfoliotracker.cash;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A cash movement: positive amount deposits, negative amount withdraws. The description, settlement date and
 * reference are optional. The type is optional: only INTEREST can be given (a positive amount that is recorded as
 * interest rather than as a deposit).
 */
public record CashRequest(
        @NotNull Long portfolioId,
        @NotNull LocalDate date,
        @NotNull @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String currency,
        @Size(max = 500) String description,
        LocalDate settlementDate,
        @Size(max = 100) String reference,
        @Pattern(regexp = "INTEREST", message = "must be INTEREST") String type) {

    public CashRequest(Long portfolioId, LocalDate date, BigDecimal amount, String currency, String description,
                       LocalDate settlementDate, String reference) {
        this(portfolioId, date, amount, currency, description, settlementDate, reference, null);
    }
}
