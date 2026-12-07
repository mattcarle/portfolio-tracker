package org.example.portfoliotracker.securities;

import java.util.regex.Pattern;

/**
 * Identifier kinds stored in the identifier table. {@link #detect} recognises ISIN / CUSIP / SEDOL strings,
 * including their check digits; TICKER, FT (the symbol at FT.com) and OTHER are never detected, only stored.
 */
public enum IdentifierType {
    ISIN, CUSIP, SEDOL, TICKER, FT, OTHER;

    private static final Pattern ISIN_RE = Pattern.compile("[A-Z]{2}[A-Z0-9]{9}[0-9]");
    private static final Pattern CUSIP_RE = Pattern.compile("[A-Z0-9*@#]{8}[0-9]");
    private static final Pattern SEDOL_RE = Pattern.compile("[0-9BCDFGHJKLMNPQRSTVWXYZ]{6}[0-9]");

    /** @return the identifier type the (upper-cased) text is a valid instance of, or null. */
    public static IdentifierType detect(String s) {
        if (s == null) return null;
        if (ISIN_RE.matcher(s).matches() && validIsin(s)) return ISIN;
        if (SEDOL_RE.matcher(s).matches() && validSedol(s)) return SEDOL;
        if (CUSIP_RE.matcher(s).matches() && validCusip(s)) return CUSIP;
        return null;
    }

    private static int value(char c) {
        return switch (c) {
            case '*' -> 36;
            case '@' -> 37;
            case '#' -> 38;
            default -> Character.digit(c, 36);
        };
    }

    private static boolean validIsin(String s) {
        StringBuilder digits = new StringBuilder();
        for (char c : s.toCharArray()) digits.append(Character.digit(c, 36));
        int sum = 0;
        boolean dbl = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (dbl) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            sum += d;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    private static boolean validCusip(String s) {
        int sum = 0;
        for (int i = 0; i < 8; i++) {
            int v = value(s.charAt(i));
            if (i % 2 == 1) v *= 2;
            sum += v / 10 + v % 10;
        }
        return (10 - sum % 10) % 10 == s.charAt(8) - '0';
    }

    private static boolean validSedol(String s) {
        int[] w = {1, 3, 1, 7, 3, 9};
        int sum = 0;
        for (int i = 0; i < 6; i++) sum += w[i] * Character.digit(s.charAt(i), 36);
        return (10 - sum % 10) % 10 == s.charAt(6) - '0';
    }
}
