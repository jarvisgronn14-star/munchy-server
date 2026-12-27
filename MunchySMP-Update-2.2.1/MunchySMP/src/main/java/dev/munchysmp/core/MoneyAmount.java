package dev.munchysmp.core;

import java.math.BigDecimal;
import java.util.Locale;

public final class MoneyAmount {
    private MoneyAmount() {}

    public static double parse(String input) {
        if (input == null || input.isBlank()) return -1;
        String value = input.trim().replace(",", "").replace("$", "").toLowerCase(Locale.ROOT);
        BigDecimal multiplier = BigDecimal.ONE;
        char last = value.charAt(value.length() - 1);
        switch (last) {
            case 'k' -> { multiplier = BigDecimal.valueOf(1_000L); value = value.substring(0, value.length() - 1); }
            case 'm' -> { multiplier = BigDecimal.valueOf(1_000_000L); value = value.substring(0, value.length() - 1); }
            case 'b' -> { multiplier = BigDecimal.valueOf(1_000_000_000L); value = value.substring(0, value.length() - 1); }
            case 't' -> { multiplier = BigDecimal.valueOf(1_000_000_000_000L); value = value.substring(0, value.length() - 1); }
            default -> { }
        }
        try {
            double amount = new BigDecimal(value).multiply(multiplier).doubleValue();
            return Double.isFinite(amount) ? amount : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }
}
