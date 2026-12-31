package com.cityswag.tailoring;

import com.cityswag.designs.Garment;
import com.cityswag.hooks.NexoHook;
import com.cityswag.utils.Configuration;
import lombok.Getter;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.text.DecimalFormat;
import java.util.*;

/**
 * Functional textile lining / pocket upgrade defined in infusions.yml, scaling with QualityTier.
 */
@Getter
public final class Infusion {

    private static final DecimalFormat ONE_DEC = new DecimalFormat("0.#");

    public enum EffectType {
        POCKETS,
        ARMOR,
        SPEED,
        FALL_REDUCTION,
        THERMAL_REDUCTION,
        HYDRO,
        MASK_FILTER
    }

    private final String id;
    private final String name;
    private final Material icon;
    private final EffectType type;
    private final Set<Garment> allowedSlots;
    private final List<NexoHook.IngredientSpec> ingredients;
    private final EnumMap<QualityTier, Integer> slotsByTier;
    private final EnumMap<QualityTier, Double> valueByTier;
    private final String descriptionTemplate;

    public Infusion(
            String id,
            String name,
            Material icon,
            EffectType type,
            Set<Garment> allowedSlots,
            List<NexoHook.IngredientSpec> ingredients,
            EnumMap<QualityTier, Integer> slotsByTier,
            EnumMap<QualityTier, Double> valueByTier,
            String descriptionTemplate
    ) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.name = name;
        this.icon = icon;
        this.type = type;
        this.allowedSlots = EnumSet.copyOf(allowedSlots);
        this.ingredients = List.copyOf(ingredients);
        this.slotsByTier = new EnumMap<>(slotsByTier);
        this.valueByTier = new EnumMap<>(valueByTier);
        this.descriptionTemplate = descriptionTemplate;
    }

    public boolean supports(Garment slot) {
        return slot != null && allowedSlots.contains(slot);
    }

    public int pocketSlots(QualityTier tier) {
        return slotsByTier.getOrDefault(tier == null ? QualityTier.STANDARD : tier, 3);
    }

    public double effectValue(QualityTier tier) {
        return valueByTier.getOrDefault(tier == null ? QualityTier.STANDARD : tier, 0.0);
    }

    public String describeForTier(QualityTier tier) {
        int slots = pocketSlots(tier);
        double val = effectValue(tier);
        return descriptionTemplate
                .replace("%slots%", String.valueOf(slots))
                .replace("%value%", ONE_DEC.format(val))
                .replace("%pct%", ONE_DEC.format(val * 100.0));
    }

    public String badgeLine(QualityTier tier, int usedPocketItems) {
        if (type == EffectType.POCKETS) {
            int cap = pocketSlots(tier);
            return "<aqua>- " + name + " <gray>(" + usedPocketItems + "/" + cap + ")";
        }
        double val = effectValue(tier);
        String detail = switch (type) {
            case ARMOR -> "+" + ONE_DEC.format(val) + " Armor";
            case SPEED -> "+" + ONE_DEC.format(val * 100.0) + "% Speed";
            case FALL_REDUCTION -> "-" + ONE_DEC.format(val * 100.0) + "% Fall Dmg";
            case THERMAL_REDUCTION -> "-" + ONE_DEC.format(val * 100.0) + "% Fire/Freeze";
            case HYDRO -> "+" + ONE_DEC.format(val * 100.0) + "% Swim & Air";
            case MASK_FILTER -> "-" + ONE_DEC.format(val * 100.0) + "% Air & Fume Risk";
            default -> "";
        };
        return "<aqua>- " + name + " <gray>(" + detail + ")";
    }

    /** Loads all configured infusions from infusions.yml in declaration order. */
    public static Map<String, Infusion> loadAll() {
        LinkedHashMap<String, Infusion> map = new LinkedHashMap<>();
        if (Configuration.getInfusions() == null) return map;
        ConfigurationSection root = Configuration.getInfusions().getConfigurationSection("infusions");
        if (root == null) return map;

        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;

            String name = sec.getString("name", key);
            Material icon = Material.matchMaterial(sec.getString("icon", "BOOK").toUpperCase(Locale.ROOT));
            if (icon == null) icon = Material.BOOK;

            EffectType type;
            try {
                type = EffectType.valueOf(sec.getString("type", "ARMOR").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                continue;
            }

            Set<Garment> allowed = EnumSet.noneOf(Garment.class);
            for (String s : sec.getStringList("allowed-slots")) {
                Garment g = Garment.fromId(s);
                if (g != null && g.isClothing()) allowed.add(g);
            }
            if (allowed.isEmpty()) allowed.addAll(Garment.clothingValues());

            List<NexoHook.IngredientSpec> ingredients = NexoHook.parseList(sec.getStringList("ingredients"));

            EnumMap<QualityTier, Integer> slotsMap = new EnumMap<>(QualityTier.class);
            EnumMap<QualityTier, Double> valMap = new EnumMap<>(QualityTier.class);
            for (QualityTier tier : QualityTier.values()) {
                slotsMap.put(tier, Math.clamp(sec.getInt("slots-by-tier." + tier.name(), 3), 1, 9));
                valMap.put(tier, sec.getDouble("value-by-tier." + tier.name(), 0.0));
            }

            String desc = sec.getString("description", name);
            Infusion inf = new Infusion(key, name, icon, type, allowed, ingredients, slotsMap, valMap, desc);
            map.put(inf.getId(), inf);
        }
        return map;
    }
}
