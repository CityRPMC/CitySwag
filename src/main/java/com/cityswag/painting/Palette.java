package com.cityswag.painting;

import org.bukkit.map.MapPalette;

import java.awt.Color;
import java.awt.Point;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Layout and hit-testing for:
 *  - Map 2 (Right): 128 MapPalette swatches, [#HEX] button + 8 custom 24-bit RGB slots, and 12 tool/action buttons.
 *  - Map 0 (Left):  [OUTFIT] toggle and [TEST FIT] real-armor preview button below the Front/Back mannequins.
 */
@SuppressWarnings("removal")
public class Palette {

    public enum Button {
        DRAW, FILL, PICK, ERASE,
        LINE, RECT, SYM, SIZE,
        UNDO, REDO, MAKE, DONE;

        public boolean isTool() {
            return this == DRAW || this == FILL || this == PICK || this == ERASE || this == LINE || this == RECT;
        }
    }

    public enum PreviewButton {
        OUTFIT, TEST_FIT
    }

    // ---- Map 2: Top 16x8 Swatch Grid (y = 0..63) ----
    public static final int COLUMNS = 16;
    public static final int ROWS = 8;
    public static final int SWATCH_WIDTH = 8;
    public static final int SWATCH_HEIGHT = 8;

    // ---- Map 2: Middle #HEX + 8 Custom Color Slots (y = 65..76) ----
    public static final int HEX_TOP = 65;
    public static final int HEX_HEIGHT = 12;
    public static final int HEX_BTN_LEFT = 1;
    public static final int HEX_BTN_WIDTH = 38;
    public static final int CUSTOM_SLOTS = 8;
    public static final int CUSTOM_START_X = 41;
    public static final int CUSTOM_SLOT_STRIDE = 11;
    public static final int CUSTOM_SLOT_WIDTH = 10;

    // ---- Map 2: Bottom 4x3 Tool & Action Buttons (y = 79..126) ----
    public static final int BUTTONS_TOP = 79;
    public static final int BUTTON_WIDTH = 32;
    public static final int BUTTON_HEIGHT = 16;

    // ---- Map 0 (Preview Map): Bottom Action Bar (y = 111..125) ----
    public static final int PREVIEW_BTN_TOP = 111;
    public static final int PREVIEW_BTN_HEIGHT = 15;
    public static final int OUTFIT_BTN_LEFT = 4;
    public static final int OUTFIT_BTN_WIDTH = 58;
    public static final int TESTFIT_BTN_LEFT = 66;
    public static final int TESTFIT_BTN_WIDTH = 58;

    public static final int[] COLORS = buildColors();
    public static final int BLACK = MapPalette.getColor(MapPalette.matchColor(new Color(10, 10, 10))).getRGB();

    public static int[] defaultCustomColors() {
        return new int[]{
                0xFFE63946, 0xFFF4A261, 0xFFE9C46A, 0xFF2A9D8F,
                0xFF457B9D, 0xFF6D597A, 0xFFF1FAEE, 0xFF1D3557
        };
    }

    private static int[] buildColors() {
        Set<Integer> found = new LinkedHashSet<>();
        for (int shade : new int[]{2, 0}) {
            for (int base = 1; base <= 61; base++) {
                found.add(MapPalette.getColor((byte) (base * 4 + shade)).getRGB());
            }
        }
        found.add(MapPalette.getColor(MapPalette.matchColor(new Color(10, 10, 10))).getRGB());

        List<Integer> sorted = found.stream()
                .sorted(Comparator.comparingInt(Palette::family).thenComparingInt(x -> -brightness(x)))
                .limit(COLUMNS * ROWS)
                .toList();
        int[] colors = new int[sorted.size()];
        for (int i = 0; i < colors.length; i++) colors[i] = sorted.get(i);
        return colors;
    }

    private static int family(int rgb) {
        float[] hsb = Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
        return hsb[1] < 0.13f ? 0 : 1 + Math.round(hsb[0] * 12) % 12;
    }

    private static int brightness(int rgb) {
        return ((rgb >> 16) & 255) * 3 + ((rgb >> 8) & 255) * 6 + (rgb & 255);
    }

    /** Returns a picked swatch color from the top 16x8 grid on Map 2, or null. */
    public static Integer colorAt(Point local) {
        if (local.x < 0 || local.x >= Sheets.SIZE || local.y < 0 || local.y >= ROWS * SWATCH_HEIGHT) return null;
        int index = (local.y / SWATCH_HEIGHT) * COLUMNS + (local.x / SWATCH_WIDTH);
        return index >= COLORS.length ? null : COLORS[index];
    }

    public static boolean isHexButton(Point local) {
        return local.y >= HEX_TOP && local.y < HEX_TOP + HEX_HEIGHT
                && local.x >= HEX_BTN_LEFT && local.x < HEX_BTN_LEFT + HEX_BTN_WIDTH;
    }

    /** Returns custom color slot index 0..7 on Map 2, or -1. */
    public static int customSlotAt(Point local) {
        if (local.y < HEX_TOP || local.y >= HEX_TOP + HEX_HEIGHT || local.x < CUSTOM_START_X) return -1;
        int rel = local.x - CUSTOM_START_X;
        int idx = rel / CUSTOM_SLOT_STRIDE;
        int inSlot = rel % CUSTOM_SLOT_STRIDE;
        return (idx >= 0 && idx < CUSTOM_SLOTS && inSlot < CUSTOM_SLOT_WIDTH) ? idx : -1;
    }

    public static Button buttonAt(Point local) {
        if (local.x < 0 || local.x >= Sheets.SIZE || local.y < BUTTONS_TOP) return null;
        int row = (local.y - BUTTONS_TOP) / BUTTON_HEIGHT;
        int col = local.x / BUTTON_WIDTH;
        if (row < 0 || row >= 3 || col < 0 || col >= 4) return null;
        int index = row * 4 + col;
        return index >= Button.values().length ? null : Button.values()[index];
    }

    public static PreviewButton previewButtonAt(Point local) {
        if (local.y < PREVIEW_BTN_TOP || local.y >= PREVIEW_BTN_TOP + PREVIEW_BTN_HEIGHT) return null;
        if (local.x >= OUTFIT_BTN_LEFT && local.x < OUTFIT_BTN_LEFT + OUTFIT_BTN_WIDTH) return PreviewButton.OUTFIT;
        if (local.x >= TESTFIT_BTN_LEFT && local.x < TESTFIT_BTN_LEFT + TESTFIT_BTN_WIDTH) return PreviewButton.TEST_FIT;
        return null;
    }
}
