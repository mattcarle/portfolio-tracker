package org.example.portfoliotracker.securities;

/** An identifier that already exists in the database, and the security that owns it. */
public record IdentifierMatch(Long securityId, IdentifierType type, String value) {
}
