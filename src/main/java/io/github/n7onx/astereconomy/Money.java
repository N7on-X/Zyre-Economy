package io.github.n7onx.astereconomy;

import java.util.Locale;

/** Reads and writes amounts of money. */
final class Money {
    private static final String[] SUFFIXES = {"", "k", "M", "B", "T", "Q"};

    private Money() {}

    /**
     * Reads "1500", "1,500", "1.5k" or "2m".
     *
     * @return the amount rounded to cents, or -1 if it isn't a valid positive amount
     */
    static double parse(String text) {
        String value = text.toLowerCase(Locale.ROOT).replace(",", "").replace("$", "");
        double factor = 1;
        if (!value.isEmpty()) {
            int suffix = "kmbt".indexOf(value.charAt(value.length() - 1));
            if (suffix >= 0) {
                factor = Math.pow(1000, suffix + 1);
                value = value.substring(0, value.length() - 1);
            }
        }
        // Double.parseDouble also takes "NaN", "1e9" and "0x1p3".
        if (!value.matches("\\d{1,15}(\\.\\d{1,6})?|\\.\\d{1,6}")) return -1;
        double amount = Accounts.round(Double.parseDouble(value) * factor);
        return amount > 0 ? amount : -1;
    }

    static String full(double amount) {
        String text = String.format(Locale.US, "%,.2f", amount);
        return text.endsWith(".00") ? text.substring(0, text.length() - 3) : text;
    }

    static String compact(double amount) {
        int suffix = 0;
        while (amount >= 1000 && suffix < SUFFIXES.length - 1) {
            amount /= 1000;
            suffix++;
        }
        // Rounds down, so nobody looks richer than they are.
        String text = String.format(Locale.US, "%.2f", Math.floor(amount * 100) / 100).replaceAll("\\.?0+$", "");
        return (text.isEmpty() ? "0" : text) + SUFFIXES[suffix];
    }
}
