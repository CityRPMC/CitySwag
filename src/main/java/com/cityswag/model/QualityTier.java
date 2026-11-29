package com.cityswag.model;

import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Matches CitySpices' 0-100 five-tier quality curve.
 */
public enum QualityTier {
    RUINED("Ruined", NamedTextColor.RED, 2.0),
    ROUGH("Rough", NamedTextColor.GRAY, 1.35),
    STANDARD("Standard", NamedTextColor.YELLOW, 1.0),
    REFINED("Refined", NamedTextColor.AQUA, 0.70),
    PRIME("Prime", NamedTextColor.LIGHT_PURPLE, 0.50);

    private final String label;
    private final NamedTextColor color;
    private final double wearRateMultiplier;

    QualityTier(String label, NamedTextColor color, double wearRateMultiplier) {
        this.label = label;
        this.color = color;
        this.wearRateMultiplier = wearRateMultiplier;
    }

    public String label() {
        return label;
    }

    public NamedTextColor color() {
        return color;
    }

    /**
     * Multiplier on condition wear speed (Prime wears down 2x slower than Standard).
     */
    public double wearRateMultiplier() {
        return wearRateMultiplier;
    }

    public static QualityTier fromScore(int score) {
        int clamped = Math.max(0, Math.min(100, score));
        if (clamped == 0) return RUINED;
        if (clamped < 50) return ROUGH;
        if (clamped < 80) return STANDARD;
        if (clamped < 95) return REFINED;
        return PRIME;
    }
}
