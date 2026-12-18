package cn.liu.pets.util;

import java.math.BigDecimal;

/** Small formatting helpers shared by Chinese in-game views. */
public final class Text {
    private Text() {}

    public static String progressBar(int filled, int total) {
        int safeFilled = Math.max(0, Math.min(total, filled));
        return (safeFilled > 0 ? "§a" + "▰".repeat(safeFilled) : "")
                + (safeFilled < total ? "§8" + "▰".repeat(total - safeFilled) : "");
    }

    /** Shows whole numbers without a trailing {@code .0} while preserving real fractions. */
    public static String number(double value) {
        if (!Double.isFinite(value)) return Double.toString(value);
        if (value == Math.rint(value)) return Long.toString((long) value);
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
