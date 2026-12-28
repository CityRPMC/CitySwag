package com.olziedev.cityswag.painting;

import com.olziedev.cityswag.designs.Garment;

import java.util.Arrays;
import java.util.Map;

/** Draws the canvas and the palette as 128x128 images, one ARGB int per pixel. */
public final class Sheets {

    public static final int SIZE = 128;

    private static final int BACKGROUND = 0xFF3A4050;
    private static final int OUTLINE = 0xFF000000;
    private static final int INK = 0xFFFFFFFF;
    private static final int BUTTON = 0xFF20242E;
    private static final int SELECTED = 0xFF2E7D32;
    /** Checkerboard shown where the clothing is see-through. */
    private static final int[] CHECKER = {0xFF8C8C8C, 0xFF6A6A6A};

    /** 3x5 glyphs, one int per row, high bit on the left. */
    private static final Map<Character, int[]> FONT = Map.ofEntries(
            Map.entry('A', new int[]{2, 5, 7, 5, 5}), Map.entry('B', new int[]{6, 5, 6, 5, 6}),
            Map.entry('C', new int[]{7, 4, 4, 4, 7}), Map.entry('D', new int[]{6, 5, 5, 5, 6}),
            Map.entry('E', new int[]{7, 4, 6, 4, 7}), Map.entry('F', new int[]{7, 4, 6, 4, 4}),
            Map.entry('G', new int[]{7, 4, 5, 5, 7}), Map.entry('I', new int[]{7, 2, 2, 2, 7}),
            Map.entry('K', new int[]{5, 5, 6, 5, 5}), Map.entry('L', new int[]{4, 4, 4, 4, 7}),
            Map.entry('M', new int[]{5, 7, 7, 5, 5}), Map.entry('N', new int[]{6, 5, 5, 5, 5}),
            Map.entry('O', new int[]{7, 5, 5, 5, 7}), Map.entry('P', new int[]{7, 5, 7, 4, 4}),
            Map.entry('R', new int[]{6, 5, 6, 5, 5}), Map.entry('S', new int[]{7, 4, 7, 1, 7}),
            Map.entry('T', new int[]{7, 2, 2, 2, 2}), Map.entry('U', new int[]{5, 5, 5, 5, 7}),
            Map.entry('W', new int[]{5, 5, 7, 7, 5}), Map.entry('1', new int[]{2, 6, 2, 2, 7}),
            Map.entry('2', new int[]{6, 1, 2, 4, 7}), Map.entry('3', new int[]{6, 1, 2, 1, 6}),
            Map.entry('4', new int[]{5, 5, 7, 1, 1}));

    private Sheets() {}

    public static int[] canvas(Painting painting) {
        Garment garment = painting.getGarment();
        int[] image = blank();
        for (var p : garment.panels) {
            outline(image, p, p.x(), p.y());
            text(image, p.label(), p.x(), p.y() - 7);
        }
        for (var c : garment.copies) outline(image, garment.panels.get(c.panel()), c.x(), c.y());
        for (var caption : garment.captions) text(image, caption.text(), caption.x(), caption.y());

        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                Garment.Spot spot = garment.spotAt(x, y);
                if (spot == null) continue;
                int color = painting.get(spot);
                image[y * SIZE + x] = color == Painting.CLEAR ? CHECKER[(x / 2 + y / 2) % 2] : color;
            }
        }
        return image;
    }

    public static int[] palette(int color, Palette.Button tool, int size) {
        int[] image = blank();
        for (int i = 0; i < Palette.COLORS.length; i++) {
            int x = i % Palette.COLUMNS * Palette.SWATCH_WIDTH, y = i / Palette.COLUMNS * Palette.SWATCH_HEIGHT;
            boolean selected = Palette.COLORS[i] == color;
            rect(image, x, y, Palette.SWATCH_WIDTH, Palette.SWATCH_HEIGHT, selected ? INK : BACKGROUND);
            if (selected) rect(image, x + 1, y + 1, Palette.SWATCH_WIDTH - 2, Palette.SWATCH_HEIGHT - 2, OUTLINE);
            int edge = selected ? 2 : 1;
            rect(image, x + edge, y + edge, Palette.SWATCH_WIDTH - edge * 2, Palette.SWATCH_HEIGHT - edge * 2,
                    Palette.COLORS[i]);
        }
        for (Palette.Button button : Palette.Button.values()) {
            int x = button.ordinal() % 4 * Palette.BUTTON_WIDTH;
            int y = Palette.BUTTONS_TOP + button.ordinal() / 4 * Palette.BUTTON_HEIGHT;
            boolean selected = button == tool || button.size() == size;
            rect(image, x + 1, y + 1, Palette.BUTTON_WIDTH - 2, Palette.BUTTON_HEIGHT - 2, selected ? SELECTED : BUTTON);
            String label = button.label();
            text(image, label, x + (Palette.BUTTON_WIDTH - label.length() * 4 + 1) / 2, y + 5);
        }
        return image;
    }

    private static int[] blank() {
        int[] image = new int[SIZE * SIZE];
        Arrays.fill(image, BACKGROUND);
        return image;
    }

    private static void outline(int[] image, Garment.Panel p, int x, int y) {
        rect(image, x - 1, y - 1, p.w() * p.scale() + 2, p.h() * p.scale() + 2, OUTLINE);
    }

    private static void rect(int[] image, int left, int top, int w, int h, int color) {
        for (int y = top; y < top + h; y++) Arrays.fill(image, y * SIZE + left, y * SIZE + left + w, color);
    }

    private static void text(int[] image, String text, int x, int y) {
        for (char c : text.toCharArray()) {
            int[] rows = FONT.get(c);
            for (int ry = 0; ry < 5; ry++) {
                for (int rx = 0; rx < 3; rx++) {
                    if ((rows[ry] & (4 >> rx)) != 0) image[(y + ry) * SIZE + x + rx] = INK;
                }
            }
            x += 4;
        }
    }
}
