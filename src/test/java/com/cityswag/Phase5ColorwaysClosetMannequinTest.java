package com.cityswag;

import com.cityswag.closet.ClosetOutfit;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.mannequin.Mannequin;
import com.cityswag.painting.ColorwayShifter;
import com.cityswag.painting.Painting;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class Phase5ColorwaysClosetMannequinTest {

    @Test
    void primaryRampColorwayShiftsDominantColorWhilePreservingShadingAndWhiteLogo() {
        int[] px = new int[Painting.WIDTH * Painting.HEIGHT];
        Garment.Panel front = Garment.SHIRT.panels.getFirst();

        int darkRed = 0xFF7A1414;
        int midRed = 0xFFC92A2A;
        int lightRed = 0xFFEF6B6B;
        int whiteLogo = 0xFFFAFAFA;
        int goldZipper = 0xFFE9C46A;

        // Paint shaded red body + crisp white logo + gold zipper
        for (int ty = 0; ty < front.h(); ty++) {
            for (int tx = 0; tx < front.w(); tx++) {
                int color;
                if (ty == 2 && tx >= 2 && tx <= 5) {
                    color = whiteLogo;
                } else if (tx == 4 && ty >= 4) {
                    color = goldZipper;
                } else if (ty < 4) {
                    color = lightRed;
                } else if (ty < 8) {
                    color = midRed;
                } else {
                    color = darkRed;
                }
                px[(front.v() + ty) * Painting.WIDTH + (front.u() + tx)] = color;
            }
        }

        Painting original = new Painting(Garment.SHIRT, px);
        int targetNavy = 0x1D3557;
        Painting navyVariant = ColorwayShifter.createColorway(original, targetNavy, true);

        // Original is untouched
        assertEquals(midRed, original.getRaw(front.u(), front.v() + 5));

        // White logo and gold zipper remain untouched in primary-ramp-only mode
        assertEquals(whiteLogo, navyVariant.getRaw(front.u() + 3, front.v() + 2));
        assertEquals(goldZipper, navyVariant.getRaw(front.u() + 4, front.v() + 6));

        // Shaded body pixels shifted from red-dominant to blue-dominant while keeping light > mid > dark shading
        int shiftedLight = navyVariant.getRaw(front.u() + 1, front.v() + 1);
        int shiftedMid = navyVariant.getRaw(front.u() + 1, front.v() + 5);
        int shiftedDark = navyVariant.getRaw(front.u() + 1, front.v() + 10);

        assertTrue((shiftedMid & 0xFF) > ((shiftedMid >> 16) & 0xFF), "Shifted body should now be blue-dominant");
        float lLight = ColorwayShifter.rgbToHsl((shiftedLight >> 16) & 255, (shiftedLight >> 8) & 255, shiftedLight & 255)[2];
        float lMid = ColorwayShifter.rgbToHsl((shiftedMid >> 16) & 255, (shiftedMid >> 8) & 255, shiftedMid & 255)[2];
        float lDark = ColorwayShifter.rgbToHsl((shiftedDark >> 16) & 255, (shiftedDark >> 8) & 255, shiftedDark & 255)[2];
        assertTrue(lLight > lMid && lMid > lDark, "Pixel shading gradient must stay intact");
    }

    @Test
    void neutralBaseTemplateTintsCleanlyIntoChromaticColorway() {
        Painting whiteTee = new Painting(Preset.defaultFor(Garment.SHIRT));
        Painting forestTee = ColorwayShifter.createColorway(whiteTee, 0x2D6A4F, true);
        int dom = forestTee.dominantRgb();
        int g = (dom >> 8) & 0xFF;
        int r = (dom >> 16) & 0xFF;
        assertTrue(g > r, "Neutral white tee shifted to Forest Green should become green-dominant");
        assertEquals(whiteTee.uvCoverage(), forestTee.uvCoverage(), 1e-6, "Transparency mask must stay identical");
    }

    @Test
    void closetOutfitSlotMappingAndTenSlotPhase6Readiness() {
        ClosetOutfit outfit = new ClosetOutfit(UUID.randomUUID(), 0, "", null, 1234L);
        assertEquals("Outfit 1", outfit.getName());
        assertTrue(outfit.isEmpty());
        assertEquals(0, outfit.pieceCount());
        assertEquals(10, outfit.cloneContents().length);

        assertEquals(EquipmentSlot.HEAD, ClosetOutfit.indexToArmorSlot(ClosetOutfit.armorSlotToIndex(EquipmentSlot.HEAD)));
        assertEquals(EquipmentSlot.CHEST, ClosetOutfit.indexToArmorSlot(ClosetOutfit.armorSlotToIndex(EquipmentSlot.CHEST)));
        assertEquals(EquipmentSlot.LEGS, ClosetOutfit.indexToArmorSlot(ClosetOutfit.armorSlotToIndex(EquipmentSlot.LEGS)));
        assertEquals(EquipmentSlot.FEET, ClosetOutfit.indexToArmorSlot(ClosetOutfit.armorSlotToIndex(EquipmentSlot.FEET)));
    }

    @Test
    void mannequinPoseCycleAndCorporateFlag() {
        Mannequin m = new Mannequin(
                UUID.randomUUID(), "world", 10, -4, 165.5, 64.0, -55.5,
                UUID.randomUUID(), "Artist", 42L, "VogueCorp", "Window 1",
                Mannequin.PosePreset.CLASSIC, System.currentTimeMillis()
        );
        assertTrue(m.isCorporate());
        assertEquals(new Mannequin.ChunkKey("world", 10, -4), m.chunkKey());
        assertEquals(Mannequin.PosePreset.HANDS_ON_HIPS, m.getPose().next());
        assertEquals(Mannequin.PosePreset.CLASSIC,
                m.getPose().next().next().next().next());
    }
}
