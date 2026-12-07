package org.example.portfoliotracker.securities;

import jakarta.validation.constraints.Size;

/**
 * One matching security. Identifier fields that Yahoo Finance does not supply are null.
 * {@code securityType} is {@code type} mapped to our own types; {@code watchlistId} is the id of the
 * matching row in the security table (any identifier matches), or null when not on the watchlist.
 * {@code currency} is the major currency; {@code priceDivisor} is 100 when the market quotes prices in its
 * minor unit (pence, cents) and 1 otherwise.
 */
public record SecurityResult(String name, Identifiers identifiers, String type, SecurityType securityType,
                             String exchange, String currency, int priceDivisor, Long watchlistId) {

    SecurityResult withWatchlistId(Long id) {
        return new SecurityResult(name, identifiers, type, securityType, exchange, currency, priceDivisor, id);
    }

    /** {@code ftSymbol} is the symbol at FT.com, used to fetch prices from there; optional. */
    public record Identifiers(@Size(max = 50) String symbol, @Size(max = 50) String isin,
                              @Size(max = 50) String sedol, @Size(max = 50) String cusip,
                              @Size(max = 50) String ftSymbol) {

        public Identifiers(String symbol, String isin, String sedol, String cusip) {
            this(symbol, isin, sedol, cusip, null);
        }
    }
}
