package com.cityswag;

import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.ResourcePack;
import com.cityswag.painting.Painting;
import com.cityswag.web.TempPackServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePackAndTempZipTest {

    @Test
    void resourcePackWriteReadAndRevertToLeather(@TempDir Path root) throws Exception {
        Painting jeans = new Painting(Preset.JEANS);
        var design = new Design("pants_1", "Cargo", Garment.PANTS, UUID.randomUUID(), "Tester",
                jeans.dominantRgb(), 1L, 0L, null);
        var pack = new ResourcePack(root);
        var texture = root.resolve("assets/cityswag/textures/entity/equipment/humanoid_leggings/pants_1.png");
        var equipment = root.resolve("assets/cityswag/equipment/pants_1.json");

        pack.write(design, jeans.toTexture());
        assertTrue(Files.exists(texture));
        assertTrue(Files.readString(equipment).contains("cityswag:pants_1"));
        assertArrayEquals(jeans.rawPixels(), pack.readPixels(design));

        pack.revertToLeather(design);
        assertFalse(Files.exists(texture));
        assertNull(pack.readPixels(design));
        assertTrue(Files.readString(equipment).contains("minecraft:leather"));
        assertTrue(Files.readString(equipment).contains("humanoid_leggings"));
    }

    @Test
    void tempTestFitZipContainsValidMcmetaAndEquipmentEntries() throws Exception {
        Map<Garment, int[]> outfit = new EnumMap<>(Garment.class);
        outfit.put(Garment.HAT, Preset.BEANIE.createPixels());
        outfit.put(Garment.SHIRT, Preset.TSHIRT.createPixels());
        outfit.put(Garment.PANTS, Preset.SHORTS.createPixels());

        byte[] zipBytes = TempPackServer.buildTestFitZip("f00dbabe1234", outfit);
        assertTrue(zipBytes.length > 250);

        Set<String> names = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                names.add(e.getName());
            }
        }
        assertTrue(names.contains("pack.mcmeta"));
        assertTrue(names.contains("assets/cityswag/textures/entity/equipment/humanoid/testfit_f00dbabe1234_hat.png"));
        assertTrue(names.contains("assets/cityswag/equipment/testfit_f00dbabe1234_hat.json"));
        assertTrue(names.contains("assets/cityswag/textures/entity/equipment/humanoid/testfit_f00dbabe1234_shirt.png"));
        assertTrue(names.contains("assets/cityswag/textures/entity/equipment/humanoid_leggings/testfit_f00dbabe1234_pants.png"));
    }
}
