package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import com.cityswag.model.UvRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Seamless, zero-gap TextDisplay studio renderer:
 *  - Left board: zoomed-in UV painting canvas where each pixel is a solid-color
 *    TextDisplay background quad (text = " ", zero font kerning gaps, true 24-bit RGB).
 *  - Right side: 3D wooden tailor's mannequin (STRIPPED_BIRCH_WOOD BlockDisplay limbs)
 *    with seamless solid-RGB TextDisplay garment pixels draped flush on Front and Back.
 *
 * All entities are non-persistent and visible ONLY to the active viewer.
 */
public class DisplayStudioBoard {
    // A single space " " TextDisplay background box is 0.15w x 0.25h blocks at scale 1.0.
    // Adding ~2% micro-overlap eliminates any sub-pixel seam between adjacent squares.
    private static final float SPACE_BASE_W = 0.15f;
    private static final float SPACE_BASE_H = 0.25f;

    private static final Color CHECKER_A = Color.fromARGB(255, 58, 64, 80);
    private static final Color CHECKER_B = Color.fromARGB(255, 44, 49, 62);
    private static final Color CANVAS_FRAME = Color.fromARGB(255, 22, 26, 36);
    private static final Color TRANSPARENT = Color.fromARGB(0, 0, 0, 0);

    private final CitySwagPlugin plugin;
    private final Player viewer;
    private final Location easelOrigin; // center-bottom of the easel stand block
    private final BlockFace facing;     // direction toward the seated player
    private final float facingYaw;

    // Left UV Canvas state
    private UvRegion activeRegion;
    private float canvasPixelSize = 0.11f;
    private TextDisplay canvasBackdrop;
    private TextDisplay canvasHeader;
    private TextDisplay[][] canvasPixels; // [localY][localX]
    private int hoverLx = -1, hoverLy = -1;

    // Right 3D Mannequin state
    private final Location mannequinBase;
    private float mannequinRotDeg = 0f;
    private final List<LimbBinding> mannequinLimbs = new ArrayList<>();
    private final List<MannequinPixel> mannequinPixels = new ArrayList<>();

    private record LimbBinding(BlockDisplay entity, Vector3f localOffset, Vector3f scale) {}

    private record MannequinPixel(
            TextDisplay entity,
            int uvX,
            int uvY,
            Vector3f localOffset,
            float localYawDeg,
            float pixelSize
    ) {}

    public DisplayStudioBoard(CitySwagPlugin plugin, Player viewer, Location easelOrigin, BlockFace facing) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.easelOrigin = easelOrigin.clone();
        this.facing = facing;
        this.facingYaw = faceToYaw(facing);

        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();
        this.mannequinBase = easelOrigin.clone().add(
                rightX * 1.45 + facing.getModX() * 0.60,
                0.0,
                rightZ * 1.45 + facing.getModZ() * 0.60
        );
    }

    /**
     * Spawns both the interactive Left UV Canvas (for {@code region}) and the Right 3D Mannequin.
     */
    public void spawnFullStudio(ClothingDesign design, UvRegion region, String headerStatus) {
        destroyAll();
        spawnCanvasForRegion(design, region, headerStatus);
        spawnMannequin(design);
    }

    /**
     * Spawns ONLY the seamless 3D wooden mannequin (used for Moderator Inspection).
     */
    public void spawnMannequinOnly(ClothingDesign design) {
        destroyAll();
        spawnMannequin(design);
    }

    public void switchRegion(ClothingDesign design, UvRegion newRegion, String headerStatus) {
        destroyCanvas();
        spawnCanvasForRegion(design, newRegion, headerStatus);
    }

    private void spawnCanvasForRegion(ClothingDesign design, UvRegion region, String headerStatus) {
        this.activeRegion = region;
        this.hoverLx = -1;
        this.hoverLy = -1;

        World world = easelOrigin.getWorld();
        if (world == null) return;

        // Fit any UV panel cleanly inside ~1.15 x 1.35 blocks
        float maxW = 1.15f / region.uvWidth();
        float maxH = 1.32f / region.uvHeight();
        this.canvasPixelSize = Math.min(0.13f, Math.min(maxW, maxH));

        float boardW = region.uvWidth() * canvasPixelSize;
        float boardH = region.uvHeight() * canvasPixelSize;

        // Canvas center sits at y = 1.60, slightly in front of the wooden easel (+0.18 along facing)
        Location canvasCenter = getCanvasCenter();

        // Dark studio frame backdrop strictly in front of the +0.50 oak plank (+0.56) and behind the +0.60 pixels
        this.canvasBackdrop = spawnSolidQuad(
                world,
                canvasCenter.clone().add(
                        -facing.getModX() * 0.04,
                        -(boardH / 2.0) - 0.05,
                        -facing.getModZ() * 0.04
                ),
                facingYaw,
                boardW + 0.12f,
                boardH + 0.12f,
                CANVAS_FRAME
        );

        // Crisp header label above the canvas
        Location headerLoc = canvasCenter.clone().add(0, (boardH / 2.0) + 0.12, 0);
        headerLoc.setYaw(facingYaw);
        headerLoc.setPitch(0f);
        this.canvasHeader = world.spawn(headerLoc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setVisibleByDefault(false);
            td.setBillboard(Display.Billboard.FIXED);
            td.setBackgroundColor(Color.fromARGB(190, 16, 20, 30));
            td.setShadowed(false);
            td.setLineWidth(400);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(0.55f, 0.55f, 0.55f),
                    new AxisAngle4f()
            ));
            td.text(Component.text(headerStatus, NamedTextColor.WHITE));
        });
        viewer.showEntity(plugin, canvasHeader);

        // Spawn the seamless pixel grid
        this.canvasPixels = new TextDisplay[region.uvHeight()][region.uvWidth()];
        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();

        for (int ly = 0; ly < region.uvHeight(); ly++) {
            for (int lx = 0; lx < region.uvWidth(); lx++) {
                double offsetRight = (lx - region.uvWidth() / 2.0 + 0.5) * canvasPixelSize;
                double offsetUp = ((region.uvHeight() - 1 - ly) - region.uvHeight() / 2.0) * canvasPixelSize;

                Location pxLoc = canvasCenter.clone().add(
                        rightX * offsetRight,
                        offsetUp,
                        rightZ * offsetRight
                );

                Color col = resolveCanvasColor(design, region, lx, ly);
                canvasPixels[ly][lx] = spawnSolidQuad(world, pxLoc, facingYaw, canvasPixelSize * 1.03f, canvasPixelSize * 1.03f, col);
            }
        }
    }

    public void updateHeader(String text, int activeRgb) {
        if (canvasHeader != null && canvasHeader.isValid()) {
            canvasHeader.text(Component.text(text + " ", NamedTextColor.WHITE)
                    .append(Component.text("■ " + PaletteUtil.toHex(activeRgb), TextColor.color(activeRgb & 0xFFFFFF))));
        }
    }

    /**
     * Updates the hover highlight on the Left UV Canvas (O(1): touches at most 2 TextDisplays).
     */
    public void updateHover(ClothingDesign design, int newLx, int newLy) {
        if (activeRegion == null || canvasPixels == null) return;
        if (newLx == hoverLx && newLy == hoverLy) return;

        // Restore previous hovered pixel
        if (hoverLx >= 0 && hoverLy >= 0 && hoverLy < activeRegion.uvHeight() && hoverLx < activeRegion.uvWidth()) {
            TextDisplay prev = canvasPixels[hoverLy][hoverLx];
            if (prev != null && prev.isValid()) {
                prev.setBackgroundColor(resolveCanvasColor(design, activeRegion, hoverLx, hoverLy));
            }
        }

        hoverLx = newLx;
        hoverLy = newLy;

        // Brighten newly hovered pixel so designer sees exact brush target
        if (hoverLx >= 0 && hoverLy >= 0 && hoverLy < activeRegion.uvHeight() && hoverLx < activeRegion.uvWidth()) {
            TextDisplay cur = canvasPixels[hoverLy][hoverLx];
            if (cur != null && cur.isValid()) {
                Color base = resolveCanvasColor(design, activeRegion, hoverLx, hoverLy);
                Color highlight = Color.fromARGB(
                        255,
                        Math.min(255, base.getRed() + 70),
                        Math.min(255, base.getGreen() + 70),
                        Math.min(255, base.getBlue() + 70)
                );
                cur.setBackgroundColor(highlight);
            }
        }
    }

    /**
     * Refreshes all visible canvas pixels AND all 3D mannequin garment pixels in-place (zero respawning!).
     */
    public void refreshColors(ClothingDesign design) {
        if (activeRegion != null && canvasPixels != null) {
            for (int ly = 0; ly < activeRegion.uvHeight(); ly++) {
                for (int lx = 0; lx < activeRegion.uvWidth(); lx++) {
                    TextDisplay td = canvasPixels[ly][lx];
                    if (td != null && td.isValid()) {
                        Color col = resolveCanvasColor(design, activeRegion, lx, ly);
                        if (lx == hoverLx && ly == hoverLy) {
                            col = Color.fromARGB(255,
                                    Math.min(255, col.getRed() + 70),
                                    Math.min(255, col.getGreen() + 70),
                                    Math.min(255, col.getBlue() + 70));
                        }
                        td.setBackgroundColor(col);
                    }
                }
            }
        }

        for (MannequinPixel mp : mannequinPixels) {
            if (!mp.entity().isValid()) continue;
            int argb = design.getPixel(mp.uvX(), mp.uvY());
            if (((argb >>> 24) & 0xFF) >= 128) {
                mp.entity().setBackgroundColor(Color.fromARGB(255, (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF));
            } else {
                mp.entity().setBackgroundColor(TRANSPARENT);
            }
        }
    }

    /**
     * Raycasts from the player's eye onto the Left UV Canvas plane.
     * Returns {localX, localY} inside {@code activeRegion}, or null if missed.
     */
    public int[] raycastLocalPixel(Player player) {
        if (activeRegion == null) return null;
        Vector normal = new Vector(facing.getModX(), 0, facing.getModZ());
        Location center = getCanvasCenter();
        Vector planePoint = center.toVector();
        Vector eye = player.getEyeLocation().toVector();
        Vector dir = player.getEyeLocation().getDirection().normalize();

        double denom = dir.dot(normal);
        if (Math.abs(denom) < 1e-5) return null;

        double t = planePoint.clone().subtract(eye).dot(normal) / denom;
        if (t < 0.0 || t > 6.5) return null;

        Vector rel = eye.clone().add(dir.multiply(t)).subtract(planePoint);
        double rightX = facing.getModZ();
        double rightZ = -facing.getModX();
        double alongRight = rel.getX() * rightX + rel.getZ() * rightZ;
        double alongUp = rel.getY();

        double boardW = activeRegion.uvWidth() * canvasPixelSize;
        double boardH = activeRegion.uvHeight() * canvasPixelSize;

        double u = (alongRight + boardW / 2.0) / boardW;
        double v = (boardH / 2.0 - alongUp) / boardH;

        if (u < 0.0 || u >= 1.0 || v < 0.0 || v >= 1.0) return null;
        int lx = Math.min(activeRegion.uvWidth() - 1, Math.max(0, (int) (u * activeRegion.uvWidth())));
        int ly = Math.min(activeRegion.uvHeight() - 1, Math.max(0, (int) (v * activeRegion.uvHeight())));
        return new int[]{lx, ly};
    }

    public Location getCanvasCenter() {
        return easelOrigin.clone().add(
                facing.getModX() * 0.60,
                1.62,
                facing.getModZ() * 0.60
        );
    }

    public UvRegion getActiveRegion() {
        return activeRegion;
    }

    // ---- Seamless 3D Wooden Mannequin (BlockDisplay limbs + gapless TextDisplay garment pixels) ----

    private void spawnMannequin(ClothingDesign design) {
        World world = mannequinBase.getWorld();
        if (world == null) return;

        float px = 0.0625f; // exact 1/16 block per Minecraft pixel

        // 6 solid 3D wooden mannequin limbs (Minecraft Steve proportions)
        addLimb(world, new Vector3f(-0.25f, 1.50f, -0.25f), new Vector3f(0.50f, 0.50f, 0.50f)); // Head (8x8x8)
        addLimb(world, new Vector3f(-0.25f, 0.75f, -0.125f), new Vector3f(0.50f, 0.75f, 0.25f)); // Torso (8x12x4)
        addLimb(world, new Vector3f(-0.50f, 0.75f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f)); // Right Arm
        addLimb(world, new Vector3f(0.25f, 0.75f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f));  // Left Arm
        addLimb(world, new Vector3f(-0.25f, 0.00f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f)); // Right Leg
        addLimb(world, new Vector3f(0.00f, 0.00f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f));  // Left Leg

        // Drape seamless TextDisplay pixel quads flush (+0.008) on Front & Back of the active garment slot
        GarmentSlot slot = design.getSlot();
        switch (slot) {
            case HELMET -> {
                addMannequinGrid(world, 8, 8, 8, 8, -0.25f, 1.50f, 0.258f, 0f, px, false);    // Front
                addMannequinGrid(world, 24, 8, 8, 8, 0.25f, 1.50f, -0.258f, 180f, px, false); // Back
            }
            case CHESTPLATE -> {
                addMannequinGrid(world, 20, 20, 8, 12, -0.25f, 0.75f, 0.133f, 0f, px, false);   // Torso Front
                addMannequinGrid(world, 32, 20, 8, 12, 0.25f, 0.75f, -0.133f, 180f, px, false); // Torso Back
                addMannequinGrid(world, 44, 20, 4, 12, -0.50f, 0.75f, 0.133f, 0f, px, false);   // R-Arm Front
                addMannequinGrid(world, 44, 20, 4, 12, 0.25f, 0.75f, 0.133f, 0f, px, true);     // L-Arm Front
                addMannequinGrid(world, 52, 20, 4, 12, -0.25f, 0.75f, -0.133f, 180f, px, false);// R-Arm Back
                addMannequinGrid(world, 52, 20, 4, 12, 0.50f, 0.75f, -0.133f, 180f, px, true);  // L-Arm Back
            }
            case LEGGINGS -> {
                addMannequinGrid(world, 20, 27, 8, 5, -0.25f, 0.75f, 0.133f, 0f, px, false);    // Waist Front
                addMannequinGrid(world, 32, 27, 8, 5, 0.25f, 0.75f, -0.133f, 180f, px, false);  // Waist Back
                addMannequinGrid(world, 4, 20, 4, 12, -0.25f, 0.00f, 0.133f, 0f, px, false);    // R-Leg Front
                addMannequinGrid(world, 4, 20, 4, 12, 0.00f, 0.00f, 0.133f, 0f, px, true);      // L-Leg Front
                addMannequinGrid(world, 12, 20, 4, 12, 0.00f, 0.00f, -0.133f, 180f, px, false); // R-Leg Back
                addMannequinGrid(world, 12, 20, 4, 12, 0.25f, 0.00f, -0.133f, 180f, px, true);  // L-Leg Back
            }
            case BOOTS -> {
                addMannequinGrid(world, 4, 25, 4, 7, -0.25f, 0.00f, 0.133f, 0f, px, false);     // R-Boot Front
                addMannequinGrid(world, 4, 25, 4, 7, 0.00f, 0.00f, 0.133f, 0f, px, true);       // L-Boot Front
                addMannequinGrid(world, 12, 25, 4, 7, 0.00f, 0.00f, -0.133f, 180f, px, false);  // R-Boot Back
                addMannequinGrid(world, 12, 25, 4, 7, 0.25f, 0.00f, -0.133f, 180f, px, true);   // L-Boot Back
            }
        }

        refreshColors(design);
    }

    private void addLimb(World world, Vector3f localPos, Vector3f scale) {
        Location loc = transformMannequinPoint(localPos, 0f);
        BlockDisplay bd = world.spawn(loc, BlockDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false);
            entity.setBlock(Material.STRIPPED_BIRCH_WOOD.createBlockData());
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    scale,
                    new AxisAngle4f()
            ));
        });
        viewer.showEntity(plugin, bd);
        mannequinLimbs.add(new LimbBinding(bd, localPos, scale));
    }

    private void addMannequinGrid(
            World world,
            int uvX, int uvY, int w, int h,
            float startX, float bottomY, float z,
            float localYawDeg,
            float pxSize,
            boolean mirrorX
    ) {
        float dirX = (localYawDeg == 180f) ? -1f : 1f;
        for (int ly = 0; ly < h; ly++) {
            for (int lx = 0; lx < w; lx++) {
                int sampleCol = mirrorX ? (w - 1 - lx) : lx;
                float cx = startX + dirX * (lx + 0.5f) * pxSize;
                float cy = bottomY + (h - 1 - ly) * pxSize;
                Vector3f local = new Vector3f(cx, cy, z);
                Location loc = transformMannequinPoint(local, localYawDeg);
                TextDisplay td = spawnSolidQuad(world, loc, loc.getYaw(), pxSize * 1.04f, pxSize * 1.04f, TRANSPARENT);
                mannequinPixels.add(new MannequinPixel(td, uvX + sampleCol, uvY + ly, local, localYawDeg, pxSize));
            }
        }
    }

    public void rotateMannequin(float deltaDeg) {
        this.mannequinRotDeg = (this.mannequinRotDeg + deltaDeg) % 360f;
        for (LimbBinding limb : mannequinLimbs) {
            if (limb.entity().isValid()) {
                limb.entity().teleport(transformMannequinPoint(limb.localOffset(), 0f));
            }
        }
        for (MannequinPixel mp : mannequinPixels) {
            if (mp.entity().isValid()) {
                mp.entity().teleport(transformMannequinPoint(mp.localOffset(), mp.localYawDeg()));
            }
        }
    }

    private Location transformMannequinPoint(Vector3f local, float extraYawDeg) {
        float totalYaw = facingYaw + mannequinRotDeg;
        double rad = Math.toRadians(totalYaw);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);

        // Minecraft yaw: 0 = +Z (South), 90 = -X (West), 180 = -Z (North), -90 = +X (East)
        double wx = local.x * cos - local.z * sin;
        double wz = local.x * sin + local.z * cos;

        Location loc = mannequinBase.clone().add(wx, local.y, wz);
        loc.setYaw(totalYaw + extraYawDeg);
        loc.setPitch(0f);
        return loc;
    }

    private TextDisplay spawnSolidQuad(World world, Location loc, float yawDeg, float widthBlocks, float heightBlocks, Color color) {
        Location spawnLoc = loc.clone();
        spawnLoc.setYaw(yawDeg);
        spawnLoc.setPitch(0f);
        float sx = widthBlocks / SPACE_BASE_W;
        float sy = heightBlocks / SPACE_BASE_H;

        TextDisplay td = world.spawn(spawnLoc, TextDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setBackgroundColor(color);
            entity.setBrightness(new Display.Brightness(15, 15));
            entity.setShadowed(false);
            entity.setSeeThrough(false);
            entity.setLineWidth(64);
            entity.text(Component.text(" "));
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(sx, sy, 1.0f),
                    new AxisAngle4f()
            ));
        });
        viewer.showEntity(plugin, td);
        return td;
    }

    private Color resolveCanvasColor(ClothingDesign design, UvRegion r, int lx, int ly) {
        int argb = design.getPixel(r.uvX() + lx, r.uvY() + ly);
        if (((argb >>> 24) & 0xFF) >= 128) {
            return Color.fromARGB(255, (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
        }
        return ((lx + ly) & 1) == 0 ? CHECKER_A : CHECKER_B;
    }

    private void destroyCanvas() {
        if (canvasBackdrop != null && canvasBackdrop.isValid()) canvasBackdrop.remove();
        if (canvasHeader != null && canvasHeader.isValid()) canvasHeader.remove();
        canvasBackdrop = null;
        canvasHeader = null;
        if (canvasPixels != null) {
            for (TextDisplay[] row : canvasPixels) {
                for (TextDisplay td : row) {
                    if (td != null && td.isValid()) td.remove();
                }
            }
            canvasPixels = null;
        }
    }

    public void destroyAll() {
        destroyCanvas();
        for (LimbBinding limb : mannequinLimbs) {
            if (limb.entity().isValid()) limb.entity().remove();
        }
        mannequinLimbs.clear();
        for (MannequinPixel mp : mannequinPixels) {
            if (mp.entity().isValid()) mp.entity().remove();
        }
        mannequinPixels.clear();
    }

    private static float faceToYaw(BlockFace face) {
        return switch (face) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> 0f;
        };
    }
}
