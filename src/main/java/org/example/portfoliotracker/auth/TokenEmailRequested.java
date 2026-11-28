package org.example.portfoliotracker.auth;

/** Published inside a transaction; the email is only sent if that transaction commits. */
public record TokenEmailRequested(String to, TokenType type, String rawToken) {

    @Override
    public String toString() {
        return "TokenEmailRequested[type=" + type + "]"; // never print the token
    }
}
