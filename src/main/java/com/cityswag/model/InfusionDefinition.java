package com.cityswag.model;

import org.bukkit.Material;

/**
 * Immutable definition loaded from infusions.yml.
 */
public record InfusionDefinition(
        String id,
        String name,
        boolean nexoSource,
        String nexoItemId,
        Material fallbackMaterial,
        int amount,
        InfusionEffect effect,
        double minValue,
        double maxValue,
        String unitTemplate
) {
    /**
     * Scales potency linearly from quality 1..100; quality 0 (Ruined) yields 0.
     */
    public double potencyForQuality(int quality) {
        int clamped = Math.max(0, Math.min(100, quality));
        if (clamped == 0) return 0.0;
        double t = (clamped - 1) / 99.0;
        return minValue + t * (maxValue - minValue);
    }

    /**
     * Resolves Cargo Deep Pockets slot count (always 3, 6, or 9 for valid chest inventory rows, or 3..9).
     */
    public int pocketSlotsForQuality(int quality) {
        double raw = potencyForQuality(quality);
        if (raw <= 0.0) return 0;
        return Math.max(1, Math.min(9, (int) Math.round(raw)));
    }

    public String formatLine(double effectivePotency) {
        if (effect == InfusionEffect.DEEP_POCKETS) {
            int slots = Math.max(1, Math.min(9, (int) Math.round(effectivePotency)));
            return name + ": " + unitTemplate.replace("%slots%", String.valueOf(slots));
        }
        String pct = String.valueOf((int) Math.round(effectivePotency * 100.0));
        String raw = String.format("%.2f", effectivePotency);
        return name + ": " + unitTemplate
                .replace("%value%", pct)
                .replace("%raw%", raw);
    }
}
