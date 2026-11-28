package org.example.portfoliotracker.user;

import java.time.OffsetDateTime;

/** API view of a user. Deliberately omits the password hash. */
public record UserResponse(
        Long id,
        String username,
        String firstName,
        String lastName,
        String email,
        Role role,
        boolean active,
        OffsetDateTime createdAt) {

    static UserResponse from(AppUser u) {
        return new UserResponse(u.getId(), u.getUsername(), u.getFirstName(), u.getLastName(),
                u.getEmail(), u.getRole(), u.isActive(), u.getCreatedAt());
    }
}
