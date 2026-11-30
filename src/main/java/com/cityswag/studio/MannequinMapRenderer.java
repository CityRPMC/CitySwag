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
 * Seamless 128x128 MapCanvas live mannequin preview renderer.
 * Draws crisp Front and Back humanoid mannequin views wearing the designer's live
 * pixel art with zero grid gaps and subtle 3D studio shading.
 */
public class MannequinMapRenderer extends MapRenderer {
    private static final Color BG_TOP = new Color(26, 30, 42);
    private static final Color BG_BOTTOM = new Color(18, 21, 30);
    private static final Color PEDESTAL = new Color(46, 52, 68);
    private static final Color PEDESTAL_TOP = new Color(64, 72, 94);
    private static final Color BORDER = new Color(72, 82, 108);

    // Warm wooden studio mannequin tones
    private static final Color WOOD_HEAD = new Color(214, 174, 132);
    private static final Color WOOD_BODY = new Color(198, 156, 114);
    private static final Color WOOD_SHADE = new Color(168, 128, 90);
    private static final Color WOOD_JOINT = new Color(142, 104, 70);
    private static final Color OUTLINE = new Color(36, 32, 30);

    private final UUID viewerUuid;
    private final ClothingDesign design;
    private volatile boolean dirty = true;

    public MannequinMapRenderer(UUID viewerUuid, ClothingDesign design) {
        super(true);
        this.viewerUuid = viewerUuid;
        this.design = design;
    }

    public void markDirty() {
        this.dirty = true;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        if (!dirty) return;
        if (viewerUuid != null && !player.getUniqueId().equals(viewerUuid)) return;
        dirty = false;

        // 1. Studio backdrop gradient + border
        for (int y = 0; y < 128; y++) {
            Color rowBg = y < 96 ? BG_TOP : BG_BOTTOM;
            for (int x = 0; x < 128; x++) {
                boolean border = (x == 0 || x == 127 || y == 0 || y == 127);
                canvas.setPixelColor(x, y, border ? BORDER : rowBg);
            }
        }

        // Subtle center divider between Front (left) and Back (right)
        for (int y = 8; y < 118; y += 2) {
            canvas.setPixelColor(64, y, PEDESTAL);
        }

        // Studio pedestals under both mannequins
        fillRect(canvas, 10, 108, 44, 6, PEDESTAL);
        fillRect(canvas, 12, 106, 40, 2, PEDESTAL_TOP);
        fillRect(canvas, 74, 108, 44, 6, PEDESTAL);
        fillRect(canvas, 76, 106, 40, 2, PEDESTAL_TOP);

        // 2. Render Front Mannequin (left half, centered at x=32, scale=3px per MC pixel -> 48x96)
        drawMannequin(canvas, 8, 10, 3, false);

        // 3. Render Back Mannequin (right half, centered at x=96, scale=3px per MC pixel -> 48x96)
        drawMannequin(canvas, 72, 10, 3, true);

        // 4. Crisp labels ("FRONT" / "BACK") at the bottom
        EaselRenderer.drawMiniTextStatic(canvas, "FRONT", 22, 118, new Color(210, 220, 240));
        EaselRenderer.drawMiniTextStatic(canvas, "BACK", 88, 118, new Color(210, 220, 240));
    }

    /**
     * Draws a complete 16x32 Minecraft humanoid figure scaled by {@code s} (48x96 at s=3).
     * Local pixel grid:
     *   Head:      x=4..11, y=0..7   (8x8)
     *   Left Arm:  x=0..3,  y=8..19  (4x12)
     *   Torso:     x=4..11, y=8..19  (8x12)
     *   Right Arm: x=12..15,y=8..19  (4x12)
     *   Left Leg:  x=4..7,  y=20..31 (4x12)
     *   Right Leg: x=8..11, y=20..31 (4x12)
     */
    private void drawMannequin(MapCanvas canvas, int ox, int oy, int s, boolean back) {
        GarmentSlot slot = design.getSlot();

        // Base wooden mannequin body with clean silhouette outline
        drawBodyBox(canvas, ox, oy, 4, 0, 8, 8, s, WOOD_HEAD, WOOD_SHADE);     // Head
        drawBodyBox(canvas, ox, oy, 0, 8, 4, 12, s, WOOD_BODY, WOOD_SHADE);    // Arm L
        drawBodyBox(canvas, ox, oy, 4, 8, 8, 12, s, WOOD_BODY, WOOD_JOINT);    // Torso
        drawBodyBox(canvas, ox, oy, 12, 8, 4, 12, s, WOOD_BODY, WOOD_SHADE);   // Arm R
        drawBodyBox(canvas, ox, oy, 4, 20, 4, 12, s, WOOD_BODY, WOOD_SHADE);   // Leg L
        drawBodyBox(canvas, ox, oy, 8, 20, 4, 12, s, WOOD_BODY, WOOD_SHADE);   // Leg R

        // Subtle face eyes on Front head when not covered by helmet
        if (!back) {
            fillRect(canvas, ox + 5 * s, oy + 3 * s, s, s, WOOD_JOINT);
            fillRect(canvas, ox + 10 * s, oy + 3 * s, s, s, WOOD_JOINT);
        }

        // Overlay live garment pixels from the 64x32 armor UV
        switch (slot) {
            case HELMET -> {
                int uvX = back ? 24 : 8;
                blitUv(canvas, uvX, 8, 8, 8, ox + 4 * s, oy, s, false);
            }
            case CHESTPLATE -> {
                int torsoUvX = back ? 32 : 20;
                int sleeveUvX = back ? 52 : 44;
                blitUv(canvas, torsoUvX, 20, 8, 12, ox + 4 * s, oy + 8 * s, s, false);
                blitUv(canvas, sleeveUvX, 20, 4, 12, ox, oy + 8 * s, s, false);
                blitUv(canvas, sleeveUvX, 20, 4, 12, ox + 12 * s, oy + 8 * s, s, true);
            }
            case LEGGINGS -> {
                int waistUvX = back ? 32 : 20;
                int legUvX = back ? 12 : 4;
                blitUv(canvas, waistUvX, 27, 8, 5, ox + 4 * s, oy + 15 * s, s, false);
                blitUv(canvas, legUvX, 20, 4, 12, ox + 4 * s, oy + 20 * s, s, false);
                blitUv(canvas, legUvX, 20, 4, 12, ox + 8 * s, oy + 20 * s, s, true);
            }
            case BOOTS -> {
                int legUvX = back ? 12 : 4;
                blitUv(canvas, legUvX, 25, 4, 7, ox + 4 * s, oy + 25 * s, s, false);
                blitUv(canvas, legUvX, 25, 4, 7, ox + 8 * s, oy + 25 * s, s, true);
            }
        }
    }

    private void drawBodyBox(MapCanvas canvas, int ox, int oy, int gx, int gy, int gw, int gh, int s, Color base, Color edge) {
        int px = ox + gx * s;
        int py = oy + gy * s;
        int pw = gw * s;
        int ph = gh * s;

        // 1px dark outer outline
        for (int x = px - 1; x <= px + pw; x++) {
            setSafe(canvas, x, py - 1, OUTLINE);
            setSafe(canvas, x, py + ph, OUTLINE);
        }
        for (int y = py - 1; y <= py + ph; y++) {
            setSafe(canvas, px - 1, y, OUTLINE);
            setSafe(canvas, px + pw, y, OUTLINE);
        }

        // Solid shaded interior
        for (int y = 0; y < ph; y++) {
            for (int x = 0; x < pw; x++) {
                boolean shaded = (x >= pw - 2 || y >= ph - 2);
                setSafe(canvas, px + x, py + y, shaded ? edge : base);
            }
        }
    }

    private void blitUv(MapCanvas canvas, int uvX, int uvY, int w, int h, int destX, int destY, int s, boolean mirrorX) {
        for (int ly = 0; ly < h; ly++) {
            for (int lx = 0; lx < w; lx++) {
                int sampleX = mirrorX ? (w - 1 - lx) : lx;
                int argb = design.getPixel(uvX + sampleX, uvY + ly);
                if (((argb >>> 24) & 0xFF) < 128) continue;

                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                Color c = new Color(r, g, b);
                fillRect(canvas, destX + lx * s, destY + ly * s, s, s, c);
            }
        }
    }

    private void fillRect(MapCanvas canvas, int x, int y, int w, int h, Color color) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                setSafe(canvas, x + dx, y + dy, color);
            }
        }
    }

    private void setSafe(MapCanvas canvas, int x, int y, Color color) {
        if (x >= 0 && x < 128 && y >= 0 && y < 128) {
            canvas.setPixelColor(x, y, color);
        }
    }
}
