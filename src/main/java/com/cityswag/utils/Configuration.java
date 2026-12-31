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

    private Configuration() {}

    public static void load(JavaPlugin plugin) {
        config = loadFile(plugin, "config.yml");
        guis = loadFile(plugin, "guis.yml");
        tailoring = loadFile(plugin, "tailoring.yml");
        infusions = loadFile(plugin, "infusions.yml");
        factories = loadFile(plugin, "factories.yml");
    }

    private static FileConfiguration loadFile(JavaPlugin plugin, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        InputStream resource = plugin.getResource(name);
        if (resource != null) {
            yaml.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(resource, StandardCharsets.UTF_8)));
        }
        return yaml;
    }
}
