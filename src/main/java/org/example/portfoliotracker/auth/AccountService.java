package org.example.portfoliotracker.auth;

import org.example.portfoliotracker.config.AppProperties;
import org.example.portfoliotracker.portfolios.PortfolioService;
import org.example.portfoliotracker.user.AppUser;
import org.example.portfoliotracker.user.AppUserRepository;
import org.example.portfoliotracker.user.Role;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;

/** Self-service account flows: register, verify email, forgot / reset password. */
@Service
public class AccountService {

    private final AppUserRepository users;
    private final AuthTokenService tokens;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;
    private final AppProperties props;
    private final PortfolioService portfolios;

    public AccountService(AppUserRepository users, AuthTokenService tokens, PasswordEncoder encoder,
                          ApplicationEventPublisher events, AppProperties props, PortfolioService portfolios) {
        this.portfolios = portfolios;
        this.users = users;
        this.tokens = tokens;
        this.encoder = encoder;
        this.events = events;
        this.props = props;
    }

    /**
     * Registers an inactive standard user and emails a verification link. The caller shows the same
     * message whether or not the address was already registered, so this does not reveal which
     * addresses have accounts.
     */
    @Transactional
    public void register(String email, String rawPassword) {
        String address = normalize(email);
        Optional<AppUser> existing = users.findByUsername(address);

        if (existing.isPresent()) {
            AppUser user = existing.get();
            // Re-send the link for a still-unverified account. The stored password is NOT replaced,
            // otherwise a third party could choose the password for someone else's pending account.
            if (!user.isActive() && user.getRole() == Role.USER) {
                sendVerification(user);
            }
            return;
        }

        AppUser user = users.saveAndFlush(
                new AppUser(address, address, null, null, encoder.encode(rawPassword), Role.USER, false));
        portfolios.createRoot(user.getId());
        sendVerification(user);
    }

    /** Activates the account the token was issued for. Returns false if the token is invalid or expired. */
    @Transactional
    public boolean verifyEmail(String rawToken) {
        Optional<AuthToken> token = tokens.findValid(rawToken, TokenType.EMAIL_VERIFICATION);
        if (token.isEmpty()) {
            return false;
        }
        token.get().getUser().setActive(true);
        token.get().setUsedAt(OffsetDateTime.now());
        return true;
    }

    /** Emails a reset link. Returns false if no user has that email address. */
    @Transactional
    public boolean requestPasswordReset(String email) {
        Optional<AppUser> user = users.findByEmail(normalize(email));
        if (user.isEmpty()) {
            return false;
        }
        String raw = tokens.issue(user.get(), TokenType.PASSWORD_RESET, props.auth().resetTokenTtl());
        events.publishEvent(new TokenEmailRequested(user.get().getEmail(), TokenType.PASSWORD_RESET, raw));
        return true;
    }

    @Transactional(readOnly = true)
    public boolean isResetTokenValid(String rawToken) {
        return tokens.findValid(rawToken, TokenType.PASSWORD_RESET).isPresent();
    }

    @Transactional
    public boolean resetPassword(String rawToken, String newPassword) {
        Optional<AuthToken> token = tokens.findValid(rawToken, TokenType.PASSWORD_RESET);
        if (token.isEmpty()) {
            return false;
        }
        AppUser user = token.get().getUser();
        user.setPasswordHash(encoder.encode(newPassword));
        token.get().setUsedAt(OffsetDateTime.now());
        return true;
    }

    private void sendVerification(AppUser user) {
        String raw = tokens.issue(user, TokenType.EMAIL_VERIFICATION, props.auth().verificationTokenTtl());
        events.publishEvent(new TokenEmailRequested(user.getEmail(), TokenType.EMAIL_VERIFICATION, raw));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
