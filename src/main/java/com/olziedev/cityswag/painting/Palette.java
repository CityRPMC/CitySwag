package com.olziedev.cityswag.painting;

import org.bukkit.map.MapPalette;

import java.awt.Color;
import java.awt.Point;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The colors and buttons beside the canvas. */
@SuppressWarnings("removal")
public class Palette {

    public enum Button {
        DRAW, FILL, PICK, ERASE,
        SIZE_1, SIZE_2, SIZE_3, SIZE_4,
        UNDO, REDO, CLEAR, DONE;

        public String label() {
            return name().replace("SIZE_", "");
        }

        public boolean isTool() {
            return ordinal() <= ERASE.ordinal();
        }

        /** Brush size, or 0 for other buttons. */
        public int size() {
            return name().startsWith("SIZE_") ? ordinal() - SIZE_1.ordinal() + 1 : 0;
        }
    }

    public static final int COLUMNS = 16;
    public static final int SWATCH_WIDTH = 8;
    public static final int SWATCH_HEIGHT = 10;
    public static final int BUTTONS_TOP = 83;
    public static final int BUTTON_WIDTH = 32;
    public static final int BUTTON_HEIGHT = 15;

    private static final int ROWS = 8;

    /** Colors a map can really show, so the canvas and the clothing match. Greys come first, then by hue. */
    public static final int[] COLORS = colors();
    public static final int BLACK = MapPalette.getColor(MapPalette.matchColor(new Color(10, 10, 10))).getRGB();

    private static int[] colors() {
        // Maps have each base color in four shades. The brightest and the third brightest are far enough apart.
        Set<Integer> found = new LinkedHashSet<>();
        for (int shade : new int[]{2, 0}) {
            for (int base = 1; base <= 61; base++) found.add(MapPalette.getColor((byte) (base * 4 + shade)).getRGB());
        }
        found.add(MapPalette.getColor(MapPalette.matchColor(new Color(10, 10, 10))).getRGB());

        List<Integer> sorted = found.stream().sorted(Comparator.comparingInt(Palette::family)
                .thenComparingInt(x -> -brightness(x))).limit(COLUMNS * ROWS).toList();
        int[] colors = new int[sorted.size()];
        for (int i = 0; i < colors.length; i++) colors[i] = sorted.get(i);
        return colors;
    }

    /** 0 for greys, otherwise one of 12 hues. */
    private static int family(int rgb) {
        float[] hsb = Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
        return hsb[1] < 0.13f ? 0 : 1 + Math.round(hsb[0] * 12) % 12;
    }

    private static int brightness(int rgb) {
        return (rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255);
    }

    /** The color at this point of the palette, or null. */
    public static Integer colorAt(Point at) {
        int index = at.y / SWATCH_HEIGHT * COLUMNS + at.x / SWATCH_WIDTH;
        return index >= COLORS.length ? null : COLORS[index];
    }

    public static Button buttonAt(Point at) {
        if (at.y < BUTTONS_TOP) return null;
        int index = (at.y - BUTTONS_TOP) / BUTTON_HEIGHT * 4 + at.x / BUTTON_WIDTH;
        return index >= Button.values().length ? null : Button.values()[index];
    }
}
