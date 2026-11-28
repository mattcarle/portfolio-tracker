package org.example.portfoliotracker.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.portfoliotracker.user.Role;
import org.springframework.security.core.Authentication;

import java.util.Map;

/** Request / response bodies for the authentication API. */
public final class Dtos {

    static final String EMAIL_REGEX = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    static final int MIN_PASSWORD = 10;
    static final int MAX_PASSWORD = 72; // BCrypt ignores anything beyond 72 bytes
    static final String PASSWORD_MESSAGE =
            "Password must be between " + MIN_PASSWORD + " and " + MAX_PASSWORD + " characters";

    private Dtos() {
    }

    public record SetupRequest(
            @NotBlank(message = "Password is required")
            @Size(min = MIN_PASSWORD, max = MAX_PASSWORD, message = PASSWORD_MESSAGE) String password) {
    }

    public record RegisterRequest(
            @NotBlank(message = "Email address is required")
            @Size(max = 254, message = "Email address is too long")
            @Pattern(regexp = EMAIL_REGEX, message = "User name must be a valid email address") String email,
            @NotBlank(message = "Password is required")
            @Size(min = MIN_PASSWORD, max = MAX_PASSWORD, message = PASSWORD_MESSAGE) String password) {
    }

    public record VerifyRequest(@NotBlank(message = "Token is required") String token) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email address is required")
            @Pattern(regexp = EMAIL_REGEX, message = "Please enter a valid email address") String email) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Token is required") String token,
            @NotBlank(message = "Password is required")
            @Size(min = MIN_PASSWORD, max = MAX_PASSWORD, message = PASSWORD_MESSAGE) String password) {
    }

    public record ApiMessage(String message) {
    }

    public record ValidationError(String message, Map<String, String> fieldErrors) {
    }

    public record TokenValidity(boolean valid) {
    }

    public record UserInfo(String username, Role role) {
        public static UserInfo from(Authentication auth) {
            boolean admin = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            return new UserInfo(auth.getName(), admin ? Role.ADMIN : Role.USER);
        }
    }

    /** What the SPA needs on load: whether first-run setup is pending, and who (if anyone) is logged in. */
    public record SessionStatus(boolean setupRequired, UserInfo user) {
    }
}
