package com.cityswag.tailoring;

import com.cityswag.hooks.NexoHook;
import com.cityswag.utils.Configuration;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The three 1-click ingredient-driven Quality tiers (Standard / Refined / Prime).
 */
public enum QualityTier {
    STANDARD("Standard", "<white>", 45, 150, List.of("LEATHER")),
    REFINED("Refined", "<aqua>", 72, 300, List.of("RABBIT_HIDE", "WHITE_WOOL")),
    PRIME("Prime", "<gold>", 95, 500, List.of("PHANTOM_MEMBRANE", "TURTLE_SCUTE"));

    private final String defaultDisplay;
    private final String defaultColor;
    private final int defaultQuality;
    private final int defaultMaxHits;
    private final List<String> defaultFabrics;

    QualityTier(String defaultDisplay, String defaultColor, int defaultQuality, int defaultMaxHits, List<String> defaultFabrics) {
        this.defaultDisplay = defaultDisplay;
        this.defaultColor = defaultColor;
        this.defaultQuality = defaultQuality;
        this.defaultMaxHits = defaultMaxHits;
        this.defaultFabrics = defaultFabrics;
    }

    private ConfigurationSection section() {
        return Configuration.getTailoring() == null ? null
                : Configuration.getTailoring().getConfigurationSection("tiers." + name());
    }

    public String displayName() {
        ConfigurationSection s = section();
        return s != null ? s.getString("display", defaultDisplay) : defaultDisplay;
    }

    public String colorTag() {
        ConfigurationSection s = section();
        return s != null ? s.getString("color", defaultColor) : defaultColor;
    }

    public int qualityScore() {
        ConfigurationSection s = section();
        return s != null ? Math.clamp(s.getInt("quality", defaultQuality), 1, 100) : defaultQuality;
    }

    public int maxConditionHits() {
        ConfigurationSection s = section();
        return s != null ? Math.max(10, s.getInt("max-condition-hits", defaultMaxHits)) : defaultMaxHits;
    }

    public double fee() {
        ConfigurationSection s = section();
        return s != null ? Math.max(0.0, s.getDouble("fee", 0.0)) : 0.0;
    }

    public String badge(int actualScore) {
        return colorTag() + displayName() + " <dark_gray>(" + actualScore + ")";
    }

    /** Configured base fabric alternatives for this tier (each scaled to the garment slot's fabric count). */
    public List<NexoHook.IngredientSpec> fabricOptions(int slotFabricCount) {
        ConfigurationSection s = section();
        List<String> raw = (s != null && !s.getStringList("fabric-options").isEmpty())
                ? s.getStringList("fabric-options")
                : defaultFabrics;
        List<NexoHook.IngredientSpec> list = new ArrayList<>();
        for (String r : raw) {
            NexoHook.IngredientSpec spec = NexoHook.IngredientSpec.parse(r, slotFabricCount);
            if (spec != null) {
                list.add(spec.withAmount(slotFabricCount));
            }
        }
        if (list.isEmpty()) {
            list.add(new NexoHook.IngredientSpec(Material.LEATHER, null, Math.max(1, slotFabricCount)));
        }
        return list;
    }

    public List<NexoHook.IngredientSpec> extraIngredients() {
        ConfigurationSection s = section();
        if (s == null) return List.of();
        return NexoHook.parseList(s.getStringList("extra-ingredients"));
    }

    public QualityTier next() {
        QualityTier[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static QualityTier fromId(String id) {
        if (id == null) return STANDARD;
        for (QualityTier t : values()) {
            if (t.name().equalsIgnoreCase(id.trim())) return t;
        }
        return STANDARD;
    }

    public static QualityTier fromScore(int quality) {
        if (quality >= 85) return PRIME;
        if (quality >= 60) return REFINED;
        return STANDARD;
    }

    public String lowerId() {
        return name().toLowerCase(Locale.ROOT);
    }
}
