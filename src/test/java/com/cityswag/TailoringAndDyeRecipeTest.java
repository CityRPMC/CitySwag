package com.cityswag;

import com.cityswag.api.EffectBridge;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.hooks.NexoHook;
import com.cityswag.painting.Painting;
import com.cityswag.tailoring.DyePalette;
import com.cityswag.tailoring.Infusion;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TailoringAndDyeRecipeTest {

    @Test
    void perceptualNearestDyeMatchesPrimarySwatches() {
        assertEquals(Material.RED_DYE, DyePalette.nearestDye(0xC92A2A));
        assertEquals(Material.BLACK_DYE, DyePalette.nearestDye(0x141418));
        assertEquals(Material.WHITE_DYE, DyePalette.nearestDye(0xFAFAFA));
        assertEquals(Material.YELLOW_DYE, DyePalette.nearestDye(0xFACC15));
        assertEquals(Material.BLUE_DYE, DyePalette.nearestDye(0x2B3A9E));
        assertEquals(Material.CYAN_DYE, DyePalette.nearestDye(0x159895));
        assertEquals(Material.BROWN_DYE, DyePalette.nearestDye(0x7C4D2B));
        assertEquals(Material.PINK_DYE, DyePalette.nearestDye(0xF48FB1));
    }

    @Test
    void dyeRecipeSumsToExactSlotBudgetAcrossAllPresets() {
        for (Preset preset : Preset.values()) {
            Painting p = new Painting(preset);
            int budget = switch (preset.garment()) {
                case HAT, BOOTS, BACK -> 4;
                case PANTS -> 6;
                case SHIRT -> 8;
                default -> 3;
            };
            LinkedHashMap<Material, Integer> recipe = DyePalette.computeRecipe(
                    preset.garment(), p.rawPixels(), budget, 0.05);
            int sum = recipe.values().stream().mapToInt(Integer::intValue).sum();
            assertEquals(budget, sum, "Dye count mismatch for preset " + preset.name());
        }
    }

    @Test
    void fivePercentAccentLogoReceivesGuaranteedDye() {
        int[] px = new int[Painting.WIDTH * Painting.HEIGHT];
        // Shirt FRONT panel is 8x12 = 96 texels at u=20, v=20; BACK is 8x12 = 96 texels at u=32, v=20 (total 192 texels)
        // Paint 180 texels jet black (93.75%) and 12 texels crimson red (6.25% >= 5% accent threshold)
        int painted = 0;
        for (Garment.Panel panel : List.of(Garment.SHIRT.panels.get(0), Garment.SHIRT.panels.get(1))) {
            for (int dy = 0; dy < panel.h(); dy++) {
                for (int dx = 0; dx < panel.w(); dx++) {
                    int color = (painted < 12) ? 0xFFB82824 : 0xFF1A1A1E;
                    px[(panel.v() + dy) * Painting.WIDTH + (panel.u() + dx)] = color;
                    painted++;
                }
            }
        }

        LinkedHashMap<Material, Integer> recipe = DyePalette.computeRecipe(Garment.SHIRT, px, 8, 0.05);
        assertEquals(8, recipe.values().stream().mapToInt(Integer::intValue).sum());
        assertEquals(7, recipe.getOrDefault(Material.BLACK_DYE, 0));
        assertEquals(1, recipe.getOrDefault(Material.RED_DYE, 0));
    }

    @Test
    void pixelsOutsideGarmentUvPanelsDoNotSkewDyeRecipe() {
        int[] px = new int[Painting.WIDTH * Painting.HEIGHT];
        // Paint Shirt FRONT white (96 texels)
        Garment.Panel front = Garment.SHIRT.panels.getFirst();
        for (int dy = 0; dy < front.h(); dy++) {
            for (int dx = 0; dx < front.w(); dx++) {
                px[(front.v() + dy) * Painting.WIDTH + (front.u() + dx)] = 0xFFFFFFFF;
            }
        }
        // Fill unused top-left corner (0..7, 0..7) with bright lime — outside SHIRT UV panels
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                px[y * Painting.WIDTH + x] = 0xFF80C71F;
            }
        }

        LinkedHashMap<Material, Integer> recipe = DyePalette.computeRecipe(Garment.SHIRT, px, 8, 0.05);
        assertEquals(8, recipe.get(Material.WHITE_DYE));
        assertFalse(recipe.containsKey(Material.LIME_DYE));
    }

    @Test
    void hybridVanillaAndNexoIngredientParsingAndMerging() {
        NexoHook.IngredientSpec vanilla = NexoHook.IngredientSpec.parse("RABBIT_HIDE:5", 1);
        assertNotNull(vanilla);
        assertEquals(Material.RABBIT_HIDE, vanilla.vanillaMaterial());
        assertNull(vanilla.nexoId());
        assertEquals(5, vanilla.amount());

        NexoHook.IngredientSpec nexoDefault = NexoHook.IngredientSpec.parse("nexo:cotton_bolt", 3);
        assertNotNull(nexoDefault);
        assertNull(nexoDefault.vanillaMaterial());
        assertEquals("cotton_bolt", nexoDefault.nexoId());
        assertEquals(3, nexoDefault.amount());

        NexoHook.IngredientSpec nexoExplicit = NexoHook.IngredientSpec.parse("nexo:kevlar_sheet:2", 1);
        assertNotNull(nexoExplicit);
        assertEquals("kevlar_sheet", nexoExplicit.nexoId());
        assertEquals(2, nexoExplicit.amount());

        List<NexoHook.IngredientSpec> merged = NexoHook.mergeSpecs(List.of(
                NexoHook.IngredientSpec.parse("STRING:4", 1),
                NexoHook.IngredientSpec.parse("LEATHER:6", 1),
                NexoHook.IngredientSpec.parse("STRING:2", 1),
                NexoHook.IngredientSpec.parse("nexo:cotton_bolt:3", 1),
                NexoHook.IngredientSpec.parse("nexo:cotton_bolt:2", 1)
        ));
        assertEquals(3, merged.size());
        assertEquals(6, merged.get(0).amount()); // STRING 4+2
        assertEquals(6, merged.get(1).amount()); // LEATHER 6
        assertEquals(5, merged.get(2).amount()); // nexo:cotton_bolt 3+2
    }

    @Test
    void qualityTierAndTailorSessionSelectionRules() {
        assertEquals(QualityTier.STANDARD, QualityTier.fromScore(45));
        assertEquals(QualityTier.REFINED, QualityTier.fromScore(72));
        assertEquals(QualityTier.PRIME, QualityTier.fromScore(95));

        Design design = new Design("shirt_test1234", "Street Hoodie", Garment.SHIRT,
                UUID.randomUUID(), "Tester", "Independent", 0L, "Core",
                0, 0, false, 0, 0x222222, System.currentTimeMillis(), 0L, null);
        TailorSession session = new TailorSession(design);
        assertEquals(QualityTier.STANDARD, session.getTier());
        session.cycleTier();
        assertEquals(QualityTier.REFINED, session.getTier());
        session.cycleTier();
        assertEquals(QualityTier.PRIME, session.getTier());
        session.cycleTier();
        assertEquals(QualityTier.STANDARD, session.getTier());

        assertTrue(session.toggleInfusion("cargo_pockets", 2));
        assertTrue(session.toggleInfusion("kevlar_padding", 2));
        assertEquals(List.of("cargo_pockets", "kevlar_padding"), session.getSelectedInfusions());
        // Adding a 3rd infusion when max=2 rotates out the oldest selection cleanly
        assertTrue(session.toggleInfusion("thermal_weave", 2));
        assertEquals(List.of("kevlar_padding", "thermal_weave"), session.getSelectedInfusions());
        // Clicking an active infusion removes it
        assertFalse(session.toggleInfusion("kevlar_padding", 2));
        assertEquals(List.of("thermal_weave"), session.getSelectedInfusions());
    }

    @Test
    void filteredMaskUpgradeAndEffectBridgeActiveFitContract() {
        EnumMap<QualityTier, Integer> slots = new EnumMap<>(QualityTier.class);
        EnumMap<QualityTier, Double> values = new EnumMap<>(QualityTier.class);
        values.put(QualityTier.STANDARD, 0.25);
        values.put(QualityTier.REFINED, 0.45);
        values.put(QualityTier.PRIME, 0.65);

        Infusion mask = new Infusion(
                "filtered_mask", "Filtered Mask", Material.CHARCOAL,
                Infusion.EffectType.MASK_FILTER, EnumSet.of(Garment.HAT),
                NexoHook.parseList(List.of("PAPER:3", "CHARCOAL:2", "STRING:2")),
                slots, values, "-%pct%% Airborne Illness & Fume Risk"
        );
        assertTrue(mask.supports(Garment.HAT));
        assertFalse(mask.supports(Garment.SHIRT));
        assertEquals(0.25, mask.effectValue(QualityTier.STANDARD), 1e-6);
        assertEquals(0.45, mask.effectValue(QualityTier.REFINED), 1e-6);
        assertEquals(0.65, mask.effectValue(QualityTier.PRIME), 1e-6);
        assertTrue(mask.badgeLine(QualityTier.PRIME, 0).contains("-65% Air & Fume Risk"));

        EffectBridge bridge = new EffectBridge(null);
        EffectBridge.ActiveFit empty = bridge.getActiveFit(UUID.randomUUID());
        assertEquals(0.0, empty.projectileBonus(), 1e-6);
        assertEquals(0.0, empty.impactBonus(), 1e-6);
        assertEquals(0.0, empty.maskFilterReduction(), 1e-6);
        assertFalse(empty.smokeBlindImmune());
    }
}
