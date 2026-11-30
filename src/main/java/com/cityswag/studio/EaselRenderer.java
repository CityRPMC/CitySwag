package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DrawTool;
import com.cityswag.model.UvRegion;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.util.Map;

/**
 * Renders the 128x128 UV drawing canvas with a live ArtMap-style hover cursor,
 * region labels, symmetry guide, and bottom tool/color status bar.
 */
public class EaselRenderer extends MapRenderer {
    private static final Color BG_STUDIO = new Color(22, 25, 34);
    private static final Color PANEL_BORDER = new Color(78, 88, 112);
    private static final Color CHECKER_A = new Color(46, 51, 64);
    private static final Color CHECKER_B = new Color(36, 40, 52);
    private static final Color MIRROR_GUIDE = new Color(250, 204, 21);
    private static final Color ANCHOR_MARKER = new Color(56, 189, 248);
    private static final Color CURSOR_OUTER = new Color(255, 255, 255);
    private static final Color CURSOR_INNER = new Color(16, 18, 24);
    private static final Color STATUS_BG = new Color(15, 17, 24);
    private static final Color LABEL_COLOR = new Color(210, 220, 238);

    private final StudioSession session;
    private volatile boolean dirty = true;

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

        for (int y = 0; y < 114; y++) {
            for (int x = 0; x < 128; x++) {
                canvas.setPixelColor(x, y, BG_STUDIO);
            }
        }

        int[] anchor = session.getShapeAnchorUv();
        int[] hoverUv = session.getHoverUv();
        UvRegion hoverRegion = session.getHoverRegion();
        boolean wideBrush = session.getActiveTool() == DrawTool.BRUSH_2;

        for (UvRegion region : design.getSlot().getRegions()) {
            drawRegionBorder(canvas, region);
            drawMiniTextStatic(canvas, region.label(), region.canvasX(), Math.max(1, region.canvasY() - 7), LABEL_COLOR);

            int scale = region.pixelScale();
            for (int ly = 0; ly < region.uvHeight(); ly++) {
                for (int lx = 0; lx < region.uvWidth(); lx++) {
                    int ux = region.uvX() + lx;
                    int uy = region.uvY() + ly;
                    int argb = design.getPixel(ux, uy);
                    int alpha = (argb >>> 24) & 0xFF;
                    Color cellColor = alpha >= 128
                            ? new Color((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF)
                            : (((lx + ly) & 1) == 0 ? CHECKER_A : CHECKER_B);

                    int baseX = region.canvasX() + lx * scale;
                    int baseY = region.canvasY() + ly * scale;
                    boolean isAnchor = anchor != null && anchor[0] == ux && anchor[1] == uy;

                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) {
                            boolean edge = isAnchor && (sx == 0 || sy == 0 || sx == scale - 1 || sy == scale - 1);
                            setSafe(canvas, baseX + sx, baseY + sy, edge ? ANCHOR_MARKER : cellColor);
                        }
                    }
                }
            }

            if (session.isMirrorEnabled() && region.mirrorable()) {
                int midX = region.canvasX() + region.canvasWidth() / 2;
                for (int my = region.canvasY(); my < region.canvasY() + region.canvasHeight(); my += 2) {
                    setSafe(canvas, midX, my, MIRROR_GUIDE);
                }
            }

            // Crisp live hover cursor outline on the aimed UV pixel (and mirrored twin!)
            if (hoverRegion == region && hoverUv != null) {
                int span = wideBrush ? 2 : 1;
                drawCursorBox(canvas, region, hoverUv[0], hoverUv[1], span, CURSOR_OUTER);
                if (session.isMirrorEnabled() && region.mirrorable()) {
                    drawCursorBox(canvas, region, region.mirrorUvX(hoverUv[0]), hoverUv[1], 1, MIRROR_GUIDE);
                }
            }
        }

        // Bottom studio status bar
        for (int y = 114; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                canvas.setPixelColor(x, y, y == 114 ? PANEL_BORDER : STATUS_BG);
            }
        }

        int rgb = session.getActiveColorRgb();
        Color activeColor = new Color((rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF);
        for (int y = 117; y <= 124; y++) {
            for (int x = 4; x <= 15; x++) {
                boolean border = (y == 117 || y == 124 || x == 4 || x == 15);
                canvas.setPixelColor(x, y, border ? Color.WHITE : activeColor);
            }
        }

        drawMiniTextStatic(canvas, session.getActiveTool().getShortTag(), 20, 118, Color.WHITE);
        drawMiniTextStatic(canvas, session.isMirrorEnabled() ? "SYM ON" : "SYM OFF", 82, 118,
                session.isMirrorEnabled() ? MIRROR_GUIDE : PANEL_BORDER);
    }

    private void drawCursorBox(MapCanvas canvas, UvRegion r, int ux, int uy, int span, Color color) {
        int scale = r.pixelScale();
        int lx = ux - r.uvX();
        int ly = uy - r.uvY();
        int x0 = r.canvasX() + lx * scale;
        int y0 = r.canvasY() + ly * scale;
        int w = Math.min(span, r.uvWidth() - lx) * scale;
        int h = Math.min(span, r.uvHeight() - ly) * scale;

        for (int dx = 0; dx < w; dx++) {
            setSafe(canvas, x0 + dx, y0, color);
            setSafe(canvas, x0 + dx, y0 + h - 1, color);
        }
        for (int dy = 0; dy < h; dy++) {
            setSafe(canvas, x0, y0 + dy, color);
            setSafe(canvas, x0 + w - 1, y0 + dy, color);
        }
        if (w >= 4 && h >= 4) {
            setSafe(canvas, x0 + 1, y0 + 1, CURSOR_INNER);
        }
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

    public static void drawMiniTextStatic(MapCanvas canvas, String text, int startX, int startY, Color color) {
        int cursorX = startX;
        String upper = text.toUpperCase();
        for (int i = 0; i < upper.length(); i++) {
            int[] glyph = MINI_FONT.get(upper.charAt(i));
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

    private static void setSafe(MapCanvas canvas, int x, int y, Color color) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) {
            canvas.setPixelColor(x, y, color);
        }
    }
}
