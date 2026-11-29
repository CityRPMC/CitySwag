package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.UvRegion;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.util.Map;

/**
 * Renders the 128x128 ArtMap-style UV drawing canvas onto the easel's MapView.
 * Uses a dirty flag so redraws only happen when the designer paints or changes tools.
 */
public class EaselRenderer extends MapRenderer {
    private static final Color BG_STUDIO = new Color(22, 25, 34);
    private static final Color PANEL_BORDER = new Color(78, 88, 112);
    private static final Color CHECKER_A = new Color(42, 46, 57);
    private static final Color CHECKER_B = new Color(34, 38, 48);
    private static final Color MIRROR_GUIDE = new Color(250, 204, 21);
    private static final Color STATUS_BG = new Color(15, 17, 24);
    private static final Color LABEL_COLOR = new Color(205, 214, 232);

    private final StudioSession session;
    private volatile boolean dirty = true;

    // Compact 3x5 bitmap font for crisp UV panel labels
    private static final Map<Character, int[]> MINI_FONT = Map.ofEntries(
            Map.entry('A', new int[]{0b010, 0b101, 0b111, 0b101, 0b101}),
            Map.entry('B', new int[]{0b110, 0b101, 0b110, 0b101, 0b110}),
            Map.entry('C', new int[]{0b011, 0b100, 0b100, 0b100, 0b011}),
            Map.entry('D', new int[]{0b110, 0b101, 0b101, 0b101, 0b110}),
            Map.entry('E', new int[]{0b111, 0b100, 0b110, 0b100, 0b111}),
            Map.entry('F', new int[]{0b111, 0b100, 0b110, 0b100, 0b100}),
            Map.entry('G', new int[]{0b011, 0b100, 0b101, 0b101, 0b011}),
            Map.entry('H', new int[]{0b101, 0b101, 0b111, 0b101, 0b101}),
            Map.entry('I', new int[]{0b111, 0b010, 0b010, 0b010, 0b111}),
            Map.entry('J', new int[]{0b001, 0b001, 0b001, 0b101, 0b010}),
            Map.entry('K', new int[]{0b101, 0b101, 0b110, 0b101, 0b101}),
            Map.entry('L', new int[]{0b100, 0b100, 0b100, 0b100, 0b111}),
            Map.entry('M', new int[]{0b101, 0b111, 0b101, 0b101, 0b101}),
            Map.entry('N', new int[]{0b110, 0b101, 0b101, 0b101, 0b101}),
            Map.entry('O', new int[]{0b010, 0b101, 0b101, 0b101, 0b010}),
            Map.entry('P', new int[]{0b110, 0b101, 0b110, 0b100, 0b100}),
            Map.entry('R', new int[]{0b110, 0b101, 0b110, 0b101, 0b101}),
            Map.entry('S', new int[]{0b011, 0b100, 0b010, 0b001, 0b110}),
            Map.entry('T', new int[]{0b111, 0b010, 0b010, 0b010, 0b010}),
            Map.entry('U', new int[]{0b101, 0b101, 0b101, 0b101, 0b111}),
            Map.entry('V', new int[]{0b101, 0b101, 0b101, 0b101, 0b010}),
            Map.entry('W', new int[]{0b101, 0b101, 0b101, 0b111, 0b101}),
            Map.entry('X', new int[]{0b101, 0b101, 0b010, 0b101, 0b101}),
            Map.entry('Y', new int[]{0b101, 0b101, 0b010, 0b010, 0b010}),
            Map.entry('-', new int[]{0b000, 0b000, 0b111, 0b000, 0b000}),
            Map.entry('1', new int[]{0b010, 0b110, 0b010, 0b010, 0b111}),
            Map.entry('2', new int[]{0b110, 0b001, 0b010, 0b100, 0b111})
    );

    public EaselRenderer(StudioSession session) {
        super(true);
        this.session = session;
    }

    public void markDirty() {
        this.dirty = true;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        if (!dirty) return;
        if (!player.getUniqueId().equals(session.getDesignerUuid())) return;
        dirty = false;

        ClothingDesign design = session.getDesign();

        // 1. Studio background
        for (int y = 0; y < 114; y++) {
            for (int x = 0; x < 128; x++) {
                canvas.setPixelColor(x, y, BG_STUDIO);
            }
        }

        // 2. Render each zoomed-in UV region
        for (UvRegion region : design.getSlot().getRegions()) {
            drawRegionBorder(canvas, region);
            drawMiniText(canvas, region.label(), region.canvasX(), Math.max(1, region.canvasY() - 7), LABEL_COLOR);

            int scale = region.pixelScale();
            for (int ly = 0; ly < region.uvHeight(); ly++) {
                for (int lx = 0; lx < region.uvWidth(); lx++) {
                    int argb = design.getPixel(region.uvX() + lx, region.uvY() + ly);
                    int alpha = (argb >>> 24) & 0xFF;
                    Color cellColor = alpha >= 128
                            ? new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF)
                            : (((lx + ly) & 1) == 0 ? CHECKER_A : CHECKER_B);

                    int baseX = region.canvasX() + lx * scale;
                    int baseY = region.canvasY() + ly * scale;
                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) {
                            setSafe(canvas, baseX + sx, baseY + sy, cellColor);
                        }
                    }
                }
            }

            // Mirror center line indicator
            if (session.isMirrorEnabled() && region.mirrorable()) {
                int midX = region.canvasX() + region.canvasWidth() / 2;
                for (int my = region.canvasY(); my < region.canvasY() + region.canvasHeight(); my += 2) {
                    setSafe(canvas, midX, my, MIRROR_GUIDE);
                }
            }
        }

        // 3. Bottom status bar (y = 114..127)
        for (int y = 114; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                canvas.setPixelColor(x, y, y == 114 ? PANEL_BORDER : STATUS_BG);
            }
        }

        // Active color swatch box
        int rgb = session.getActiveColorRgb();
        Color activeColor = new Color((rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF);
        for (int y = 117; y <= 124; y++) {
            for (int x = 4; x <= 15; x++) {
                boolean border = (y == 117 || y == 124 || x == 4 || x == 15);
                canvas.setPixelColor(x, y, border ? Color.WHITE : activeColor);
            }
        }

        // Tool + Mirror status text
        String toolTag = switch (session.getActiveTool()) {
            case BRUSH_1 -> "BRUSH 1";
            case BRUSH_2 -> "BRUSH 2";
            case FILL -> "FILL";
            case EYEDROPPER -> "PICK";
            case ERASER -> "ERASE";
        };
        drawMiniText(canvas, toolTag, 20, 118, Color.WHITE);
        drawMiniText(canvas, session.isMirrorEnabled() ? "SYM ON" : "SYM OFF", 82, 118,
                session.isMirrorEnabled() ? MIRROR_GUIDE : PANEL_BORDER);
    }

    private void drawRegionBorder(MapCanvas canvas, UvRegion r) {
        int x0 = r.canvasX() - 1;
        int y0 = r.canvasY() - 1;
        int x1 = r.canvasX() + r.canvasWidth();
        int y1 = r.canvasY() + r.canvasHeight();
        for (int x = x0; x <= x1; x++) {
            setSafe(canvas, x, y0, PANEL_BORDER);
            setSafe(canvas, x, y1, PANEL_BORDER);
        }
        for (int y = y0; y <= y1; y++) {
            setSafe(canvas, x0, y, PANEL_BORDER);
            setSafe(canvas, x1, y, PANEL_BORDER);
        }
    }

    private void drawMiniText(MapCanvas canvas, String text, int startX, int startY, Color color) {
        int cursorX = startX;
        String upper = text.toUpperCase();
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            int[] glyph = MINI_FONT.get(c);
            if (glyph != null) {
                for (int row = 0; row < 5; row++) {
                    int bits = glyph[row];
                    for (int col = 0; col < 3; col++) {
                        if (((bits >> (2 - col)) & 1) == 1) {
                            setSafe(canvas, cursorX + col, startY + row, color);
                        }
                    }
                }
            }
            cursorX += 4;
        }
    }

    private void setSafe(MapCanvas canvas, int x, int y, Color color) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) {
            canvas.setPixelColor(x, y, color);
        }
    }
}
