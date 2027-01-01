package com.cityswag;

import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.NexoHook;
import com.cityswag.tailoring.QualityTier;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FactoryAndMinetorioTest {

    @Test
    void minetorioAdvancedSparePartsSpecParsesAndMerges() {
        NexoHook.IngredientSpec setup = NexoHook.IngredientSpec.parse("minetorio:mt_advanced_spare_parts:2", 1);
        assertNotNull(setup);
        assertNull(setup.vanillaMaterial());
        assertNull(setup.nexoId());
        assertEquals("mt_advanced_spare_parts", setup.minetorioId());
        assertEquals(2, setup.amount());
        assertEquals("Advanced Spare Parts", setup.displayName());

        List<NexoHook.IngredientSpec> merged = NexoHook.mergeSpecs(List.of(
                NexoHook.IngredientSpec.parse("minetorio:mt_advanced_spare_parts:1", 1),
                NexoHook.IngredientSpec.parse("STRING:4", 1),
                NexoHook.IngredientSpec.parse("minetorio:mt_advanced_spare_parts:2", 1)
        ));
        assertEquals(2, merged.size());
        assertEquals(3, merged.get(0).amount());
        assertEquals(Material.STRING, merged.get(1).vanillaMaterial());
        assertEquals(4, merged.get(1).amount());
    }

    @Test
    void factoryLineMultiblockKeysDirectionAndUpgrades() {
        FactoryLine line = new FactoryLine(
                "fac12345", "world", 100, 64, 200, BlockFace.NORTH,
                UUID.randomUUID(), "Builder", 12L, "CityThreads",
                QualityTier.STANDARD, 0, List.of("cargo_pockets"),
                false, 0, 0, System.currentTimeMillis()
        );

        assertTrue(line.isCorporate());
        assertEquals(BlockFace.SOUTH, line.outputFace());
        List<FactoryLine.BlockKey> keys = line.allBlockKeys();
        assertEquals(3, keys.size());
        assertEquals(new FactoryLine.BlockKey("world", 100, 64, 199), keys.get(0)); // Input NORTH
        assertEquals(new FactoryLine.BlockKey("world", 100, 64, 200), keys.get(1)); // Center Loom
        assertEquals(new FactoryLine.BlockKey("world", 100, 64, 201), keys.get(2)); // Output SOUTH

        // Flip direction to WEST -> EAST
        line.setInputFace(BlockFace.WEST);
        assertEquals(BlockFace.EAST, line.outputFace());
        List<FactoryLine.BlockKey> ewKeys = line.allBlockKeys();
        assertEquals(new FactoryLine.BlockKey("world", 99, 64, 200), ewKeys.get(0));
        assertEquals(new FactoryLine.BlockKey("world", 101, 64, 200), ewKeys.get(2));

        // Toggle upgrades up to max 2
        line.toggleInfusion("kevlar_padding", 2);
        assertEquals("cargo_pockets,kevlar_padding", line.serializedInfusions());
        line.toggleInfusion("thermal_weave", 2);
        assertEquals(List.of("kevlar_padding", "thermal_weave"),
                FactoryLine.parseInfusionsCsv(line.serializedInfusions()));
    }

    @Test
    void factoriesConfigVanillaDefaultsAndPublicReleasePermissionsVerified() {
        YamlConfiguration factories = YamlConfiguration.loadConfiguration(
                Path.of("src/main/resources/factories.yml").toFile());
        assertEquals(List.of("REDSTONE_BLOCK:2", "PISTON:2"),
                factories.getStringList("setup-ingredients"));
        assertEquals(32, factories.getInt("maintenance.interval-items"));
        assertEquals(List.of("COPPER_INGOT:2", "STRING:4"),
                factories.getStringList("maintenance.ingredients"));
        assertEquals(20, factories.getInt("cycle-seconds.STANDARD"));
        assertEquals(30, factories.getInt("cycle-seconds.REFINED"));
        assertEquals(45, factories.getInt("cycle-seconds.PRIME"));
        assertEquals(2, factories.getInt("limits.max-per-player"));
        assertEquals(6, factories.getInt("limits.max-per-corp"));

        // Public release permissions: Nexo required, cityswag.use open to all players, design/artist gated to op/groups
        YamlConfiguration pluginYml = YamlConfiguration.loadConfiguration(
                Path.of("src/main/resources/plugin.yml").toFile());
        assertEquals(List.of("Nexo"), pluginYml.getStringList("depend"));
        assertTrue(pluginYml.getBoolean("permissions.cityswag.use.default"));
        assertEquals("op", pluginYml.getString("permissions.cityswag.design.default"));
        assertEquals("op", pluginYml.getString("permissions.cityswag.artist.default"));
    }
}
