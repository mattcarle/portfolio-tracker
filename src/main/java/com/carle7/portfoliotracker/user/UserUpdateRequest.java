package com.carle7.portfoliotracker.user;

import jakarta.validation.constraints.NotNull;

/** What an administrator can change about a user here: whether the account is active (the role comes from the identity provider). */
public record UserUpdateRequest(@NotNull Boolean active) {
}
