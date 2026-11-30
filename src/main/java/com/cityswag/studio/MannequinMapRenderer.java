package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;
import java.util.UUID;

/**
 * Seamless 128x128 Front+Back mannequin renderer backed by a raw byte[16384] buffer
 * for instant PacketEvents WrapperPlayServerMapData pushing.
 */
public class MannequinMapRenderer extends MapRenderer {
    private static final Color BG_TOP = new Color(28, 33, 46);
    private static final Color BG_BOTTOM = new Color(18, 21, 30);
    private static final Color PEDESTAL = new Color(48, 54, 72);
    private static final Color PEDESTAL_TOP = new Color(68, 76, 100);
    private static final Color BORDER = new Color(86, 98, 128);

    private static final Color WOOD_HEAD = new Color(216, 176, 134);
    private static final Color WOOD_BODY = new Color(200, 158, 116);
    private static final Color WOOD_SHADE = new Color(168, 128, 90);
    private static final Color WOOD_JOINT = new Color(140, 102, 68);
    private static final Color OUTLINE = new Color(34, 30, 28);
    private static final Color LABEL = new Color(220, 228, 245);

    private final UUID viewerUuid;
    private final ClothingDesign design;
    private final byte[] buffer = new byte[128 * 128];
    private volatile boolean dirty = true;

    public MannequinMapRenderer(UUID viewerUuid, ClothingDesign design) {
        super(true);
        this.viewerUuid = viewerUuid;
        this.design = design;
    }

    public void markDirty() {
        this.dirty = true;
    }

    public byte[] renderBuffer() {
        byte bgTop = MapPacketSender.matchColor(BG_TOP);
        byte bgBot = MapPacketSender.matchColor(BG_BOTTOM);
        byte ped = MapPacketSender.matchColor(PEDESTAL);
        byte pedTop = MapPacketSender.matchColor(PEDESTAL_TOP);
        byte border = MapPacketSender.matchColor(BORDER);
        byte lbl = MapPacketSender.matchColor(LABEL);

        for (int y = 0; y < 128; y++) {
            byte rowBg = y < 96 ? bgTop : bgBot;
            int row = y * 128;
            for (int x = 0; x < 128; x++) {
                boolean b = (x == 0 || x == 127 || y == 0 || y == 127);
                buffer[row + x] = b ? border : rowBg;
            }
        }

        for (int y = 8; y < 116; y += 2) buffer[y * 128 + 64] = ped;

        fillRect(10, 108, 44, 6, ped);
        fillRect(12, 106, 40, 2, pedTop);
        fillRect(74, 108, 44, 6, ped);
        fillRect(76, 106, 40, 2, pedTop);

        drawMannequin(8, 10, 3, false);
        drawMannequin(72, 10, 3, true);

        EaselRenderer.drawMiniTextBuffer(buffer, "FRONT", 22, 118, lbl);
        EaselRenderer.drawMiniTextBuffer(buffer, "BACK", 88, 118, lbl);

        dirty = false;
        return buffer;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        if (!dirty) return;
        if (viewerUuid != null && !player.getUniqueId().equals(viewerUuid)) return;
        byte[] data = renderBuffer();
        for (int y = 0; y < 128; y++) {
            int row = y * 128;
            for (int x = 0; x < 128; x++) {
                canvas.setPixel(x, y, data[row + x]);
            }
        }
    }

    private void drawMannequin(int ox, int oy, int s, boolean back) {
        GarmentSlot slot = design.getSlot();
        byte wHead = MapPacketSender.matchColor(WOOD_HEAD);
        byte wBody = MapPacketSender.matchColor(WOOD_BODY);
        byte wShade = MapPacketSender.matchColor(WOOD_SHADE);
        byte wJoint = MapPacketSender.matchColor(WOOD_JOINT);
        byte out = MapPacketSender.matchColor(OUTLINE);

        drawBodyBox(ox, oy, 4, 0, 8, 8, s, wHead, wShade, out);
        drawBodyBox(ox, oy, 0, 8, 4, 12, s, wBody, wShade, out);
        drawBodyBox(ox, oy, 4, 8, 8, 12, s, wBody, wJoint, out);
        drawBodyBox(ox, oy, 12, 8, 4, 12, s, wBody, wShade, out);
        drawBodyBox(ox, oy, 4, 20, 4, 12, s, wBody, wShade, out);
        drawBodyBox(ox, oy, 8, 20, 4, 12, s, wBody, wShade, out);

        if (!back) {
            fillRect(ox + 5 * s, oy + 3 * s, s, s, wJoint);
            fillRect(ox + 10 * s, oy + 3 * s, s, s, wJoint);
        }

        switch (slot) {
            case HELMET -> blitUv(back ? 24 : 8, 8, 8, 8, ox + 4 * s, oy, s, false);
            case CHESTPLATE -> {
                blitUv(back ? 32 : 20, 20, 8, 12, ox + 4 * s, oy + 8 * s, s, false);
                blitUv(back ? 52 : 44, 20, 4, 12, ox, oy + 8 * s, s, false);
                blitUv(back ? 52 : 44, 20, 4, 12, ox + 12 * s, oy + 8 * s, s, true);
            }
            case LEGGINGS -> {
                blitUv(back ? 32 : 20, 27, 8, 5, ox + 4 * s, oy + 15 * s, s, false);
                blitUv(back ? 12 : 4, 20, 4, 12, ox + 4 * s, oy + 20 * s, s, false);
                blitUv(back ? 12 : 4, 20, 4, 12, ox + 8 * s, oy + 20 * s, s, true);
            }
            case BOOTS -> {
                blitUv(back ? 12 : 4, 25, 4, 7, ox + 4 * s, oy + 25 * s, s, false);
                blitUv(back ? 12 : 4, 25, 4, 7, ox + 8 * s, oy + 25 * s, s, true);
            }
        }
    }

    private void drawBodyBox(int ox, int oy, int gx, int gy, int gw, int gh, int s, byte base, byte edge, byte out) {
        int px = ox + gx * s, py = oy + gy * s, pw = gw * s, ph = gh * s;
        for (int x = px - 1; x <= px + pw; x++) {
            setBuf(x, py - 1, out);
            setBuf(x, py + ph, out);
        }
        for (int y = py - 1; y <= py + ph; y++) {
            setBuf(px - 1, y, out);
            setBuf(px + pw, y, out);
        }
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < pw; x++) {
                setBuf(px + x, py + y, (x >= pw - 2 || y >= ph - 2) ? edge : base);
            }
        }
    }

    private void blitUv(int uvX, int uvY, int w, int h, int destX, int destY, int s, boolean mirrorX) {
        for (int ly = 0; ly < h; ly++) {
            for (int lx = 0; lx < w; lx++) {
                int sx = mirrorX ? (w - 1 - lx) : lx;
                int argb = design.getPixel(uvX + sx, uvY + ly);
                if (((argb >>> 24) & 0xFF) < 128) continue;
                byte col = MapPacketSender.matchColor((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
                fillRect(destX + lx * s, destY + ly * s, s, s, col);
            }
        }
    }

    private void fillRect(int x, int y, int w, int h, byte c) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) setBuf(x + dx, y + dy, c);
        }
    }

    private void setBuf(int x, int y, byte c) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) buffer[y * 128 + x] = c;
    }
}
