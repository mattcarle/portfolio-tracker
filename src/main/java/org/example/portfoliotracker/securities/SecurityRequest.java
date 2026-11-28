package org.example.portfoliotracker.securities;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.portfoliotracker.securities.SecurityResult.Identifiers;

/** Body for creating or replacing a security. {@code active} defaults to true when omitted. */
public record SecurityRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull SecurityType type,
        @Pattern(regexp = "[A-Za-z]{3}", message = "must be a 3-letter currency code") String currency,
        @Size(max = 50) String exchange,
        Boolean active,
        @NotNull @Valid Identifiers identifiers) {
}
