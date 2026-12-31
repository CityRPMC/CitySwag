package com.cityswag.jewelry;

import com.cityswag.designs.Garment;
import com.cityswag.hooks.NexoHook;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.utils.Configuration;
import lombok.Getter;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.text.DecimalFormat;
import java.util.*;

/**
 * Gemstone setting / watch movement / lens upgrade for Phase 6 Custom Jewelry (1 setting per piece).
 */
@Getter
public final class Gemstone {

    private static final DecimalFormat ONE_DEC = new DecimalFormat("0.#");

    public enum GemEffectType {
        LUCK,
        OUTFIT_CARE,
        STEADY_HANDS,
        WATCH_PRECISION,
        GLARE_SHIELD
    }

    private final String id;
    private final String name;
    private final Material icon;
    private final GemEffectType type;
    private final Set<Garment> allowedSlots;
    private final List<NexoHook.IngredientSpec> ingredients;
    private final EnumMap<QualityTier, Double> valueByTier;
    private final String descriptionTemplate;

    public Gemstone(
            String id,
            String name,
            Material icon,
            GemEffectType type,
            Set<Garment> allowedSlots,
            List<NexoHook.IngredientSpec> ingredients,
            EnumMap<QualityTier, Double> valueByTier,
            String descriptionTemplate
    ) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.name = name;
        this.icon = icon;
        this.type = type;
        this.allowedSlots = EnumSet.copyOf(allowedSlots);
        this.ingredients = List.copyOf(ingredients);
        this.valueByTier = new EnumMap<>(valueByTier);
        this.descriptionTemplate = descriptionTemplate;
    }

    public boolean supports(Garment slot) {
        return slot != null && allowedSlots.contains(slot);
    }

    public double effectValue(QualityTier tier) {
        return valueByTier.getOrDefault(tier == null ? QualityTier.STANDARD : tier, 0.0);
    }

    public String describeForTier(QualityTier tier) {
        double val = effectValue(tier);
        return descriptionTemplate
                .replace("%value%", ONE_DEC.format(val))
                .replace("%pct%", ONE_DEC.format(val * 100.0));
    }

    public String badgeLine(QualityTier tier) {
        return "<light_purple>- " + name + " <gray>(" + describeForTier(tier) + ")";
    }

    public static Map<String, Gemstone> loadAll() {
        LinkedHashMap<String, Gemstone> map = new LinkedHashMap<>();
        if (Configuration.getJewelry() == null) return map;
        ConfigurationSection root = Configuration.getJewelry().getConfigurationSection("gemstones");
        if (root == null) return map;

        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;

            String name = sec.getString("name", key);
            Material icon = Material.matchMaterial(sec.getString("icon", "EMERALD").toUpperCase(Locale.ROOT));
            if (icon == null) icon = Material.EMERALD;

            GemEffectType type;
            try {
                type = GemEffectType.valueOf(sec.getString("type", "LUCK").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                continue;
            }

            Set<Garment> allowed = EnumSet.noneOf(Garment.class);
            for (String s : sec.getStringList("allowed-slots")) {
                Garment g = Garment.fromId(s);
                if (g != null && g.isJewelry()) allowed.add(g);
            }
            if (allowed.isEmpty()) {
                allowed.addAll(Garment.jewelryValues());
            }

            List<NexoHook.IngredientSpec> ingredients = NexoHook.parseList(sec.getStringList("ingredients"));
            EnumMap<QualityTier, Double> valMap = new EnumMap<>(QualityTier.class);
            for (QualityTier tier : QualityTier.values()) {
                valMap.put(tier, sec.getDouble("value-by-tier." + tier.name(), 0.0));
            }
            String desc = sec.getString("description", name);
            map.put(key.toLowerCase(Locale.ROOT),
                    new Gemstone(key, name, icon, type, allowed, ingredients, valMap, desc));
        }
        return map;
    }
}
