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
 * Renders the 128x128 UV drawing canvas into a raw byte[16384] buffer for instant
 * PacketEvents WrapperPlayServerMapData pushing (plus Bukkit MapCanvas fallback).
 */
public class EaselRenderer extends MapRenderer {
    private static final Color BG_STUDIO = new Color(22, 25, 34);
    private static final Color PANEL_BORDER = new Color(96, 110, 140);
    private static final Color CHECKER_A = new Color(54, 60, 74);
    private static final Color CHECKER_B = new Color(42, 47, 60);
    private static final Color MIRROR_GUIDE = new Color(250, 204, 21);
    private static final Color ANCHOR_MARKER = new Color(56, 189, 248);
    private static final Color CURSOR_OUTER = new Color(255, 255, 255);
    private static final Color CURSOR_INNER = new Color(16, 18, 24);
    private static final Color STATUS_BG = new Color(15, 17, 24);
    private static final Color LABEL_COLOR = new Color(220, 228, 245);

    private final StudioSession session;
    private final byte[] buffer = new byte[128 * 128];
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

    public byte[] renderBuffer() {
        ClothingDesign design = session.getDesign();
        byte bg = MapPacketSender.matchColor(BG_STUDIO);
        byte border = MapPacketSender.matchColor(PANEL_BORDER);
        byte chkA = MapPacketSender.matchColor(CHECKER_A);
        byte chkB = MapPacketSender.matchColor(CHECKER_B);
        byte symCol = MapPacketSender.matchColor(MIRROR_GUIDE);
        byte anchorCol = MapPacketSender.matchColor(ANCHOR_MARKER);
        byte curOut = MapPacketSender.matchColor(CURSOR_OUTER);
        byte curIn = MapPacketSender.matchColor(CURSOR_INNER);
        byte statBg = MapPacketSender.matchColor(STATUS_BG);
        byte lblCol = MapPacketSender.matchColor(LABEL_COLOR);
        byte white = MapPacketSender.matchColor(Color.WHITE);

        for (int y = 0; y < 114; y++) {
            int row = y * 128;
            for (int x = 0; x < 128; x++) buffer[row + x] = bg;
        }

        int[] anchor = session.getShapeAnchorUv();
        int[] hoverUv = session.getHoverUv();
        UvRegion hoverRegion = session.getHoverRegion();
        boolean wideBrush = session.getActiveTool() == DrawTool.BRUSH_2;

        for (UvRegion region : design.getSlot().getRegions()) {
            drawRegionBorder(buffer, region, border);
            drawMiniTextBuffer(buffer, region.label(), region.canvasX(), Math.max(1, region.canvasY() - 7), lblCol);

            int scale = region.pixelScale();
            for (int ly = 0; ly < region.uvHeight(); ly++) {
                for (int lx = 0; lx < region.uvWidth(); lx++) {
                    int ux = region.uvX() + lx;
                    int uy = region.uvY() + ly;
                    int argb = design.getPixel(ux, uy);
                    byte cell = (((argb >>> 24) & 0xFF) >= 128)
                            ? MapPacketSender.matchColor((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF)
                            : (((lx + ly) & 1) == 0 ? chkA : chkB);

                    int baseX = region.canvasX() + lx * scale;
                    int baseY = region.canvasY() + ly * scale;
                    boolean isAnchor = anchor != null && anchor[0] == ux && anchor[1] == uy;

                    for (int sy = 0; sy < scale; sy++) {
                        for (int sx = 0; sx < scale; sx++) {
                            boolean edge = isAnchor && (sx == 0 || sy == 0 || sx == scale - 1 || sy == scale - 1);
                            setBuf(buffer, baseX + sx, baseY + sy, edge ? anchorCol : cell);
                        }
                    }
                }
            }

            if (session.isMirrorEnabled() && region.mirrorable()) {
                int midX = region.canvasX() + region.canvasWidth() / 2;
                for (int my = region.canvasY(); my < region.canvasY() + region.canvasHeight(); my += 2) {
                    setBuf(buffer, midX, my, symCol);
                }
            }

            if (hoverRegion == region && hoverUv != null) {
                int span = wideBrush ? 2 : 1;
                drawCursorBox(buffer, region, hoverUv[0], hoverUv[1], span, curOut, curIn);
                if (session.isMirrorEnabled() && region.mirrorable()) {
                    drawCursorBox(buffer, region, region.mirrorUvX(hoverUv[0]), hoverUv[1], 1, symCol, curIn);
                }
            }
        }

        for (int y = 114; y < 128; y++) {
            int row = y * 128;
            byte c = (y == 114) ? border : statBg;
            for (int x = 0; x < 128; x++) buffer[row + x] = c;
        }

        int rgb = session.getActiveColorRgb();
        byte activeCol = MapPacketSender.matchColor((rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF);
        for (int y = 117; y <= 124; y++) {
            for (int x = 4; x <= 15; x++) {
                boolean edge = (y == 117 || y == 124 || x == 4 || x == 15);
                buffer[y * 128 + x] = edge ? white : activeCol;
            }
        }

        drawMiniTextBuffer(buffer, session.getActiveTool().getShortTag(), 20, 118, white);
        drawMiniTextBuffer(buffer, session.isMirrorEnabled() ? "SYM ON" : "SYM OFF", 82, 118,
                session.isMirrorEnabled() ? symCol : border);

        dirty = false;
        return buffer;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        if (!dirty) return;
        if (!player.getUniqueId().equals(session.getDesignerUuid())) return;
        byte[] data = renderBuffer();
        for (int y = 0; y < 128; y++) {
            int row = y * 128;
            for (int x = 0; x < 128; x++) {
                canvas.setPixel(x, y, data[row + x]);
            }
        }
    }

    private void drawCursorBox(byte[] buf, UvRegion r, int ux, int uy, int span, byte outer, byte inner) {
        int scale = r.pixelScale();
        int lx = ux - r.uvX();
        int ly = uy - r.uvY();
        int x0 = r.canvasX() + lx * scale;
        int y0 = r.canvasY() + ly * scale;
        int w = Math.min(span, r.uvWidth() - lx) * scale;
        int h = Math.min(span, r.uvHeight() - ly) * scale;

        for (int dx = 0; dx < w; dx++) {
            setBuf(buf, x0 + dx, y0, outer);
            setBuf(buf, x0 + dx, y0 + h - 1, outer);
        }
        for (int dy = 0; dy < h; dy++) {
            setBuf(buf, x0, y0 + dy, outer);
            setBuf(buf, x0 + w - 1, y0 + dy, outer);
        }
        if (w >= 4 && h >= 4) setBuf(buf, x0 + 1, y0 + 1, inner);
    }

    private void drawRegionBorder(byte[] buf, UvRegion r, byte border) {
        int x0 = r.canvasX() - 1, y0 = r.canvasY() - 1;
        int x1 = r.canvasX() + r.canvasWidth(), y1 = r.canvasY() + r.canvasHeight();
        for (int x = x0; x <= x1; x++) {
            setBuf(buf, x, y0, border);
            setBuf(buf, x, y1, border);
        }
        for (int y = y0; y <= y1; y++) {
            setBuf(buf, x0, y, border);
            setBuf(buf, x1, y, border);
        }
    }

    public static void drawMiniTextBuffer(byte[] buf, String text, int startX, int startY, byte color) {
        int cursorX = startX;
        String upper = text.toUpperCase();
        for (int i = 0; i < upper.length(); i++) {
            int[] glyph = MINI_FONT.get(upper.charAt(i));
            if (glyph != null) {
                for (int row = 0; row < 5; row++) {
                    int bits = glyph[row];
                    for (int col = 0; col < 3; col++) {
                        if (((bits >> (2 - col)) & 1) == 1) {
                            setBuf(buf, cursorX + col, startY + row, color);
                        }
                    }
                }
            }
            cursorX += 4;
        }
    }

    private static void setBuf(byte[] buf, int x, int y, byte c) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) buf[y * 128 + x] = c;
    }
}
