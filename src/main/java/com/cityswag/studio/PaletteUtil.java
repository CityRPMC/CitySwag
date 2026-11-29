package com.cityswag.studio;

import java.util.List;

/**
 * Fashion color swatches and hex color utilities.
 */
public final class PaletteUtil {
    public record Swatch(String name, int rgb) {
        public String hex() {
            return String.format("#%06X", rgb & 0xFFFFFF);
        }
    }

    public static final List<Swatch> SWATCHES = List.of(
            new Swatch("Jet Black", 0x18181B),
            new Swatch("Charcoal", 0x33363F),
            new Swatch("Slate Gray", 0x64748B),
            new Swatch("Silver Mist", 0xCBD5E1),
            new Swatch("Off White", 0xF4F4F0),
            new Swatch("Pure White", 0xFFFFFF),

            new Swatch("Crimson", 0xB91C1C),
            new Swatch("Street Red", 0xEF4444),
            new Swatch("Coral", 0xFB7185),
            new Swatch("Blush Pink", 0xF9A8D4),
            new Swatch("Hot Magenta", 0xEC4899),
            new Swatch("Burgundy", 0x6B1D34),

            new Swatch("Burnt Orange", 0xC2410C),
            new Swatch("Tangerine", 0xF97316),
            new Swatch("Amber Gold", 0xF59E0B),
            new Swatch("Sun Yellow", 0xFACC15),
            new Swatch("Cream", 0xFEF3C7),
            new Swatch("Sandstone", 0xD6C29F),

            new Swatch("Forest Green", 0x166534),
            new Swatch("Emerald", 0x10B981),
            new Swatch("Mint", 0x6EE7B7),
            new Swatch("Olive Drab", 0x4D5D3B),
            new Swatch("Lime Neon", 0x84CC16),
            new Swatch("Teal", 0x0D9488),

            new Swatch("Midnight Navy", 0x1E293B),
            new Swatch("Royal Blue", 0x2563EB),
            new Swatch("Denim Blue", 0x3B5998),
            new Swatch("Sky Blue", 0x38BDF8),
            new Swatch("Ice Cyan", 0x67E8F9),
            new Swatch("Cobalt", 0x1D4ED8),

            new Swatch("Deep Plum", 0x4C1D95),
            new Swatch("Violet", 0x7C3AED),
            new Swatch("Lavender", 0xC4B5FD),
            new Swatch("Espresso", 0x3E2723),
            new Swatch("Tan Leather", 0xA06540),
            new Swatch("Mocha", 0x6D4C41)
    );

    private PaletteUtil() {
    }

    /**
     * Parses #RRGGBB or RRGGBB into a 24-bit int, or returns -1 if invalid.
     */
    public static int parseHex(String input) {
        if (input == null) return -1;
        String s = input.trim();
        if (s.startsWith("#")) s = s.substring(1);
        if (s.length() != 6) return -1;
        try {
            return Integer.parseInt(s, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String toHex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }
}
