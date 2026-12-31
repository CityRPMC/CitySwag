package com.cityswag.utils;

import lombok.Getter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class Configuration {

    @Getter
    private static FileConfiguration config;
    @Getter
    private static FileConfiguration guis;
    @Getter
    private static FileConfiguration tailoring;
    @Getter
    private static FileConfiguration infusions;
    @Getter
    private static FileConfiguration factories;
    @Getter
    private static FileConfiguration mannequins;
    @Getter
    private static FileConfiguration jewelry;

    private Configuration() {}

    public static void load(JavaPlugin plugin) {
        config = loadFile(plugin, "config.yml");
        guis = loadFile(plugin, "guis.yml");
        tailoring = loadFile(plugin, "tailoring.yml");
        infusions = loadFile(plugin, "infusions.yml");
        factories = loadFile(plugin, "factories.yml");
        mannequins = loadFile(plugin, "mannequins.yml");
        jewelry = loadFile(plugin, "jewelry.yml");
    }

    private static FileConfiguration loadFile(JavaPlugin plugin, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        InputStream resource = plugin.getResource(name);
        if (resource != null) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(resource, StandardCharsets.UTF_8));
            yaml.setDefaults(defaults);
            // Auto-backfill newly added default keys (such as new upgrades or lang messages) without overwriting operator edits
            boolean added = false;
            if ("config.yml".equals(name)) {
                var defLang = defaults.getConfigurationSection("lang");
                if (defLang != null) {
                    for (String k : defLang.getKeys(false)) {
                        if (!yaml.contains("lang." + k, true)) {
                            yaml.set("lang." + k, defLang.get(k));
                            added = true;
                        }
                    }
                }
            } else if ("infusions.yml".equals(name)) {
                var defInf = defaults.getConfigurationSection("infusions");
                if (defInf != null) {
                    for (String k : defInf.getKeys(false)) {
                        if (!yaml.isConfigurationSection("infusions." + k)) {
                            yaml.createSection("infusions." + k, defInf.getConfigurationSection(k).getValues(true));
                            added = true;
                        }
                    }
                }
            }
            if (added) {
                try {
                    yaml.save(file);
                } catch (Exception ignored) {}
            }
        }
        return yaml;
    }
}
