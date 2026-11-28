package org.example.portfoliotracker.securities;

import java.util.Locale;

/** Matches ck_security_type in the database. */
public enum SecurityType {
    STOCK, FUND, ETF, BOND, OTHER;

    /** Maps a Yahoo Finance type description (e.g. "Equity", "Mutual Fund", "ETF") to a security type. */
    public static SecurityType fromYahoo(String yahooType) {
        if (yahooType == null) return OTHER;
        String t = yahooType.toLowerCase(Locale.ROOT);
        if (t.contains("etf")) return ETF;
        if (t.contains("equity") || t.contains("stock")) return STOCK;
        if (t.contains("fund")) return FUND;
        if (t.contains("bond")) return BOND;
        return OTHER;
    }
}
