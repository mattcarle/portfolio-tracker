package org.example.portfoliotracker.securities;

/** One matching security. Identifier fields that Yahoo Finance does not supply are null. */
public record SecurityResult(String name, Identifiers identifiers, String type, String exchange,
                             String currency) {

    public record Identifiers(String symbol, String isin, String sedol, String cusip) {
    }
}
