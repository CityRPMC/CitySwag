package com.cityswag;

import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.painting.*;
import com.cityswag.utils.Text;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaintingStudioTest {

    private static final int RELEASE = 6;

    // Map offsets across the 384x128 3-map board:
    // Map 0 (Preview): x = 0..127
    // Map 1 (Canvas):  x = 128..255
    // Map 2 (Palette): x = 256..383
    private static Point canvasPt(int cx, int cy) {
        return new Point(Sheets.SIZE + cx, cy);
    }

    private static Point palettePt(int px, int py) {
        return new Point(Sheets.SIZE * 2 + px, py);
    }

    private static void pressPaletteButton(Brush brush, Palette.Button button) {
        int px = (button.ordinal() % 4) * Palette.BUTTON_WIDTH + 16;
        int py = Palette.BUTTONS_TOP + (button.ordinal() / 4) * Palette.BUTTON_HEIGHT + 8;
        brush.click();
        brush.tick(palettePt(px, py), RELEASE);
        for (int i = 0; i <= RELEASE; i++) brush.tick(null, RELEASE);
    }

    @ParameterizedTest
    @EnumSource(Garment.class)
    void boxesFitSheetAndTextureWithoutOverlapping(Garment garment) {
        List<Rectangle> onSheet = new ArrayList<>(), onTexture = new ArrayList<>();
        for (var p : garment.panels) {
            onSheet.add(new Rectangle(p.x(), p.y(), p.w() * p.scale(), p.h() * p.scale()));
            onTexture.add(new Rectangle(p.u(), p.v(), p.w(), p.h()));
        }
        for (var c : garment.copies) {
            var p = garment.panels.get(c.panel());
            onSheet.add(new Rectangle(c.x(), c.y(), p.w() * p.scale(), p.h() * p.scale()));
        }
        assertSeparate(onSheet, new Rectangle(0, 0, 128, 128));
        assertSeparate(onTexture, new Rectangle(0, 0, 64, 32));
        Sheets.canvas(new Painting(garment));
    }

    private static void assertSeparate(List<Rectangle> boxes, Rectangle bounds) {
        for (int i = 0; i < boxes.size(); i++) {
            assertTrue(bounds.contains(boxes.get(i)), "box " + i + " out of bounds");
            for (int j = i + 1; j < boxes.size(); j++) {
                assertFalse(boxes.get(i).intersects(boxes.get(j)), "boxes overlap: " + i + " and " + j);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = BlockFace.class, names = {"NORTH", "EAST", "SOUTH", "WEST"})
    void threeMapBoardRaycastHitsPreviewCanvasAndPalette(BlockFace facing) {
        var leftBlock = new Vector(10, 64, -7);
        var board = new Board(leftBlock, facing);
        var eyeLeft = leftBlock.clone().add(new Vector(0.5, 0.5, 0.5)).add(facing.getDirection());
        var ahead = facing.getDirection().multiply(-1);

        // Center of Map 0 (Preview), Map 1 (Canvas), Map 2 (Palette)
        assertEquals(new Point(64, 64), nudge(board, eyeLeft, ahead, 0.001, -0.001));
        assertEquals(new Point(192, 64), nudge(board, eyeLeft.clone().add(Board.rightOf(facing)), ahead, 0.001, -0.001));
        assertEquals(new Point(320, 64), nudge(board, eyeLeft.clone().add(Board.rightOf(facing).multiply(2)), ahead, 0.001, -0.001));
        assertNull(board.hit(eyeLeft, facing.getDirection()));
    }

    private static Point nudge(Board board, Vector eye, Vector ahead, double right, double up) {
        var side = ahead.getCrossProduct(new Vector(0, 1, 0));
        return board.hit(eye, ahead.clone().add(side.multiply(right)).add(new Vector(0, up, 0)).normalize());
    }

    @ParameterizedTest
    @EnumSource(Preset.class)
    void presetsRenderCleanlyAndHatsKeepFaceUncovered(Preset preset) {
        Painting p = new Painting(preset);
        assertNotNull(p.toTexture());
        if (preset.garment() == Garment.HAT) {
            // Front face eyes (v=12) and mouth (v=14) across u=9..14 must be transparent so skin shows!
            for (int u = 9; u <= 14; u++) {
                assertEquals(Painting.CLEAR, p.getRaw(u, 12), preset + " covered eye at u=" + u);
                assertEquals(Painting.CLEAR, p.getRaw(u, 14), preset + " covered mouth at u=" + u);
            }
        }
    }

    @Test
    void fastStrokeRollbackAndSingleStepUndo() {
        Painting painting = new Painting(Preset.CLEAR_SHIRT);
        Brush brush = new Brush(painting);

        brush.click();
        brush.tick(canvasPt(20, 30), RELEASE);
        brush.tick(canvasPt(48, 30), RELEASE);
        for (int cx = 20; cx <= 48; cx++) {
            assertEquals(brush.getColor(), painting.get(Garment.SHIRT.spotAt(cx, 30)));
        }

        // Drift after letting go (beyond KEEP=2 ticks) is rolled back once idle > RELEASE
        for (int i = 1; i < RELEASE; i++) {
            brush.tick(canvasPt(20, 30 + i * 5), RELEASE);
        }
        brush.tick(canvasPt(20, 60), RELEASE); // triggers release()
        assertEquals(Painting.CLEAR, painting.get(Garment.SHIRT.spotAt(20, 55)));

        // Single undo restores back to completely clear
        pressPaletteButton(brush, Palette.Button.UNDO);
        assertEquals(Painting.CLEAR, painting.get(Garment.SHIRT.spotAt(20, 30)));
        pressPaletteButton(brush, Palette.Button.REDO);
        assertEquals(brush.getColor(), painting.get(Garment.SHIRT.spotAt(20, 30)));
    }

    @Test
    void mirrorSymmetryAndLineAndRectToolsWork() {
        Painting painting = new Painting(Preset.CLEAR_SHIRT);
        Brush brush = new Brush(painting);

        // Enable Mirror Symmetry (SYM)
        pressPaletteButton(brush, Palette.Button.SYM);
        assertTrue(brush.isMirror());

        // Draw on left edge of FRONT shirt panel (x=19..50, w=8, scale=4 -> tx=0 is cx=20, mirrored tx=7 is cx=48)
        brush.click();
        brush.tick(canvasPt(20, 10), RELEASE);
        brush.tick(canvasPt(20, 14), RELEASE);
        for (int i = 0; i <= RELEASE; i++) brush.tick(null, RELEASE);

        assertEquals(brush.getColor(), painting.getRaw(20, 20)); // tx=0
        assertEquals(brush.getColor(), painting.getRaw(27, 20)); // mirrored tx=7

        // Switch off symmetry and test 2-click RECT tool
        pressPaletteButton(brush, Palette.Button.SYM);
        assertFalse(brush.isMirror());
        pressPaletteButton(brush, Palette.Button.RECT);

        // Anchor top-left (tx=1, ty=1) -> cx=19+4=23, cy=8+4=12
        brush.click();
        brush.tick(canvasPt(23, 12), RELEASE);
        assertNotNull(brush.getShapeAnchor());
        // Second click bottom-right (tx=4, ty=4) -> cx=19+16=35, cy=8+16=24
        brush.click();
        brush.tick(canvasPt(35, 24), RELEASE);
        assertNull(brush.getShapeAnchor());
        assertEquals(brush.getColor(), painting.getRaw(21, 21)); // border
        assertEquals(brush.getColor(), painting.getRaw(24, 24)); // border
        assertEquals(Painting.CLEAR, painting.getRaw(22, 22));   // hollow interior
    }

    @Test
    void customHex24BitColorExportsTrueRgbAndTriggersBoardActions() {
        Integer parsed = Text.parseHexArgb("#12ABEF");
        assertEquals(0xFF12ABEF, parsed);
        assertNull(Text.parseHexArgb("not-a-hex"));

        Painting painting = new Painting(Preset.CLEAR_HAT);
        Brush brush = new Brush(painting);
        brush.selectCustomColor(parsed);

        // Paint pixel (0,0) of HAT FRONT (u=8, v=8, sheet x=8..39, y=8..39)
        brush.click();
        brush.tick(canvasPt(9, 9), RELEASE);
        brush.tick(canvasPt(13, 9), RELEASE);
        for (int i = 0; i <= RELEASE; i++) brush.tick(null, RELEASE);

        assertEquals(0xFF12ABEF, painting.toTexture().getRGB(8, 8));
        assertEquals(0x12ABEF, painting.dominantRgb());

        // Verify #HEX, TEST_FIT, and MAKE buttons fire expected actions
        brush.click();
        brush.tick(palettePt(Palette.HEX_BTN_LEFT + 4, Palette.HEX_TOP + 4), RELEASE);
        assertEquals(Brush.Action.PROMPT_HEX, brush.pollAction());

        brush.click();
        brush.tick(new Point(Palette.OUTFIT_BTN_LEFT + 10, Palette.PREVIEW_BTN_TOP + 5), RELEASE);
        assertEquals(Brush.Action.OPEN_LAYERS, brush.pollAction());

        brush.click();
        brush.tick(new Point(Palette.TESTFIT_BTN_LEFT + 10, Palette.PREVIEW_BTN_TOP + 5), RELEASE);
        assertEquals(Brush.Action.TEST_FIT, brush.pollAction());

        pressPaletteButton(brush, Palette.Button.MAKE);
        assertEquals(Brush.Action.PUBLISH, brush.pollAction());
    }

    @Test
    void skinCacheNormalizesLegacyAndModernSkinsAndSheetsRenderAllMaps() {
        BufferedImage legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        legacy.setRGB(44, 20, 0xFF336699); // Right arm front
        legacy.setRGB(4, 20, 0xFF996633);  // Right leg front
        int[] norm = SkinCache.normalize64x64(legacy);
        assertEquals(0xFF336699, SkinCache.sampleForArmorUv(norm, 44, 20, true));
        assertEquals(0xFF996633, SkinCache.sampleForArmorUv(norm, 4, 20, true));

        Painting hoodie = new Painting(Preset.HOODIE);
        Map<Garment, int[]> outfit = new EnumMap<>(Garment.class);
        outfit.put(Garment.HAT, Preset.BEANIE.createPixels());
        outfit.put(Garment.PANTS, Preset.SHORTS.createPixels());
        outfit.put(Garment.BOOTS, Preset.SNEAKERS.createPixels());

        int[] prevMap = Sheets.preview(hoodie, outfit, SkinCache.DEFAULT_SKIN, true);
        int[] canvMap = Sheets.canvas(hoodie, SkinCache.DEFAULT_SKIN,
                Garment.SHIRT.spotAt(24, 16), Garment.SHIRT.spotAt(20, 12),
                Palette.Button.RECT, 2, true, 0xFFE63946);
        int[] palMap = Sheets.palette(0xFFE63946, Palette.defaultCustomColors(), Palette.Button.DRAW, 3, true);

        assertEquals(128 * 128, prevMap.length);
        assertEquals(128 * 128, canvMap.length);
        assertEquals(128 * 128, palMap.length);
    }
}
