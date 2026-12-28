package com.olziedev.cityswag;

import com.olziedev.cityswag.designs.Design;
import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.designs.ResourcePack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ResourcePackTest {
    @Test
    void removingADesignLeavesPlainLeatherBehind(@TempDir Path root) throws Exception {
        var design = new Design("pants_1", "Cargo", Garment.PANTS, UUID.randomUUID(), "Tester", 1, 0, null);
        var pack = new ResourcePack(root);
        var texture = root.resolve("assets/cityswag/textures/entity/equipment/humanoid_leggings/pants_1.png");
        var equipment = root.resolve("assets/cityswag/equipment/pants_1.json");

        pack.write(design, new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB));
        assertTrue(Files.exists(texture));
        assertTrue(Files.readString(equipment).contains("cityswag:pants_1"));

        pack.revertToLeather(design);
        assertFalse(Files.exists(texture));
        assertTrue(Files.readString(equipment).contains("minecraft:leather"));
        assertTrue(Files.readString(equipment).contains("humanoid_leggings"));
    }
}
