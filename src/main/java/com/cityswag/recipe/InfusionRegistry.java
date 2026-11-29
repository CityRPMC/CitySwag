package com.cityswag.recipe;

import com.cityswag.CitySwagPlugin;
import com.cityswag.hook.NexoHook;
import com.cityswag.model.InfusionDefinition;
import com.cityswag.model.InfusionEffect;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.*;

/**
 * Loads functional garment infusions from infusions.yml without overwriting server edits.
 */
public class InfusionRegistry {
    private final CitySwagPlugin plugin;
    private final Map<String, InfusionDefinition> definitions = new LinkedHashMap<>();

    public InfusionRegistry(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        definitions.clear();
        File file = new File(plugin.getDataFolder(), "infusions.yml");
        if (!file.exists()) {
            plugin.saveResource("infusions.yml", false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("infusions");
        if (root == null) return;

        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) continue;
            try {
                String name = sec.getString("name", NexoHook.formatId(key));
                String source = sec.getString("source", "vanilla").toLowerCase(Locale.ROOT);
                boolean isNexo = source.equals("nexo");
                String itemStr = sec.getString("item", "PAPER");
                String fallbackStr = sec.getString("fallback-vanilla", isNexo ? "PRISMARINE_CRYSTALS" : itemStr);
                Material fallbackMat = Material.matchMaterial(fallbackStr);
                if (!isNexo) {
                    fallbackMat = Material.matchMaterial(itemStr);
                }
                if (fallbackMat == null) fallbackMat = Material.PAPER;

                int amount = Math.max(1, sec.getInt("amount", 1));
                InfusionEffect effect = InfusionEffect.valueOf(sec.getString("effect", "STRIDE_SPEED").toUpperCase(Locale.ROOT));
                double minVal = sec.getDouble("min-value", 0.05);
                double maxVal = sec.getDouble("max-value", 0.15);
                String unit = sec.getString("unit", "+%value%%");

                String id = key.toLowerCase(Locale.ROOT);
                definitions.put(id, new InfusionDefinition(
                        id,
                        name,
                        isNexo,
                        isNexo ? NexoHook.normalize(itemStr) : "",
                        fallbackMat,
                        amount,
                        effect,
                        minVal,
                        maxVal,
                        unit
                ));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping invalid infusion 'infusions." + key + "': " + e.getMessage());
            }
        }
        plugin.getLogger().info("Loaded " + definitions.size() + " functional garment infusions.");
    }

    public Collection<InfusionDefinition> getAll() {
        return Collections.unmodifiableCollection(definitions.values());
    }

    public InfusionDefinition get(String id) {
        return id == null ? null : definitions.get(id.toLowerCase(Locale.ROOT));
    }

    public List<InfusionDefinition> resolveList(List<String> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        List<InfusionDefinition> out = new ArrayList<>(ids.size());
        for (String id : ids) {
            InfusionDefinition def = get(id);
            if (def != null) out.add(def);
        }
        return out;
    }

    /**
     * Returns true if this infusion currently expects its Nexo item (rather than vanilla fallback).
     */
    public boolean usesActiveNexoItem(InfusionDefinition def) {
        if (!def.nexoSource()) return false;
        NexoHook hook = plugin.getNexoHook();
        return hook != null && hook.exists(def.nexoItemId());
    }

    public String ingredientLabel(InfusionDefinition def) {
        if (usesActiveNexoItem(def)) {
            return plugin.getNexoHook().resolveDisplayName(def.nexoItemId(), def.fallbackMaterial());
        }
        return NexoHook.formatMaterial(def.fallbackMaterial());
    }
}
