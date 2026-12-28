package com.olziedev.cityswag.utils;

import lombok.Getter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class Configuration {

    @Getter
    private static FileConfiguration config;
    @Getter
    private static FileConfiguration guis;

    public static void load(JavaPlugin plugin) {
        config = load(plugin, "config.yml");
        guis = load(plugin, "guis.yml");
    }

    private static FileConfiguration load(JavaPlugin plugin, String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) plugin.saveResource(name, false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        // Keys missing from an older file fall back to the ones shipped in the jar.
        yaml.setDefaults(YamlConfiguration.loadConfiguration(
                new InputStreamReader(plugin.getResource(name), StandardCharsets.UTF_8)));
        return yaml;
    }
}
