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

import java.util.*;

/**
 * Seamless, zero-gap TextDisplay studio renderer:
 *  - Left board: compact, crisp zoomed-in UV painting canvas (true 24-bit RGB quads).
 *  - Right side: 3D tailor's mannequin displaying Front, Back, AND Left/Right Sides,
 *    auto-rotating to match the active UV panel, with optional leather armor base underlay
 *    and full-outfit compositing across matching Brand + Collection pieces.
 */
public class DisplayStudioBoard {
    private static final float SPACE_BASE_W = 0.15f;
    private static final float SPACE_BASE_H = 0.25f;

    private static final Color CHECKER_A = Color.fromARGB(255, 58, 64, 80);
    private static final Color CHECKER_B = Color.fromARGB(255, 44, 49, 62);
    private static final Color CANVAS_FRAME = Color.fromARGB(255, 22, 26, 36);
    private static final Color TRANSPARENT = Color.fromARGB(0, 0, 0, 0);

    // Subtle vanilla leather armor base tones so unpainted pixels show leather underneath
    private static final Color LEATHER_BASE = Color.fromARGB(255, 160, 101, 64);
    private static final Color LEATHER_STITCH = Color.fromARGB(255, 134, 82, 50);

    private final CitySwagPlugin plugin;
    private final Player viewer;
    private final Location easelOrigin;
    private final BlockFace facing;
    private final float facingYaw;

    // Left UV Canvas
    private UvRegion activeRegion;
    private float canvasPixelSize = 0.085f;
    private TextDisplay canvasBackdrop;
    private TextDisplay canvasHeader;
    private TextDisplay[][] canvasPixels;
    private int hoverLx = -1, hoverLy = -1;

    // Right 3D Mannequin
    private final Location mannequinBase;
    private float mannequinRotDeg = 0f;
    private boolean leatherUnderlayEnabled = true;
    private final Map<GarmentSlot, ClothingDesign> outfitBySlot = new EnumMap<>(GarmentSlot.class);
    private final List<LimbBinding> mannequinLimbs = new ArrayList<>();
    private final List<MannequinPixel> mannequinPixels = new ArrayList<>();

    private record LimbBinding(BlockDisplay entity, Vector3f localOffset, Vector3f scale) {}

    private record MannequinPixel(
            TextDisplay entity,
            GarmentSlot slot,
            int uvX,
            int uvY,
            boolean stitchBorder,
            Vector3f localOffset,
            float localYawDeg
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
                rightX * 1.22 + facing.getModX() * 0.60,
                0.0,
                rightZ * 1.22 + facing.getModZ() * 0.60
        );
    }

    public void spawnFullStudio(ClothingDesign activeDesign, Map<GarmentSlot, ClothingDesign> collectionOutfit, UvRegion region, String headerStatus) {
        destroyAll();
        outfitBySlot.clear();
        if (collectionOutfit != null) outfitBySlot.putAll(collectionOutfit);
        outfitBySlot.put(activeDesign.getSlot(), activeDesign);

        spawnCanvasForRegion(activeDesign, region, headerStatus);
        spawnMannequin(activeDesign);
        setMannequinRotation(idealRotationForRegion(region));
    }

    public void spawnMannequinOnly(ClothingDesign design) {
        destroyAll();
        outfitBySlot.clear();
        outfitBySlot.put(design.getSlot(), design);
        spawnMannequin(design);
    }

    public void switchRegion(ClothingDesign design, UvRegion newRegion, String headerStatus) {
        destroyCanvas();
        spawnCanvasForRegion(design, newRegion, headerStatus);
        setMannequinRotation(idealRotationForRegion(newRegion));
    }

    public boolean toggleLeatherUnderlay(ClothingDesign activeDesign) {
        this.leatherUnderlayEnabled = !this.leatherUnderlayEnabled;
        refreshColors(activeDesign);
        return leatherUnderlayEnabled;
    }

    public boolean isLeatherUnderlayEnabled() {
        return leatherUnderlayEnabled;
    }

    private void spawnCanvasForRegion(ClothingDesign design, UvRegion region, String headerStatus) {
        this.activeRegion = region;
        this.hoverLx = -1;
        this.hoverLy = -1;

        World world = easelOrigin.getWorld();
        if (world == null) return;

        // Compact pixel sizing for comfortable breathing room alongside the 3D mannequin
        float maxW = 0.82f / region.uvWidth();
        float maxH = 0.96f / region.uvHeight();
        this.canvasPixelSize = Math.min(0.095f, Math.min(maxW, maxH));

        float boardW = region.uvWidth() * canvasPixelSize;
        float boardH = region.uvHeight() * canvasPixelSize;
        Location canvasCenter = getCanvasCenter();

        this.canvasBackdrop = spawnSolidQuad(
                world,
                canvasCenter.clone().add(
                        -facing.getModX() * 0.04,
                        -(boardH / 2.0) - 0.04,
                        -facing.getModZ() * 0.04
                ),
                facingYaw,
                boardW + 0.10f,
                boardH + 0.10f,
                CANVAS_FRAME
        );

        Location headerLoc = canvasCenter.clone().add(0, (boardH / 2.0) + 0.10, 0);
        headerLoc.setYaw(facingYaw);
        headerLoc.setPitch(0f);
        this.canvasHeader = world.spawn(headerLoc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setVisibleByDefault(false);
            td.setBillboard(Display.Billboard.FIXED);
            td.setBackgroundColor(Color.fromARGB(190, 16, 20, 30));
            td.setBrightness(new Display.Brightness(15, 15));
            td.setShadowed(false);
            td.setLineWidth(420);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(0.45f, 0.45f, 0.45f),
                    new AxisAngle4f()
            ));
            td.text(Component.text(headerStatus, NamedTextColor.WHITE));
        });
        viewer.showEntity(plugin, canvasHeader);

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

    public void updateHover(ClothingDesign design, int newLx, int newLy) {
        if (activeRegion == null || canvasPixels == null) return;
        if (newLx == hoverLx && newLy == hoverLy) return;

        if (hoverLx >= 0 && hoverLy >= 0 && hoverLy < activeRegion.uvHeight() && hoverLx < activeRegion.uvWidth()) {
            TextDisplay prev = canvasPixels[hoverLy][hoverLx];
            if (prev != null && prev.isValid()) {
                prev.setBackgroundColor(resolveCanvasColor(design, activeRegion, hoverLx, hoverLy));
            }
        }

        hoverLx = newLx;
        hoverLy = newLy;

        if (hoverLx >= 0 && hoverLy >= 0 && hoverLy < activeRegion.uvHeight() && hoverLx < activeRegion.uvWidth()) {
            TextDisplay cur = canvasPixels[hoverLy][hoverLx];
            if (cur != null && cur.isValid()) {
                Color base = resolveCanvasColor(design, activeRegion, hoverLx, hoverLy);
                cur.setBackgroundColor(Color.fromARGB(
                        255,
                        Math.min(255, base.getRed() + 70),
                        Math.min(255, base.getGreen() + 70),
                        Math.min(255, base.getBlue() + 70)
                ));
            }
        }
    }

    public void refreshColors(ClothingDesign activeDesign) {
        outfitBySlot.put(activeDesign.getSlot(), activeDesign);

        if (activeRegion != null && canvasPixels != null) {
            for (int ly = 0; ly < activeRegion.uvHeight(); ly++) {
                for (int lx = 0; lx < activeRegion.uvWidth(); lx++) {
                    TextDisplay td = canvasPixels[ly][lx];
                    if (td != null && td.isValid()) {
                        Color col = resolveCanvasColor(activeDesign, activeRegion, lx, ly);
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
            ClothingDesign slotDesign = outfitBySlot.get(mp.slot());
            if (slotDesign != null) {
                int argb = slotDesign.getPixel(mp.uvX(), mp.uvY());
                if (((argb >>> 24) & 0xFF) >= 128) {
                    mp.entity().setBackgroundColor(Color.fromARGB(255, (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF));
                    continue;
                }
                if (leatherUnderlayEnabled) {
                    mp.entity().setBackgroundColor(mp.stitchBorder() ? LEATHER_STITCH : LEATHER_BASE);
                    continue;
                }
            }
            mp.entity().setBackgroundColor(TRANSPARENT);
        }
    }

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
                1.52,
                facing.getModZ() * 0.60
        );
    }

    public UvRegion getActiveRegion() {
        return activeRegion;
    }

    // ---- Full-Outfit 3D Wooden Mannequin (Front + Back + Left/Right Sides) ----

    private void spawnMannequin(ClothingDesign activeDesign) {
        World world = mannequinBase.getWorld();
        if (world == null) return;

        float px = 0.0625f;

        // 6 wooden mannequin limbs (Minecraft Steve proportions)
        addLimb(world, new Vector3f(-0.25f, 1.50f, -0.25f), new Vector3f(0.50f, 0.50f, 0.50f)); // Head
        addLimb(world, new Vector3f(-0.25f, 0.75f, -0.125f), new Vector3f(0.50f, 0.75f, 0.25f)); // Torso
        addLimb(world, new Vector3f(-0.50f, 0.75f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f)); // R-Arm
        addLimb(world, new Vector3f(0.25f, 0.75f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f));  // L-Arm
        addLimb(world, new Vector3f(-0.25f, 0.00f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f)); // R-Leg
        addLimb(world, new Vector3f(0.00f, 0.00f, -0.125f), new Vector3f(0.25f, 0.75f, 0.25f));  // L-Leg

        // Spawn pixel overlays for every slot present in the full outfit (active draft + matching collection pieces)
        for (GarmentSlot slot : outfitBySlot.keySet()) {
            spawnSlotPixels(world, slot, px);
        }

        refreshColors(activeDesign);
    }

    private void spawnSlotPixels(World world, GarmentSlot slot, float px) {
        // Slight radial offset so boots layer cleanly over leggings
        float zOff = (slot == GarmentSlot.BOOTS) ? 0.014f : 0.008f;

        switch (slot) {
            case HELMET -> {
                addGridZ(world, slot, 8, 8, 8, 8, -0.25f, 1.50f, 0.25f + zOff, 0f, px, false);      // Front
                addGridZ(world, slot, 24, 8, 8, 8, 0.25f, 1.50f, -0.25f - zOff, 180f, px, false);   // Back
                addGridX(world, slot, 0, 8, 8, 8, -0.25f - zOff, 1.50f, -0.25f, 90f, px, false);    // Right
                addGridX(world, slot, 16, 8, 8, 8, 0.25f + zOff, 1.50f, 0.25f, -90f, px, false);    // Left
            }
            case CHESTPLATE -> {
                addGridZ(world, slot, 20, 20, 8, 12, -0.25f, 0.75f, 0.125f + zOff, 0f, px, false);  // Torso Front
                addGridZ(world, slot, 32, 20, 8, 12, 0.25f, 0.75f, -0.125f - zOff, 180f, px, false);// Torso Back
                addGridX(world, slot, 16, 20, 4, 12, -0.25f - zOff, 0.75f, -0.125f, 90f, px, false);// Torso Right
                addGridX(world, slot, 28, 20, 4, 12, 0.25f + zOff, 0.75f, 0.125f, -90f, px, false); // Torso Left

                addGridZ(world, slot, 44, 20, 4, 12, -0.50f, 0.75f, 0.125f + zOff, 0f, px, false);  // R-Arm Front
                addGridZ(world, slot, 44, 20, 4, 12, 0.25f, 0.75f, 0.125f + zOff, 0f, px, true);    // L-Arm Front
                addGridZ(world, slot, 52, 20, 4, 12, -0.25f, 0.75f, -0.125f - zOff, 180f, px, false);// R-Arm Back
                addGridZ(world, slot, 52, 20, 4, 12, 0.50f, 0.75f, -0.125f - zOff, 180f, px, true); // L-Arm Back
                addGridX(world, slot, 40, 20, 4, 12, -0.50f - zOff, 0.75f, -0.125f, 90f, px, false);// R-Arm Outer
                addGridX(world, slot, 40, 20, 4, 12, 0.50f + zOff, 0.75f, 0.125f, -90f, px, true);  // L-Arm Outer
            }
            case LEGGINGS -> {
                addGridZ(world, slot, 20, 27, 8, 5, -0.25f, 0.75f, 0.125f + zOff, 0f, px, false);   // Waist Front
                addGridZ(world, slot, 32, 27, 8, 5, 0.25f, 0.75f, -0.125f - zOff, 180f, px, false); // Waist Back
                addGridZ(world, slot, 4, 20, 4, 12, -0.25f, 0.00f, 0.125f + zOff, 0f, px, false);   // R-Leg Front
                addGridZ(world, slot, 4, 20, 4, 12, 0.00f, 0.00f, 0.125f + zOff, 0f, px, true);     // L-Leg Front
                addGridZ(world, slot, 12, 20, 4, 12, 0.00f, 0.00f, -0.125f - zOff, 180f, px, false);// R-Leg Back
                addGridZ(world, slot, 12, 20, 4, 12, 0.25f, 0.00f, -0.125f - zOff, 180f, px, true); // L-Leg Back
                addGridX(world, slot, 0, 20, 4, 12, -0.25f - zOff, 0.00f, -0.125f, 90f, px, false); // R-Leg Outer
                addGridX(world, slot, 0, 20, 4, 12, 0.25f + zOff, 0.00f, 0.125f, -90f, px, true);   // L-Leg Outer
            }
            case BOOTS -> {
                addGridZ(world, slot, 4, 25, 4, 7, -0.25f, 0.00f, 0.125f + zOff, 0f, px, false);    // R-Boot Front
                addGridZ(world, slot, 4, 25, 4, 7, 0.00f, 0.00f, 0.125f + zOff, 0f, px, true);      // L-Boot Front
                addGridZ(world, slot, 12, 25, 4, 7, 0.00f, 0.00f, -0.125f - zOff, 180f, px, false); // R-Boot Back
                addGridZ(world, slot, 12, 25, 4, 7, 0.25f, 0.00f, -0.125f - zOff, 180f, px, true);  // L-Boot Back
                addGridX(world, slot, 0, 25, 4, 7, -0.25f - zOff, 0.00f, -0.125f, 90f, px, false);  // R-Boot Outer
                addGridX(world, slot, 0, 25, 4, 7, 0.25f + zOff, 0.00f, 0.125f, -90f, px, true);    // L-Boot Outer
            }
        }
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

    /** Front/Back grid aligned along local X at fixed Z. */
    private void addGridZ(
            World world, GarmentSlot slot,
            int uvX, int uvY, int w, int h,
            float startX, float bottomY, float z,
            float localYawDeg, float pxSize, boolean mirrorX
    ) {
        float dirX = (localYawDeg == 180f) ? -1f : 1f;
        for (int ly = 0; ly < h; ly++) {
            for (int lx = 0; lx < w; lx++) {
                int sampleCol = mirrorX ? (w - 1 - lx) : lx;
                boolean stitch = (lx == 0 || lx == w - 1 || ly == 0 || ly == h - 1);
                float cx = startX + dirX * (lx + 0.5f) * pxSize;
                float cy = bottomY + (h - 1 - ly) * pxSize;
                Vector3f local = new Vector3f(cx, cy, z);
                Location loc = transformMannequinPoint(local, localYawDeg);
                TextDisplay td = spawnSolidQuad(world, loc, loc.getYaw(), pxSize * 1.04f, pxSize * 1.04f, TRANSPARENT);
                mannequinPixels.add(new MannequinPixel(td, slot, uvX + sampleCol, uvY + ly, stitch, local, localYawDeg));
            }
        }
    }

    /** Left/Right side grid aligned along local Z at fixed X. */
    private void addGridX(
            World world, GarmentSlot slot,
            int uvX, int uvY, int w, int h,
            float x, float bottomY, float startZ,
            float localYawDeg, float pxSize, boolean mirrorX
    ) {
        // localYawDeg == 90 faces -X (Right side): columns run from -Z to +Z (+1)
        // localYawDeg == -90 faces +X (Left side): columns run from +Z to -Z (-1)
        float dirZ = (localYawDeg == -90f) ? -1f : 1f;
        for (int ly = 0; ly < h; ly++) {
            for (int lx = 0; lx < w; lx++) {
                int sampleCol = mirrorX ? (w - 1 - lx) : lx;
                boolean stitch = (lx == 0 || lx == w - 1 || ly == 0 || ly == h - 1);
                float cz = startZ + dirZ * (lx + 0.5f) * pxSize;
                float cy = bottomY + (h - 1 - ly) * pxSize;
                Vector3f local = new Vector3f(x, cy, cz);
                Location loc = transformMannequinPoint(local, localYawDeg);
                TextDisplay td = spawnSolidQuad(world, loc, loc.getYaw(), pxSize * 1.04f, pxSize * 1.04f, TRANSPARENT);
                mannequinPixels.add(new MannequinPixel(td, slot, uvX + sampleCol, uvY + ly, stitch, local, localYawDeg));
            }
        }
    }

    public void setMannequinRotation(float deg) {
        this.mannequinRotDeg = ((deg % 360f) + 360f) % 360f;
        applyMannequinTransform();
    }

    public void rotateMannequin(float deltaDeg) {
        setMannequinRotation(this.mannequinRotDeg + deltaDeg);
    }

    private void applyMannequinTransform() {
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

    private float idealRotationForRegion(UvRegion region) {
        String lbl = region.label().toUpperCase(Locale.ROOT);
        if (lbl.contains("BACK") || lbl.endsWith("-B")) return 180f;
        if (lbl.contains("R-SIDE") || lbl.equals("RIGHT") || lbl.contains("OUTER") || lbl.endsWith("-O") || lbl.equals("WAIST-S")) return -90f;
        if (lbl.contains("L-SIDE") || lbl.equals("LEFT") || lbl.contains("INNER") || lbl.endsWith("-I")) return 90f;
        if (lbl.equals("TOP") || lbl.equals("SHLDR") || lbl.equals("NECK") || lbl.equals("LEG-T")) return 35f;
        return 0f;
    }

    private Location transformMannequinPoint(Vector3f local, float extraYawDeg) {
        float totalYaw = facingYaw + mannequinRotDeg;
        double rad = Math.toRadians(totalYaw);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);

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
