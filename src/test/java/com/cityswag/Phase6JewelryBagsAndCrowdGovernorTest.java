package com.cityswag;

import com.cityswag.api.EffectBridge;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.ResourcePack;
import com.cityswag.hooks.DiscordWebhook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.jewelry.AccessoryRiderRenderer;
import com.cityswag.jewelry.Gemstone;
import com.cityswag.painting.Painting;
import com.cityswag.painting.Sheets;
import com.cityswag.painting.SkinCache;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
import com.cityswag.web.TempPackServer;
import org.bukkit.Material;
import org.bukkit.util.Transformation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class Phase6JewelryBagsAndCrowdGovernorTest {

    @Test
    void sixteenBySixteenJewelryAndBagResourcePackExportAndRevert(@TempDir Path root) throws Exception {
        Painting chain = new Painting(Preset.CUBAN_CHAIN);
        Design design = new Design(
                "neck_gold99", "24K Cuban Link", Garment.NECK, UUID.randomUUID(), "Artist",
                "GoldHouse", 7L, "Royale", 0, 0, false, 0,
                chain.dominantRgb(), 1000L, 0L, null
        );

        ResourcePack pack = new ResourcePack(root);
        pack.write(design, chain.toTexture());

        Path pngPath = root.resolve("assets/cityswag/textures/item/neck_gold99.png");
        Path modelJson = root.resolve("assets/cityswag/models/item/neck_gold99.json");
        Path itemDefJson = root.resolve("assets/cityswag/items/neck_gold99.json");

        assertTrue(Files.exists(pngPath));
        assertTrue(Files.exists(modelJson));
        assertTrue(Files.exists(itemDefJson));

        BufferedImage writtenImg = ImageIO.read(pngPath.toFile());
        assertEquals(16, writtenImg.getWidth());
        assertEquals(16, writtenImg.getHeight());

        assertTrue(Files.readString(modelJson).contains("minecraft:item/generated"));
        assertTrue(Files.readString(modelJson).contains("cityswag:item/neck_gold99"));
        assertTrue(Files.readString(itemDefJson).contains("cityswag:item/neck_gold99"));

        int[] roundTrip = pack.readPixels(design);
        assertNotNull(roundTrip);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                assertEquals(chain.getRaw(x, y), roundTrip[y * 64 + x]);
            }
        }

        pack.revertToLeather(design);
        assertFalse(Files.exists(pngPath));
        assertNull(pack.readPixels(design));
        assertTrue(Files.readString(itemDefJson).contains("minecraft:item/gold_nugget"));
    }

    @Test
    void tempPackBundlesBothArmorEquipmentAnd16x16ExtrudedItemModels() throws Exception {
        Map<Garment, int[]> mixedOutfit = new EnumMap<>(Garment.class);
        mixedOutfit.put(Garment.SHIRT, Preset.HOODIE.createPixels());
        mixedOutfit.put(Garment.FACE, Preset.AVIATOR_SHADES.createPixels());
        mixedOutfit.put(Garment.BACK, Preset.defaultFor(Garment.BACK).createPixels());

        byte[] zipBytes = TempPackServer.buildTestFitZip("cafe1234", mixedOutfit);
        Set<String> entries = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                entries.add(e.getName());
            }
        }

        assertTrue(entries.contains("assets/cityswag/equipment/testfit_cafe1234_shirt.json"));
        assertTrue(entries.contains("assets/cityswag/textures/item/testfit_cafe1234_face.png"));
        assertTrue(entries.contains("assets/cityswag/models/item/testfit_cafe1234_face.json"));
        assertTrue(entries.contains("assets/cityswag/items/testfit_cafe1234_face.json"));
        assertTrue(entries.contains("assets/cityswag/textures/item/testfit_cafe1234_back.png"));
        assertTrue(entries.contains("assets/cityswag/items/testfit_cafe1234_back.json"));
    }

    @Test
    void accessoryLoadoutEnforcesMaxThreeVisible3dRidersAndPreservesCsvRoundTrip() {
        AccessoryLoadout loadout = new AccessoryLoadout(UUID.randomUUID());
        assertEquals(6, AccessoryLoadout.SLOTS.size());
        assertEquals(4, AccessoryLoadout.RIDER_ELIGIBLE.size());

        // Default 3D slots: BACK, NECK, FACE (3 slots)
        assertTrue(loadout.isVisible3d(Garment.BACK));
        assertTrue(loadout.isVisible3d(Garment.NECK));
        assertTrue(loadout.isVisible3d(Garment.FACE));
        assertFalse(loadout.isVisible3d(Garment.WRIST));

        // Toggling WRIST on with maxVisible=3 rotates one slot out so visible count never exceeds 3
        assertTrue(loadout.toggleVisible3d(Garment.WRIST, 3));
        assertTrue(loadout.isVisible3d(Garment.WRIST));
        assertEquals(3, loadout.getVisible3dSlots().size());

        // Non-3D slots (FINGER, PIN) can never be toggled into 3D riders
        assertFalse(loadout.toggleVisible3d(Garment.FINGER, 3));
        assertFalse(loadout.toggleVisible3d(Garment.PIN, 3));

        String csv = loadout.serializeVisibleCsv();
        AccessoryLoadout restored = new AccessoryLoadout(loadout.getPlayerUuid());
        restored.loadVisibleCsv(csv, 3);
        assertEquals(loadout.getVisible3dSlots(), restored.getVisible3dSlots());
    }

    @Test
    void crowdGovernorTightensRadiusAndQuantizesYawDeltasAccurately() {
        // Under 25 nearby players -> full 20m radius; 25+ nearby players -> 11m crowd radius
        assertEquals(20.0, AccessoryRiderRenderer.effectiveViewRadius(8, 20.0, 25, 11.0), 1e-6);
        assertEquals(20.0, AccessoryRiderRenderer.effectiveViewRadius(24, 20.0, 25, 11.0), 1e-6);
        assertEquals(11.0, AccessoryRiderRenderer.effectiveViewRadius(25, 20.0, 25, 11.0), 1e-6);
        assertEquals(11.0, AccessoryRiderRenderer.effectiveViewRadius(100, 20.0, 25, 11.0), 1e-6);

        // Micro-jitter (< 6 degrees) sends 0 packets; >= 6 degrees triggers 8-byte Rot packet across +/-180 wraparound
        assertFalse(AccessoryRiderRenderer.exceedsYawThreshold(178.0f, -179.0f, 6.0f)); // 3 deg across seam
        assertTrue(AccessoryRiderRenderer.exceedsYawThreshold(176.0f, -176.0f, 6.0f));  // 8 deg across seam
        assertEquals((byte) 0, AccessoryRiderRenderer.angleToPacketByte(0.0f));
        assertEquals((byte) 128, AccessoryRiderRenderer.angleToPacketByte(180.0f));

        // Verify 3D rider transforms shift chest/back offsets cleanly when chest armor or sneak is active
        Transformation neckBare = AccessoryRiderRenderer.computeSlotTransformation(Garment.NECK, false, false);
        Transformation neckOverShirt = AccessoryRiderRenderer.computeSlotTransformation(Garment.NECK, false, true);
        assertTrue(neckOverShirt.getTranslation().z() > neckBare.getTranslation().z(),
                "Neck chain must sit slightly further forward when wearing a shirt to prevent z-fighting");

        Transformation backStand = AccessoryRiderRenderer.computeSlotTransformation(Garment.BACK, false, true);
        Transformation backSneak = AccessoryRiderRenderer.computeSlotTransformation(Garment.BACK, true, true);
        assertNotEquals(backStand.getTranslation().z(), backSneak.getTranslation().z());
    }

    @Test
    void gemstoneSettingsBagCapacitiesAndStudioMapsWorkForAllNewSlots() throws Exception {
        assertEquals(6, GarmentItem.getBagCapacityForTier(QualityTier.STANDARD));
        assertEquals(9, GarmentItem.getBagCapacityForTier(QualityTier.REFINED));
        assertEquals(18, GarmentItem.getBagCapacityForTier(QualityTier.PRIME));

        assertEquals("Silver Alloy", GarmentItem.metalTierLabel(QualityTier.STANDARD));
        assertEquals("14K Gold", GarmentItem.metalTierLabel(QualityTier.REFINED));
        assertEquals("24K Gold", GarmentItem.metalTierLabel(QualityTier.PRIME));

        EnumMap<QualityTier, Double> vals = new EnumMap<>(QualityTier.class);
        vals.put(QualityTier.STANDARD, 0.20);
        vals.put(QualityTier.REFINED, 0.30);
        vals.put(QualityTier.PRIME, 0.40);
        Gemstone lenses = new Gemstone(
                "tinted_lenses", "Tinted Lenses", Material.TINTED_GLASS,
                Gemstone.GemEffectType.GLARE_SHIELD, EnumSet.of(Garment.FACE),
                NexoHook.parseList(List.of("TINTED_GLASS:2", "AMETHYST_SHARD:2")),
                vals, "-%pct%% Flash & Darkness Blindness"
        );
        assertTrue(lenses.supports(Garment.FACE));
        assertFalse(lenses.supports(Garment.NECK));
        assertEquals(0.40, lenses.effectValue(QualityTier.PRIME), 1e-6);
        assertTrue(lenses.badgeLine(QualityTier.PRIME).contains("-40% Flash & Darkness Blindness"));

        // Verify TailorSession gemstone & wedding pair toggles
        Design ringDesign = new Design("finger_ring1", "Royal Band", Garment.FINGER,
                UUID.randomUUID(), "Artist", "Crown", 1L, "Bridal",
                0, 0, false, 0, 0xFFD700, 1L, 0L, null);
        TailorSession session = new TailorSession(ringDesign);
        assertTrue(session.toggleGemstone("diamond_care"));
        assertEquals("diamond_care", session.getSelectedGemstoneId());
        assertFalse(session.toggleGemstone("diamond_care"));
        assertNull(session.getSelectedGemstoneId());

        UUID pA = UUID.randomUUID();
        UUID pB = UUID.randomUUID();
        session.setWeddingPair(pA, "Alice", pB, "Bob");
        assertTrue(session.isWeddingRingMode());
        session.clearWeddingRingMode();
        assertFalse(session.isWeddingRingMode());

        // Verify 16x16 preview & canvas sheets + Discord audit card render cleanly for every accessory slot
        for (Garment g : Garment.accessoryValues()) {
            Painting p = new Painting(Preset.defaultFor(g));
            int[] previewMap = Sheets.preview(p, Map.of(), SkinCache.DEFAULT_SKIN, true);
            int[] canvasMap = Sheets.canvas(p, SkinCache.DEFAULT_SKIN, null, null,
                    com.cityswag.painting.Palette.Button.DRAW, 1, true, 0xFFFFD700);
            assertEquals(128 * 128, previewMap.length);
            assertEquals(128 * 128, canvasMap.length);

            byte[] discordPng = DiscordWebhook.renderAuditCardPng(g, p.rawPixels(), SkinCache.DEFAULT_SKIN);
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(discordPng));
            assertEquals(320, img.getWidth());
            assertEquals(160, img.getHeight());
        }

        // Verify 11-field EffectBridge.ActiveFit preserves backward-compatible 8-field constructor
        EffectBridge.ActiveFit fit = new EffectBridge.ActiveFit(
                0.1, 0.1, 0.05, true, 0.2, 0.2, 0.5, true, 0.14, 0.07, 0.30);
        assertEquals(0.14, fit.steadyHandsBonus(), 1e-6);
        assertEquals(0.07, fit.watchPrecisionBonus(), 1e-6);
        assertEquals(0.30, fit.glareShieldReduction(), 1e-6);
    }
}
