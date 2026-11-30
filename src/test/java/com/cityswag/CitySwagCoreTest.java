package com.cityswag;

import com.cityswag.model.*;
import com.cityswag.nexo.NexoPackExporter;
import com.cityswag.recipe.DyeRecipeCalculator;
import com.cityswag.studio.PaletteUtil;
import com.cityswag.studio.PlayerSkinCache;
import com.cityswag.web.WebPreviewServer;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class CitySwagCoreTest {

    @Test
    void uvRegionCanvasMappingAndMirroring() {
        UvRegion front = GarmentSlot.CHESTPLATE.getRegions().getFirst();
        assertEquals("FRONT", front.label());

        int[] uv = front.canvasToUv(front.canvasX(), front.canvasY());
        assertNotNull(uv);
        assertEquals(front.uvX(), uv[0]);
        assertEquals(front.uvY(), uv[1]);

        int mirrored = front.mirrorUvX(front.uvX());
        assertEquals(front.uvX() + front.uvWidth() - 1, mirrored);
    }

    @Test
    void proportionalDyeApportionmentSumsToExactBudget() {
        int[] pixels = new int[ClothingDesign.PIXEL_COUNT];
        // 60% crimson (120 px), 25% off-white (50 px), 15% black (30 px) -> 200 painted pixels
        for (int i = 0; i < 120; i++) pixels[i] = 0xFFB02E26;
        for (int i = 120; i < 170; i++) pixels[i] = 0xFFF9FFFE;
        for (int i = 170; i < 200; i++) pixels[i] = 0xFF1D1D21;

        Map<Material, Integer> recipe = DyeRecipeCalculator.calculate(pixels, 8, 0.05);
        int sum = recipe.values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(8, sum);
        assertEquals(5, recipe.get(Material.RED_DYE));
        assertEquals(2, recipe.get(Material.WHITE_DYE));
        assertEquals(1, recipe.get(Material.BLACK_DYE));

        // 12-color stress test: still sums strictly to 8
        int[] manyColors = new int[ClothingDesign.PIXEL_COUNT];
        for (int i = 0; i < 120; i++) {
            manyColors[i] = 0xFF000000 | PaletteUtil.SWATCHES.get(i % 12).rgb();
        }
        Map<Material, Integer> multiRecipe = DyeRecipeCalculator.calculate(manyColors, 8, 0.05);
        assertEquals(8, multiRecipe.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void qualityTiersAndInfusionScaling() {
        assertEquals(QualityTier.RUINED, QualityTier.fromScore(0));
        assertEquals(QualityTier.ROUGH, QualityTier.fromScore(49));
        assertEquals(QualityTier.STANDARD, QualityTier.fromScore(50));
        assertEquals(QualityTier.REFINED, QualityTier.fromScore(80));
        assertEquals(QualityTier.PRIME, QualityTier.fromScore(95));

        InfusionDefinition gill = new InfusionDefinition(
                "gill_weave", "Gill Weave", true, "icefish", Material.PRISMARINE_CRYSTALS,
                1, InfusionEffect.OXYGEN_EFFICIENCY, 0.06, 0.15, "-%value%% air loss");
        assertEquals(0.0, gill.potencyForQuality(0), 1e-6);
        assertEquals(0.06, gill.potencyForQuality(1), 1e-6);
        assertEquals(0.15, gill.potencyForQuality(100), 1e-6);

        InfusionDefinition cargo = new InfusionDefinition(
                "cargo", "Cargo Rigging", false, "", Material.LEATHER,
                4, InfusionEffect.DEEP_POCKETS, 3.0, 9.0, "%slots% slots");
        assertEquals(0, cargo.pocketSlotsForQuality(0));
        assertEquals(3, cargo.pocketSlotsForQuality(1));
        assertEquals(9, cargo.pocketSlotsForQuality(100));
    }

    @Test
    void designCoverageImmutabilityAndPngExport() throws Exception {
        int[] hoodie = GarmentTemplate.HOODIE.generatePixels();
        ClothingDesign design = new ClothingDesign(
                "cs_test01", "Midnight Hoodie", "CitySwag", "Season 1",
                UUID.randomUUID(), "Tester", GarmentSlot.CHESTPLATE,
                0x2E3440, 25, 0, 0, DesignStatus.APPROVED, false, 0, 0,
                hoodie, 1000L, 1000L
        );

        assertTrue(design.computeUvCoverage() > 0.90);
        assertFalse(design.isLocked());

        // Once 1 copy is minted, pixels and edition cap lock permanently
        design.setMintedCount(1);
        assertTrue(design.isLocked());
        int originalPixel = design.getPixel(20, 20);
        design.setPixel(20, 20, 0xFFFF00FF);
        assertEquals(originalPixel, design.getPixel(20, 20));
        design.setMaxEditions(999);
        assertEquals(25, design.getMaxEditions());

        byte[] pngBytes = NexoPackExporter.renderToPngBytes(design.getPixels());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
        assertNotNull(img);
        assertEquals(64, img.getWidth());
        assertEquals(32, img.getHeight());
    }

    @Test
    void factoryOrientationRotation() {
        FactoryMachine.BlockKey center = new FactoryMachine.BlockKey("world", 10, 64, 20);
        FactoryMachine north = new FactoryMachine(center, UUID.randomUUID(), BlockFace.NORTH, 90, 8, "", 0, "", 0, null);
        assertEquals(new FactoryMachine.BlockKey("world", 9, 64, 20), north.inputBarrelKey());
        assertEquals(new FactoryMachine.BlockKey("world", 11, 64, 20), north.outputBarrelKey());

        FactoryMachine east = new FactoryMachine(center, UUID.randomUUID(), BlockFace.EAST, 90, 8, "", 0, "", 0, null);
        assertEquals(new FactoryMachine.BlockKey("world", 10, 64, 19), east.inputBarrelKey());
        assertEquals(new FactoryMachine.BlockKey("world", 10, 64, 21), east.outputBarrelKey());
    }

    @Test
    void allPresetTemplatesArePaintedAndApportionToEightDyes() {
        assertTrue(GarmentTemplate.values().length >= 12);
        for (GarmentTemplate template : GarmentTemplate.values()) {
            assertFalse(template.name().startsWith("BLANK_"), "Blank template should not exist: " + template.name());
            int[] pixels = template.generatePixels();
            ClothingDesign design = new ClothingDesign(
                    "cs_" + template.name().toLowerCase(),
                    template.getDisplayName(),
                    "TestBrand",
                    "Core",
                    UUID.randomUUID(),
                    "Tester",
                    template.getSlot(),
                    0xFFFFFF,
                    0, 0, 0,
                    DesignStatus.DRAFT,
                    false, 0, 0,
                    pixels,
                    1000L, 1000L
            );
            assertTrue(design.computeUvCoverage() >= 0.25,
                    "Preset " + template.name() + " has unexpectedly low UV coverage: " + design.computeUvCoverage());
            if (template.getSlot() == GarmentSlot.HELMET) {
                // Ensure hat presets keep the player's face (rows 3-7 -> uvY 11..15) transparent
                assertEquals(0, design.getPixel(11, 11), "Hat preset " + template.name() + " should not cover eyes");
                assertEquals(0, design.getPixel(11, 14), "Hat preset " + template.name() + " should not cover mouth");
            }
            Map<Material, Integer> dyes = DyeRecipeCalculator.calculate(pixels, 8, 0.05);
            assertEquals(8, dyes.values().stream().mapToInt(Integer::intValue).sum(),
                    "Preset " + template.name() + " must apportion to exactly 8 dyes");
        }
    }

    @Test
    void playerSkinNormalizationAndOverlayCompositing() {
        // Legacy 64x32 skin should mirror right arm/leg into left arm/leg slots
        BufferedImage legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        legacy.setRGB(44, 20, 0xFF336699); // Right arm front
        legacy.setRGB(4, 20, 0xFF996633);  // Right leg front
        int[] normalized = PlayerSkinCache.extractNormalized64x64(legacy);
        assertEquals(64 * 64, normalized.length);
        assertEquals(0xFF336699, normalized[52 * 64 + 36]); // Left arm front mirrored
        assertEquals(0xFF996633, normalized[52 * 64 + 20]); // Left leg front mirrored

        // 64x64 modern skin: opaque overlay pixel overrides base, transparent overlay falls back to base
        BufferedImage modern = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        modern.setRGB(8, 8, 0xFFE0B892);   // Head base
        modern.setRGB(40, 8, 0xFF112233);  // Head hat overlay (opaque)
        modern.setRGB(9, 8, 0xFFE0B892);   // Head base (next pixel)
        modern.setRGB(41, 8, 0x00000000);  // Head hat overlay (transparent)
        int[] modernPx = PlayerSkinCache.extractNormalized64x64(modern);
        assertEquals(0xFF112233, PlayerSkinCache.sampleComposite(modernPx, 8, 8, 40, 8));
        assertEquals(0xFFE0B892, PlayerSkinCache.sampleComposite(modernPx, 9, 8, 41, 8));
    }

    @Test
    void testFitPreviewPackZipContainsMcmetaAndEquipmentAssets() throws Exception {
        ClothingDesign hoodie = new ClothingDesign(
                "cs_zip01", "Zip Hoodie", "Brand", "Col",
                UUID.randomUUID(), "Tester", GarmentSlot.CHESTPLATE,
                0x2E3440, 0, 0, 0, DesignStatus.DRAFT, false, 0, 0,
                GarmentTemplate.HOODIE.generatePixels(), 1000L, 1000L
        );
        ClothingDesign jeans = new ClothingDesign(
                "cs_zip02", "Zip Jeans", "Brand", "Col",
                UUID.randomUUID(), "Tester", GarmentSlot.LEGGINGS,
                0x3B5998, 0, 0, 0, DesignStatus.DRAFT, false, 0, 0,
                GarmentTemplate.JEANS.generatePixels(), 1000L, 1000L
        );
        Map<GarmentSlot, ClothingDesign> outfit = new EnumMap<>(GarmentSlot.class);
        outfit.put(GarmentSlot.CHESTPLATE, hoodie);
        outfit.put(GarmentSlot.LEGGINGS, jeans);

        byte[] zipBytes = WebPreviewServer.buildPreviewPackZip("cityswag", "abc123def456", outfit);
        assertTrue(zipBytes.length > 200);

        Set<String> entries = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                entries.add(e.getName());
            }
        }
        assertTrue(entries.contains("pack.mcmeta"));
        assertTrue(entries.contains("assets/cityswag/textures/entity/equipment/humanoid/testfit_abc123def456_chestplate.png"));
        assertTrue(entries.contains("assets/cityswag/equipment/testfit_abc123def456_chestplate.json"));
        assertTrue(entries.contains("assets/cityswag/textures/entity/equipment/humanoid_leggings/testfit_abc123def456_leggings.png"));
        assertTrue(entries.contains("assets/cityswag/equipment/testfit_abc123def456_leggings.json"));
    }
}
