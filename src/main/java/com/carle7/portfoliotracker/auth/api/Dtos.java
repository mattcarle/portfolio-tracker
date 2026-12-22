package com.carle7.portfoliotracker.auth.api;

import com.carle7.portfoliotracker.user.Role;
import org.springframework.security.core.Authentication;

import java.util.Map;

/** Response bodies for the authentication API. */
public final class Dtos {

    private Dtos() {
    }

    public record ApiMessage(String message) {
    }

    public record ValidationError(String message, Map<String, String> fieldErrors) {
    }

    /** {@code username} is the local user name (the email address for everyone but the old bootstrap account); {@code firstName} may be null. */
    public record UserInfo(String username, String firstName, Role role) {
        public static UserInfo from(Authentication auth, String firstName) {
            boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            return new UserInfo(auth.getName(), firstName, admin ? Role.ADMIN : Role.USER);
        }
    }

    /** What the SPA needs on load: who (if anyone) is logged in. */
    public record SessionStatus(UserInfo user) {
    }
}
