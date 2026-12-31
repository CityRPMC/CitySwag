package com.cityswag.painting;

import com.cityswag.designs.Garment;

import java.util.Arrays;
import java.util.Map;

/**
 * Renders the 3 floating 128x128 studio maps as ARGB pixel arrays:
 *  - Map 0 (Left):   Full-body Front + Back live player skin & 4-piece outfit preview + [OUTFIT] & [TEST FIT] buttons.
 *  - Map 1 (Center): Multi-panel UV canvas with faint player-skin guide, live cursor/brush highlight, and shape rubber-band.
 *  - Map 2 (Right):  128 MapPalette swatches, [#HEX] + 8 custom 24-bit RGB slots, and 12 tool/action buttons.
 */
public final class Sheets {

    public static final int SIZE = 128;

    private static final int BACKGROUND = 0xFF2B303C;
    private static final int CARD_BG = 0xFF1F232D;
    private static final int OUTLINE = 0xFF0E1015;
    private static final int INK = 0xFFFFFFFF;
    private static final int MUTED_INK = 0xFFB0B8C8;
    private static final int BUTTON = 0xFF1D222C;
    private static final int BUTTON_ACCENT = 0xFF7D5A18;
    private static final int SELECTED = 0xFF2E7D32;
    private static final int CURSOR_LIGHT = 0xFFFFFFFF;
    private static final int CURSOR_DARK = 0xFF111111;
    private static final int[] CHECKER = {0xFF7D828E, 0xFF606570};

    /** Complete 3x5 bitmap font (A-Z, 0-9, punctuation) so no label can ever NPE. */
    private static final Map<Character, int[]> FONT = Map.ofEntries(
            Map.entry('A', new int[]{2, 5, 7, 5, 5}), Map.entry('B', new int[]{6, 5, 6, 5, 6}),
            Map.entry('C', new int[]{7, 4, 4, 4, 7}), Map.entry('D', new int[]{6, 5, 5, 5, 6}),
            Map.entry('E', new int[]{7, 4, 6, 4, 7}), Map.entry('F', new int[]{7, 4, 6, 4, 4}),
            Map.entry('G', new int[]{7, 4, 5, 5, 7}), Map.entry('H', new int[]{5, 5, 7, 5, 5}),
            Map.entry('I', new int[]{7, 2, 2, 2, 7}), Map.entry('J', new int[]{1, 1, 1, 5, 2}),
            Map.entry('K', new int[]{5, 5, 6, 5, 5}), Map.entry('L', new int[]{4, 4, 4, 4, 7}),
            Map.entry('M', new int[]{5, 7, 7, 5, 5}), Map.entry('N', new int[]{6, 5, 5, 5, 5}),
            Map.entry('O', new int[]{7, 5, 5, 5, 7}), Map.entry('P', new int[]{7, 5, 7, 4, 4}),
            Map.entry('Q', new int[]{7, 5, 5, 7, 1}), Map.entry('R', new int[]{6, 5, 6, 5, 5}),
            Map.entry('S', new int[]{7, 4, 7, 1, 7}), Map.entry('T', new int[]{7, 2, 2, 2, 2}),
            Map.entry('U', new int[]{5, 5, 5, 5, 7}), Map.entry('V', new int[]{5, 5, 5, 5, 2}),
            Map.entry('W', new int[]{5, 5, 7, 7, 5}), Map.entry('X', new int[]{5, 5, 2, 5, 5}),
            Map.entry('Y', new int[]{5, 5, 2, 2, 2}), Map.entry('Z', new int[]{7, 1, 2, 4, 7}),
            Map.entry('0', new int[]{7, 5, 5, 5, 7}), Map.entry('1', new int[]{2, 6, 2, 2, 7}),
            Map.entry('2', new int[]{6, 1, 2, 4, 7}), Map.entry('3', new int[]{6, 1, 2, 1, 6}),
            Map.entry('4', new int[]{5, 5, 7, 1, 1}), Map.entry('5', new int[]{7, 4, 6, 1, 6}),
            Map.entry('6', new int[]{7, 4, 7, 5, 7}), Map.entry('7', new int[]{7, 1, 2, 2, 2}),
            Map.entry('8', new int[]{7, 5, 7, 5, 7}), Map.entry('9', new int[]{7, 5, 7, 1, 7}),
            Map.entry('#', new int[]{5, 7, 5, 7, 5}), Map.entry(':', new int[]{0, 2, 0, 2, 0}),
            Map.entry('-', new int[]{0, 0, 7, 0, 0}), Map.entry('/', new int[]{1, 1, 2, 4, 4}),
            Map.entry('.', new int[]{0, 0, 0, 0, 2}), Map.entry('+', new int[]{0, 2, 7, 2, 0}),
            Map.entry(' ', new int[]{0, 0, 0, 0, 0}));

    private Sheets() {}

    // =========================================================================
    // MAP 0 (LEFT): LIVE FULL-BODY SKIN + 4-SLOT OUTFIT PREVIEW
    // =========================================================================

    public static int[] preview(Painting active, Map<Garment, int[]> outfitBySlot, int[] skin64, boolean showOutfit) {
        int[] image = blank();

        // Backdrop cards for Front (x=8..59) and Back (x=68..119)
        rect(image, 7, 10, 54, 99, OUTLINE);
        rect(image, 8, 11, 52, 97, CARD_BG);
        rect(image, 67, 10, 54, 99, OUTLINE);
        rect(image, 68, 11, 52, 97, CARD_BG);

        text(image, "FRONT", 25, 3, MUTED_INK);
        text(image, "BACK", 87, 3, MUTED_INK);

        drawHumanoid(image, 10, 12, 3, false, active, outfitBySlot, skin64, showOutfit);
        if (active.getGarment().isAccessory()) {
            // Right card shows a 3x zoomed 48x48 item icon preview for 16x16 Jewelry & Bags
            text(image, "ICON", 85, 3, MUTED_INK);
            drawAccessoryIconCard(image, 70, 26, 3, active);
            overlayAccessoryOnBody(image, 10, 12, 3, active);
        } else {
            drawHumanoid(image, 70, 12, 3, true, active, outfitBySlot, skin64, showOutfit);
        }

        // Bottom buttons: [LAYERS] and [TEST FIT]
        boolean hasExtra = showOutfit && outfitBySlot != null && outfitBySlot.entrySet().stream()
                .anyMatch(e -> e.getKey() != active.getGarment() && e.getValue() != null);
        drawButton(image, Palette.OUTFIT_BTN_LEFT, Palette.PREVIEW_BTN_TOP,
                Palette.OUTFIT_BTN_WIDTH, Palette.PREVIEW_BTN_HEIGHT,
                "LAYERS", hasExtra ? SELECTED : BUTTON);
        drawButton(image, Palette.TESTFIT_BTN_LEFT, Palette.PREVIEW_BTN_TOP,
                Palette.TESTFIT_BTN_WIDTH, Palette.PREVIEW_BTN_HEIGHT,
                "TEST FIT", BUTTON_ACCENT);

        return image;
    }

    private static void drawHumanoid(
            int[] img, int ox, int oy, int scale, boolean back,
            Painting active, Map<Garment, int[]> outfit, int[] skin64, boolean showOutfit
    ) {
        int[] hat = pixelsFor(Garment.HAT, active, outfit, showOutfit);
        int[] shirt = pixelsFor(Garment.SHIRT, active, outfit, showOutfit);
        int[] pants = pixelsFor(Garment.PANTS, active, outfit, showOutfit);
        int[] boots = pixelsFor(Garment.BOOTS, active, outfit, showOutfit);

        // 1. Head: 8x8 at body x=4..11, y=0..7
        int headU = back ? 24 : 8;
        for (int py = 0; py < 8; py++) {
            for (int px = 0; px < 8; px++) {
                int c = SkinCache.sampleForArmorUv(skin64, headU + px, 8 + py, false);
                c = over(c, sampleTex(hat, headU + px, 8 + py));
                rect(img, ox + (4 + px) * scale, oy + py * scale, scale, scale, c);
            }
        }

        // 2. Torso: 8x12 at body x=4..11, y=8..19
        int torsoU = back ? 32 : 20;
        for (int py = 0; py < 12; py++) {
            for (int px = 0; px < 8; px++) {
                int c = SkinCache.sampleForArmorUv(skin64, torsoU + px, 20 + py, false);
                if (py >= 7) {
                    c = over(c, sampleTex(pants, torsoU + px, 20 + py)); // Leggings waist (rows 27..31)
                }
                c = over(c, sampleTex(shirt, torsoU + px, 20 + py));
                rect(img, ox + (4 + px) * scale, oy + (8 + py) * scale, scale, scale, c);
            }
        }

        // 3. Viewer-Left Arm (body x=0..3, y=8..19) & Viewer-Right Arm (body x=12..15, y=8..19)
        // Front view: viewer-left is character's Right Arm (!leftLimb), viewer-right is character's Left Arm (mirrored)
        // Back view:  viewer-left is character's Left Arm (mirrored), viewer-right is character's Right Arm (!leftLimb)
        int armU = back ? 52 : 44;
        drawLimb(img, ox, oy + 8 * scale, scale, armU, 20, back, skin64, shirt, null);
        drawLimb(img, ox + 12 * scale, oy + 8 * scale, scale, armU, 20, !back, skin64, shirt, null);

        // 4. Viewer-Left Leg (body x=4..7, y=20..31) & Viewer-Right Leg (body x=8..11, y=20..31)
        int legU = back ? 12 : 4;
        drawLimb(img, ox + 4 * scale, oy + 20 * scale, scale, legU, 20, back, skin64, pants, boots);
        drawLimb(img, ox + 8 * scale, oy + 20 * scale, scale, legU, 20, !back, skin64, pants, boots);
    }

    private static void drawLimb(
            int[] img, int sx, int sy, int scale, int u0, int v0, boolean mirroredLimb,
            int[] skin64, int[] primary, int[] secondary
    ) {
        for (int py = 0; py < 12; py++) {
            for (int px = 0; px < 4; px++) {
                int armorDx = mirroredLimb ? (3 - px) : px;
                int skinDx = px;
                int c = SkinCache.sampleForArmorUv(skin64, u0 + skinDx, v0 + py, mirroredLimb);
                c = over(c, sampleTex(primary, u0 + armorDx, v0 + py));
                c = over(c, sampleTex(secondary, u0 + armorDx, v0 + py));
                rect(img, sx + px * scale, sy + py * scale, scale, scale, c);
            }
        }
    }

    private static int[] pixelsFor(Garment slot, Painting active, Map<Garment, int[]> outfit, boolean showOutfit) {
        if (active.getGarment() == slot) return active.rawPixels();
        if (!showOutfit || outfit == null) return null;
        return outfit.get(slot);
    }

    private static int sampleTex(int[] tex64x32, int u, int v) {
        if (tex64x32 == null || u < 0 || u >= 64 || v < 0 || v >= 32) return 0;
        return tex64x32[v * 64 + u];
    }

    private static int over(int below, int above) {
        return (above >>> 24) >= 128 ? (0xFF000000 | (above & 0xFFFFFF)) : below;
    }

    private static void drawAccessoryIconCard(int[] img, int ox, int oy, int scale, Painting active) {
        int[] raw = active.rawPixels();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int argb = raw[y * 64 + x];
                int c = (argb >>> 24) >= 128
                        ? (0xFF000000 | (argb & 0xFFFFFF))
                        : CHECKER[(x + y) & 1];
                rect(img, ox + x * scale, oy + y * scale, scale, scale, c);
            }
        }
    }

    private static void overlayAccessoryOnBody(int[] img, int ox, int oy, int scale, Painting active) {
        int[] raw = active.rawPixels();
        // Downsample 16x16 sprite 2:1 onto an 8x8 body anchor on the front/back mannequin
        int anchorBodyX = switch (active.getGarment()) {
            case WRIST -> 0;
            case PIN -> 8;
            default -> 4;
        };
        int anchorBodyY = switch (active.getGarment()) {
            case FACE -> 1;
            case NECK, BACK, PIN -> 8;
            case WRIST, FINGER -> 15;
            default -> 8;
        };
        int targetSize = (active.getGarment() == Garment.WRIST || active.getGarment() == Garment.FINGER
                || active.getGarment() == Garment.PIN) ? 4 : 8;
        int step = 16 / targetSize;
        for (int gy = 0; gy < targetSize; gy++) {
            for (int gx = 0; gx < targetSize; gx++) {
                int sample = 0;
                for (int dy = 0; dy < step && sample == 0; dy++) {
                    for (int dx = 0; dx < step; dx++) {
                        int cand = raw[(gy * step + dy) * 64 + (gx * step + dx)];
                        if ((cand >>> 24) >= 128) {
                            sample = 0xFF000000 | (cand & 0xFFFFFF);
                            break;
                        }
                    }
                }
                if (sample != 0) {
                    rect(img, ox + (anchorBodyX + gx) * scale, oy + (anchorBodyY + gy) * scale, scale, scale, sample);
                }
            }
        }
    }

    // =========================================================================
    // MAP 1 (CENTER): UV PAINTING CANVAS + FAINT SKIN GUIDE + CURSOR HIGHLIGHT
    // =========================================================================

    public static int[] canvas(Painting painting) {
        return canvas(painting, SkinCache.DEFAULT_SKIN, null, null, Palette.Button.DRAW, 1, false, Palette.BLACK);
    }

    public static int[] canvas(
            Painting painting,
            int[] skin64,
            Garment.Spot hover,
            Garment.Spot anchor,
            Palette.Button tool,
            int brushSize,
            boolean mirror,
            int activeColor
    ) {
        Garment garment = painting.getGarment();
        int[] image = blank();

        for (var p : garment.panels) {
            outline(image, p, p.x(), p.y());
            if (!p.label().isEmpty()) text(image, p.label(), p.x(), p.y() - 7, INK);
        }
        for (var c : garment.copies) outline(image, garment.panels.get(c.panel()), c.x(), c.y());
        for (var caption : garment.captions) text(image, caption.text(), caption.x(), caption.y(), MUTED_INK);

        // Fill UV boxes: painted pixel or faint player-skin + checkerboard transparency guide
        boolean accessoryCanvas = garment.isAccessory();
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                Garment.Spot spot = garment.spotAt(x, y);
                if (spot == null) continue;
                int color = painting.get(spot);
                if (color != Painting.CLEAR) {
                    image[y * SIZE + x] = 0xFF000000 | (color & 0xFFFFFF);
                } else if (accessoryCanvas) {
                    image[y * SIZE + x] = CHECKER[(spot.tx() + spot.ty()) & 1];
                } else {
                    int checker = CHECKER[((x / 2) + (y / 2)) & 1];
                    int skin = SkinCache.sampleForArmorUv(skin64, spot.u(), spot.v(), spot.mirroredCopy());
                    image[y * SIZE + x] = blend(checker, skin, 0.42f);
                }
            }
        }

        // Live shape rubber-band preview when anchoring LINE or RECT
        if (anchor != null && (tool == Palette.Button.LINE || tool == Palette.Button.RECT)) {
            Garment.Spot end = (hover != null && hover.panel().equals(anchor.panel())) ? hover : anchor;
            drawShapePreview(image, anchor.panel(), anchor.tx(), anchor.ty(), end.tx(), end.ty(),
                    tool == Palette.Button.RECT, brushSize, mirror, activeColor);
        } else if (hover != null) {
            // Live cursor brush footprint highlight
            highlightFootprint(image, garment, hover.panel(), hover.tx(), hover.ty(), brushSize);
            if (mirror && hover.panel().mirrorable()) {
                highlightFootprint(image, garment, hover.panel(), hover.panel().w() - 1 - hover.tx(), hover.ty(), brushSize);
            }
        }

        return image;
    }

    private static void drawShapePreview(
            int[] image, Garment.Panel p, int x0, int y0, int x1, int y1,
            boolean isRect, int size, boolean mirror, int color
    ) {
        if (isRect) {
            int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
            int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
            for (int x = minX; x <= maxX; x++) {
                previewDab(image, p, x, minY, size, mirror, color);
                previewDab(image, p, x, maxY, size, mirror, color);
            }
            for (int y = minY; y <= maxY; y++) {
                previewDab(image, p, minX, y, size, mirror, color);
                previewDab(image, p, maxX, y, size, mirror, color);
            }
        } else {
            int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
            int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
            int err = dx + dy, cx = x0, cy = y0;
            while (true) {
                previewDab(image, p, cx, cy, size, mirror, color);
                if (cx == x1 && cy == y1) break;
                int e2 = 2 * err;
                if (e2 >= dy) { err += dy; cx += sx; }
                if (e2 <= dx) { err += dx; cy += sy; }
            }
        }
    }

    private static void previewDab(int[] image, Garment.Panel p, int tx, int ty, int size, boolean mirror, int color) {
        tintPanelBox(image, p, p.x(), p.y(), tx, ty, size, color);
        if (mirror && p.mirrorable()) {
            tintPanelBox(image, p, p.x(), p.y(), p.w() - 1 - tx, ty, size, color);
        }
    }

    private static void tintPanelBox(int[] image, Garment.Panel p, int bx, int by, int tx, int ty, int size, int color) {
        int left = Math.max(0, tx - (size - 1) / 2);
        int top = Math.max(0, ty - (size - 1) / 2);
        int right = Math.min(p.w(), tx - (size - 1) / 2 + size);
        int bot = Math.min(p.h(), ty - (size - 1) / 2 + size);
        if (left >= right || top >= bot) return;
        int sx = bx + left * p.scale();
        int sy = by + top * p.scale();
        int sw = (right - left) * p.scale();
        int sh = (bot - top) * p.scale();
        for (int y = sy; y < sy + sh; y++) {
            for (int x = sx; x < sx + sw; x++) {
                image[y * SIZE + x] = blend(image[y * SIZE + x], color, 0.70f);
            }
        }
        hollowRect(image, sx, sy, sw, sh, CURSOR_LIGHT);
    }

    private static void highlightFootprint(int[] image, Garment garment, Garment.Panel p, int tx, int ty, int size) {
        highlightInBox(image, p, p.x(), p.y(), tx, ty, size);
        for (int i = 0; i < garment.copies.size(); i++) {
            Garment.Copy c = garment.copies.get(i);
            if (garment.panels.get(c.panel()).equals(p)) {
                highlightInBox(image, p, c.x(), c.y(), p.w() - 1 - tx, ty, size);
            }
        }
    }

    private static void highlightInBox(int[] image, Garment.Panel p, int bx, int by, int tx, int ty, int size) {
        int left = Math.max(0, tx - (size - 1) / 2);
        int top = Math.max(0, ty - (size - 1) / 2);
        int right = Math.min(p.w(), tx - (size - 1) / 2 + size);
        int bot = Math.min(p.h(), ty - (size - 1) / 2 + size);
        if (left >= right || top >= bot) return;
        int sx = bx + left * p.scale();
        int sy = by + top * p.scale();
        int sw = (right - left) * p.scale();
        int sh = (bot - top) * p.scale();
        int sample = image[sy * SIZE + sx];
        int lum = (((sample >> 16) & 255) * 3 + ((sample >> 8) & 255) * 6 + (sample & 255)) / 10;
        hollowRect(image, sx, sy, sw, sh, lum > 150 ? CURSOR_DARK : CURSOR_LIGHT);
    }

    // =========================================================================
    // MAP 2 (RIGHT): SWATCHES + #HEX / CUSTOM BAR + TOOL DECK
    // =========================================================================

    public static int[] palette(int color, int[] customColors, Palette.Button tool, int size, boolean mirror) {
        int[] image = blank();

        // 1. Top 16x8 MapPalette swatches
        for (int i = 0; i < Palette.COLORS.length; i++) {
            int x = (i % Palette.COLUMNS) * Palette.SWATCH_WIDTH;
            int y = (i / Palette.COLUMNS) * Palette.SWATCH_HEIGHT;
            boolean selected = Palette.COLORS[i] == color;
            drawSwatch(image, x, y, Palette.SWATCH_WIDTH, Palette.SWATCH_HEIGHT, Palette.COLORS[i], selected);
        }

        // 2. Middle #HEX button + 8 custom/recent 24-bit RGB slots
        drawButton(image, Palette.HEX_BTN_LEFT, Palette.HEX_TOP, Palette.HEX_BTN_WIDTH, Palette.HEX_HEIGHT, "#HEX", BUTTON_ACCENT);
        for (int i = 0; i < Palette.CUSTOM_SLOTS; i++) {
            int c = (customColors != null && i < customColors.length) ? customColors[i] : Palette.BLACK;
            int x = Palette.CUSTOM_START_X + i * Palette.CUSTOM_SLOT_STRIDE;
            drawSwatch(image, x, Palette.HEX_TOP, Palette.CUSTOM_SLOT_WIDTH, Palette.HEX_HEIGHT, c, c == color);
        }

        // 3. Bottom 4x3 Tool & Action Buttons
        for (Palette.Button btn : Palette.Button.values()) {
            int x = (btn.ordinal() % 4) * Palette.BUTTON_WIDTH;
            int y = Palette.BUTTONS_TOP + (btn.ordinal() / 4) * Palette.BUTTON_HEIGHT;
            boolean selected = (btn == tool) || (btn == Palette.Button.SYM && mirror);
            String label = (btn == Palette.Button.SIZE) ? ("SZ " + size) : btn.name();
            int bg = selected ? SELECTED : (btn == Palette.Button.MAKE ? BUTTON_ACCENT : BUTTON);
            drawButton(image, x + 1, y + 1, Palette.BUTTON_WIDTH - 2, Palette.BUTTON_HEIGHT - 2, label, bg);
        }
        return image;
    }

    private static void drawSwatch(int[] image, int x, int y, int w, int h, int swatchColor, boolean selected) {
        rect(image, x, y, w, h, selected ? INK : BACKGROUND);
        if (selected) rect(image, x + 1, y + 1, w - 2, h - 2, OUTLINE);
        int edge = selected ? 2 : 1;
        rect(image, x + edge, y + edge, w - edge * 2, h - edge * 2, 0xFF000000 | (swatchColor & 0xFFFFFF));
    }

    private static void drawButton(int[] image, int x, int y, int w, int h, String label, int bg) {
        rect(image, x, y, w, h, OUTLINE);
        rect(image, x + 1, y + 1, w - 2, h - 2, bg);
        int textW = label.length() * 4 - 1;
        int tx = x + Math.max(2, (w - textW) / 2);
        int ty = y + Math.max(2, (h - 5) / 2);
        text(image, label, tx, ty, INK);
    }

    private static int blend(int c1, int c2, float weight2) {
        float w1 = 1.0f - weight2;
        int r = Math.round(((c1 >> 16) & 255) * w1 + ((c2 >> 16) & 255) * weight2);
        int g = Math.round(((c1 >> 8) & 255) * w1 + ((c2 >> 8) & 255) * weight2);
        int b = Math.round((c1 & 255) * w1 + (c2 & 255) * weight2);
        return 0xFF000000 | (Math.clamp(r, 0, 255) << 16) | (Math.clamp(g, 0, 255) << 8) | Math.clamp(b, 0, 255);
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
        int x0 = Math.max(0, left), x1 = Math.min(SIZE, left + w);
        int y0 = Math.max(0, top), y1 = Math.min(SIZE, top + h);
        if (x0 >= x1 || y0 >= y1) return;
        for (int y = y0; y < y1; y++) {
            Arrays.fill(image, y * SIZE + x0, y * SIZE + x1, color);
        }
    }

    private static void hollowRect(int[] image, int left, int top, int w, int h, int color) {
        rect(image, left, top, w, 1, color);
        rect(image, left, top + h - 1, w, 1, color);
        rect(image, left, top, 1, h, color);
        rect(image, left + w - 1, top, 1, h, color);
    }

    private static void text(int[] image, String text, int x, int y, int color) {
        for (char raw : text.toCharArray()) {
            char c = Character.toUpperCase(raw);
            int[] rows = FONT.get(c);
            if (rows != null) {
                for (int ry = 0; ry < 5; ry++) {
                    int py = y + ry;
                    if (py < 0 || py >= SIZE) continue;
                    for (int rx = 0; rx < 3; rx++) {
                        int px = x + rx;
                        if (px >= 0 && px < SIZE && (rows[ry] & (4 >> rx)) != 0) {
                            image[py * SIZE + px] = color;
                        }
                    }
                }
            }
            x += 4;
        }
    }
}
