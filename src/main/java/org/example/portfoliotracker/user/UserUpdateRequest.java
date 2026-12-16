package org.example.portfoliotracker.user;

import jakarta.validation.constraints.NotNull;

/** What an administrator can change about a user: whether the account is active, and its role. */
public record UserUpdateRequest(@NotNull Boolean active, @NotNull Role role) {
}
