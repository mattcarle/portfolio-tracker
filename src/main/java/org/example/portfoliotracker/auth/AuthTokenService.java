package org.example.portfoliotracker.auth;

import org.example.portfoliotracker.user.AppUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Issues and validates single-use tokens. The raw token is only ever sent to the user;
 * the database holds a SHA-256 hash, so a database leak does not expose usable links.
 */
@Service
public class AuthTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthTokenRepository tokens;

    public AuthTokenService(AuthTokenRepository tokens) {
        this.tokens = tokens;
    }

    /** Creates a new token for the user (discarding any unused earlier one of the same type). */
    @Transactional
    public String issue(AppUser user, TokenType type, Duration ttl) {
        tokens.deleteUnused(user.getId(), type);

        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        tokens.save(new AuthToken(user, hash(raw), type, OffsetDateTime.now().plus(ttl)));
        return raw;
    }

    /** Returns the token if it exists, has the right type, is unused and has not expired. */
    @Transactional(readOnly = true)
    public Optional<AuthToken> findValid(String raw, TokenType type) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return tokens.findByHashAndType(hash(raw), type)
                .filter(t -> t.getUsedAt() == null && t.getExpiresAt().isAfter(OffsetDateTime.now()));
    }

    static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
