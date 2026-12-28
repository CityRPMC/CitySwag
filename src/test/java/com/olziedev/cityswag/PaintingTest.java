package com.olziedev.cityswag;

import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.painting.Board;
import com.olziedev.cityswag.painting.Brush;
import com.olziedev.cityswag.painting.Painting;
import com.olziedev.cityswag.painting.Palette;
import com.olziedev.cityswag.painting.Sheets;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PaintingTest {

    private static final int RELEASE = 6;

    private final Painting painting = new Painting(Garment.SHIRT);
    private final Brush brush = new Brush(painting);

    private int at(int x, int y) {
        return painting.get(Garment.SHIRT.spotAt(x, y));
    }

    private void press(Palette.Button button) {
        brush.click();
        brush.tick(new Point(128 + button.ordinal() % 4 * 32 + 16, Palette.BUTTONS_TOP + button.ordinal() / 4 * 15 + 7), RELEASE);
        for (int i = 0; i <= RELEASE; i++) brush.tick(null, RELEASE);
    }

    @ParameterizedTest
    @EnumSource(Garment.class)
    void boxesFitTheSheetAndTextureWithoutOverlapping(Garment garment) {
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
            for (int j = i + 1; j < boxes.size(); j++) assertFalse(boxes.get(i).intersects(boxes.get(j)), i + " and " + j);
        }
    }

    @ParameterizedTest
    @EnumSource(value = BlockFace.class, names = {"NORTH", "EAST", "SOUTH", "WEST"})
    void aimLandsWhereTheCrosshairIs(BlockFace facing) {
        var block = new Vector(10, 64, -7);
        var board = new Board(block, facing);
        // Eye level with the middle of the canvas, a block and a half away.
        var eye = block.clone().add(new Vector(0.5, 0.5, 0.5)).add(facing.getDirection());
        var ahead = facing.getDirection().multiply(-1);
        assertEquals(new Point(64, 64), nudge(board, eye, ahead, 0.001, -0.001));
        assertEquals(new Point(192, 64), nudge(board, eye.clone().add(Board.rightOf(facing)), ahead, 0.001, -0.001));
        assertTrue(nudge(board, eye, ahead, 0.2, 0).x > 64, "looking right moves right");
        assertTrue(nudge(board, eye, ahead, 0, 0.2).y < 64, "looking up moves up");
        assertNull(board.hit(eye, facing.getDirection()));
        assertNull(nudge(board, eye, ahead, -1, 0));
    }

    private static Point nudge(Board board, Vector eye, Vector ahead, double right, double up) {
        var side = ahead.getCrossProduct(new Vector(0, 1, 0));
        return board.hit(eye, ahead.clone().add(side.multiply(right)).add(new Vector(0, up, 0)).normalize());
    }

    @Test
    void fastStrokeHasNoGaps() {
        brush.click();
        brush.tick(new Point(20, 30), RELEASE);
        brush.tick(new Point(50, 30), RELEASE);
        for (int x = 20; x <= 50; x++) assertEquals(brush.getColor(), at(x, 30));
        assertEquals(Painting.BLANK, at(20, 40));
    }

    @Test
    void paintAfterLettingGoIsTakenBack() {
        brush.click();
        brush.tick(new Point(20, 30), RELEASE);
        for (int i = 0; i < RELEASE; i++) brush.tick(new Point(20 + i * 4, 30), RELEASE);
        assertNotEquals(Painting.BLANK, at(40, 30));
        brush.tick(new Point(48, 30), RELEASE);
        assertNotEquals(Painting.BLANK, at(20, 30));
        assertEquals(Painting.BLANK, at(40, 30));
        assertEquals(Painting.BLANK, at(48, 30));
    }

    @Test
    void heldStrokeIsOneUndoStep() {
        for (int i = 0; i < 12; i++) {
            if (i % 4 == 0) brush.click();
            brush.tick(new Point(20 + i * 2, 30), RELEASE);
        }
        for (int i = 0; i <= RELEASE; i++) brush.tick(null, RELEASE);
        assertNotEquals(Painting.BLANK, at(20, 30));
        press(Palette.Button.UNDO);
        assertEquals(Painting.BLANK, at(20, 30));
        press(Palette.Button.REDO);
        assertNotEquals(Painting.BLANK, at(20, 30));
    }

    @Test
    void otherArmIsMirrored() {
        painting.line(new Point(1, 8), new Point(1, 8), 1, 0xFFFF0000);
        assertEquals(0xFFFF0000, at(68, 8));
        assertEquals(Painting.BLANK, at(53, 8));
        assertEquals(0xFFFF0000, painting.toTexture().getRGB(44, 20));
    }

    @Test
    void fillStaysInItsBox() {
        press(Palette.Button.FILL);
        brush.click();
        brush.tick(new Point(30, 30), RELEASE);
        assertEquals(brush.getColor(), at(19, 8));
        assertEquals(brush.getColor(), at(50, 55));
        assertEquals(Painting.BLANK, at(5, 30));
    }

    @Test
    void draftsComeBackUnchanged() {
        painting.line(new Point(20, 10), new Point(45, 50), 2, 0xFF123456);
        painting.line(new Point(20, 90), new Point(45, 90), 1, Painting.CLEAR);
        assertArrayEquals(painting.snapshot(), new Painting(Garment.SHIRT, painting.toBytes()).snapshot());
    }

    @Test
    void everySwatchIsADifferentColorAndCanBePicked() {
        assertEquals(Palette.COLORS.length, java.util.Arrays.stream(Palette.COLORS).distinct().count());
        assertTrue(java.util.Arrays.stream(Palette.COLORS).anyMatch(x -> x == Palette.BLACK));
        assertTrue(java.util.Arrays.stream(Palette.COLORS).anyMatch(x -> x == Painting.BLANK));
        brush.click();
        brush.tick(new Point(128 + 5 * Palette.SWATCH_WIDTH + 1, Palette.SWATCH_HEIGHT + 1), RELEASE);
        assertEquals(Palette.COLORS[Palette.COLUMNS + 5], brush.getColor());
    }
}
