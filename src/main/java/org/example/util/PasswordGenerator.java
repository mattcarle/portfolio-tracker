package org.example.util;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Command-line secure password generator.
 *
 * Usage: java org.example.util.PasswordGenerator [-l length] [-n count]
 *        [--no-upper] [--no-lower] [--no-digits] [--no-symbols] [--no-ambiguous]
 */
public class PasswordGenerator {

    private static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
    private static final String DIGITS = "0123456789";
    private static final String SYMBOLS = "!@#$%^&*()-_=+[]{};:,.<>?/";
    private static final String AMBIGUOUS = "O0oIl1|";

    private static final SecureRandom RANDOM = new SecureRandom();

    public static void main(String[] args) {
        int length = 16;
        int count = 1;
        boolean upper = true, lower = true, digits = true, symbols = true, noAmbiguous = false;

        try {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "-l", "--length" -> length = Integer.parseInt(args[++i]);
                    case "-n", "--count" -> count = Integer.parseInt(args[++i]);
                    case "--no-upper" -> upper = false;
                    case "--no-lower" -> lower = false;
                    case "--no-digits" -> digits = false;
                    case "--no-symbols" -> symbols = false;
                    case "--no-ambiguous" -> noAmbiguous = true;
                    case "-h", "--help" -> {
                        printUsage();
                        return;
                    }
                    default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
                }
            }

            List<String> pools = new ArrayList<>();
            if (upper) pools.add(filter(UPPER, noAmbiguous));
            if (lower) pools.add(filter(LOWER, noAmbiguous));
            if (digits) pools.add(filter(DIGITS, noAmbiguous));
            if (symbols) pools.add(filter(SYMBOLS, noAmbiguous));

            if (pools.isEmpty()) {
                throw new IllegalArgumentException("At least one character set must be enabled.");
            }
            if (length < pools.size()) {
                throw new IllegalArgumentException("Length must be at least " + pools.size() + ".");
            }
            if (count < 1) {
                throw new IllegalArgumentException("Count must be at least 1.");
            }

            for (int i = 0; i < count; i++) {
                System.out.println(generate(length, pools));
            }
        } catch (ArrayIndexOutOfBoundsException e) {
            System.err.println("Error: missing value for option.");
            printUsage();
            System.exit(1);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            printUsage();
            System.exit(1);
        }
    }

    /** Generates a password containing at least one character from each pool. */
    static String generate(int length, List<String> pools) {
        StringBuilder all = new StringBuilder();
        pools.forEach(all::append);

        List<Character> chars = new ArrayList<>(length);
        for (String pool : pools) {
            chars.add(pool.charAt(RANDOM.nextInt(pool.length())));
        }
        while (chars.size() < length) {
            chars.add(all.charAt(RANDOM.nextInt(all.length())));
        }
        Collections.shuffle(chars, RANDOM);

        StringBuilder sb = new StringBuilder(length);
        chars.forEach(sb::append);
        return sb.toString();
    }

    private static String filter(String set, boolean noAmbiguous) {
        if (!noAmbiguous) return set;
        StringBuilder sb = new StringBuilder();
        for (char c : set.toCharArray()) {
            if (AMBIGUOUS.indexOf(c) < 0) sb.append(c);
        }
        return sb.toString();
    }

    private static void printUsage() {
        System.err.println("""
                Usage: java org.example.util.PasswordGenerator [options]
                  -l, --length N     Password length (default 16)
                  -n, --count N      Number of passwords to generate (default 1)
                  --no-upper         Exclude uppercase letters
                  --no-lower         Exclude lowercase letters
                  --no-digits        Exclude digits
                  --no-symbols       Exclude symbols
                  --no-ambiguous     Exclude look-alike characters (O 0 o I l 1 |)
                  -h, --help         Show this help""");
    }
}
