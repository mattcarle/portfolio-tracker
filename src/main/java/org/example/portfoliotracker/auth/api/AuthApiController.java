package org.example.portfoliotracker.auth.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.example.portfoliotracker.auth.AccountService;
import org.example.portfoliotracker.auth.SetupService;
import org.example.portfoliotracker.auth.api.Dtos.ApiMessage;
import org.example.portfoliotracker.auth.api.Dtos.ForgotPasswordRequest;
import org.example.portfoliotracker.auth.api.Dtos.RegisterRequest;
import org.example.portfoliotracker.auth.api.Dtos.ResetPasswordRequest;
import org.example.portfoliotracker.auth.api.Dtos.SessionStatus;
import org.example.portfoliotracker.auth.api.Dtos.SetupRequest;
import org.example.portfoliotracker.auth.api.Dtos.TokenValidity;
import org.example.portfoliotracker.auth.api.Dtos.UserInfo;
import org.example.portfoliotracker.auth.api.Dtos.VerifyRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public authentication endpoints. Login and logout (POST /api/auth/login, /api/auth/logout)
 * are handled by Spring Security itself - see SecurityConfig.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication")
public class AuthApiController {

    private final SetupService setup;
    private final AccountService accounts;

    public AuthApiController(SetupService setup, AccountService accounts) {
        this.setup = setup;
        this.accounts = accounts;
    }

    @GetMapping("/status")
    @Operation(summary = "Is first-run setup pending, and who is logged in?")
    public SessionStatus status(Authentication authentication) {
        UserInfo user = authentication != null ? UserInfo.from(authentication) : null;
        return new SessionStatus(setup.isSetupRequired(), user);
    }

    @PostMapping("/setup")
    @Operation(summary = "First run only: set the password of the 'admin' account")
    public ResponseEntity<ApiMessage> setup(@Valid @RequestBody SetupRequest request) {
        if (!setup.isSetupRequired()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiMessage("Setup has already been completed"));
        }
        setup.createAdmin(request.password());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiMessage("Admin account created"));
    }

    @PostMapping("/register")
    @Operation(summary = "Register a standard user; a verification link is emailed")
    public ResponseEntity<ApiMessage> register(@Valid @RequestBody RegisterRequest request) {
        accounts.register(request.email(), request.password());
        // Same response whether or not the address already had an account.
        return ResponseEntity.accepted().body(new ApiMessage(
                "If that address can be registered, we've sent a verification link to it."));
    }

    @PostMapping("/verify")
    @Operation(summary = "Verify an email address using the token from the emailed link")
    public ResponseEntity<ApiMessage> verify(@Valid @RequestBody VerifyRequest request) {
        if (!accounts.verifyEmail(request.token())) {
            return ResponseEntity.badRequest().body(new ApiMessage("This verification link is invalid or has expired."));
        }
        return ResponseEntity.ok(new ApiMessage("Your account is now active."));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Email a password reset link, or 404 'No user found'")
    public ResponseEntity<ApiMessage> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        if (!accounts.requestPasswordReset(request.email())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiMessage("No user found"));
        }
        return ResponseEntity.ok(new ApiMessage("We've sent a password reset link to " + request.email().trim() + "."));
    }

    @GetMapping("/reset-password/validate")
    @Operation(summary = "Check whether a password reset token is still usable")
    public TokenValidity validateResetToken(@RequestParam String token) {
        return new TokenValidity(accounts.isResetTokenValid(token));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password using the token from the emailed link")
    public ResponseEntity<ApiMessage> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        if (!accounts.resetPassword(request.token(), request.password())) {
            return ResponseEntity.badRequest().body(new ApiMessage("This password reset link is invalid or has expired."));
        }
        return ResponseEntity.ok(new ApiMessage("Your password has been updated."));
    }
}
