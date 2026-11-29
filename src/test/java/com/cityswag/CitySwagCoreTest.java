package com.cityswag;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.model.UvRegion;
import com.cityswag.nexo.NexoPackExporter;
import com.cityswag.studio.PaletteUtil;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CitySwagCoreTest {

    @Test
    void uvRegionCanvasMappingAndMirroring() {
        UvRegion front = GarmentSlot.CHESTPLATE.getRegions().get(0);
        assertEquals("FRONT", front.label());

        int[] uv = front.canvasToUv(front.canvasX(), front.canvasY());
        assertNotNull(uv);
        assertEquals(front.uvX(), uv[0]);
        assertEquals(front.uvY(), uv[1]);

        int mirrored = front.mirrorUvX(front.uvX());
        assertEquals(front.uvX() + front.uvWidth() - 1, mirrored);
    }

    @Test
    void designPixelSerializationAndPngExport() throws Exception {
        int[] hoodie = GarmentTemplate.HOODIE.generatePixels();
        ClothingDesign design = new ClothingDesign(
                "cs_test01",
                "Midnight Hoodie",
                "CitySwag",
                "Season 1",
                UUID.randomUUID(),
                "Tester",
                GarmentSlot.CHESTPLATE,
                0x2E3440,
                25,
                0,
                true,
                false,
                false,
                hoodie,
                1000L,
                1000L
        );

        byte[] raw = design.serializePixels();
        int[] restored = ClothingDesign.deserializePixels(raw);
        assertArrayEquals(hoodie, restored);

        int dominant = design.computeDominantRgb();
        assertNotEquals(0, dominant);

        byte[] pngBytes = NexoPackExporter.renderToPngBytes(design.getPixels());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
        assertNotNull(img);
        assertEquals(64, img.getWidth());
        assertEquals(32, img.getHeight());
    }

    @Test
    void hexParsing() {
        assertEquals(0xFF55AA, PaletteUtil.parseHex("#FF55AA"));
        assertEquals(0x00FF00, PaletteUtil.parseHex("00ff00"));
        assertEquals(-1, PaletteUtil.parseHex("not-a-hex"));
        assertEquals("#FF55AA", PaletteUtil.toHex(0xFF55AA));
    }
}
