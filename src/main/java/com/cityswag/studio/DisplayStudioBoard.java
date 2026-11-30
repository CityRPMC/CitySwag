package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import com.cityswag.model.UvRegion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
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
 * Seamless, low-packet TextDisplay studio renderer:
 *  - Left board: compact zoomed-in UV painting canvas using solid-RGB " " background quads.
 *  - Right side: full 20-face 3D mannequin displaying the designer's actual 64x64 Minecraft
 *    skin (base + outer layer) with their live 4-slot armor outfit composited directly on top.
 */
public class DisplayStudioBoard {
    private static final float SPACE_BASE_W = 0.125f;
    private static final float SPACE_BASE_H = 0.25f;

    private static final float BLOCK_CHAR_SX = 0.0625f / 0.20f;
    private static final float BLOCK_CHAR_SY = 0.0625f / 0.225f;
    private static final float GAP_SHIFT_X = 0.0085f;
    private static final float GAP_SHIFT_Y = -0.0080f;

    private static final Color CHECKER_A = Color.fromARGB(255, 58, 64, 80);
    private static final Color CHECKER_B = Color.fromARGB(255, 44, 49, 62);
    private static final Color CANVAS_FRAME = Color.fromARGB(255, 22, 26, 36);
    private static final Color TRANSPARENT_BG = Color.fromARGB(0, 0, 0, 0);

    private static final int LEATHER_BASE_RGB = 0xA06540;
    private static final int LEATHER_STITCH_RGB = 0x865232;
    private static final int FALLBACK_SKIN_RGB = 0xD2A679;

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

    // Right 3D Mannequin (always exactly 20 unified body+armor faces)
    private final Location mannequinBase;
    private float mannequinRotDeg = 0f;
    private boolean leatherUnderlayEnabled = false;
    private int[] playerSkin64x64;
    private final Map<GarmentSlot, ClothingDesign> outfitBySlot = new EnumMap<>(GarmentSlot.class);
    private final List<LimbBinding> mannequinLimbs = new ArrayList<>();
    private final List<BodyFace> mannequinFaces = new ArrayList<>();

    private record LimbBinding(BlockDisplay entity, Vector3f localOffset, Vector3f scale) {}

    /**
     * One unified humanoid face that composites:
     *   1. Player's real 64x64 skin (base + 2nd overlay layer)
     *   2. Optional Leather Armor underlay (when toggled on for equipped slots)
     *   3. Secondary clothing layer (e.g. Leggings under Boots or Waist under Chestplate)
     *   4. Primary clothing layer (Helmet, Chestplate, Leggings, or Boots)
     */
    private record BodyFace(
            TextDisplay[] layers,
            int w,
            int h,
            // Player 64x64 skin UVs
            int skinBaseX, int skinBaseY,
            int skinOverX, int skinOverY,
            // Primary armor slot & UV
            GarmentSlot primarySlot, int armorX, int armorY, boolean armorMirrorX,
            // Optional secondary armor slot (e.g. Boots over Leggings on lower legs, or Leggings waist under Chestplate)
            GarmentSlot secondarySlot, int secArmorX, int secArmorY, int secRowStart, boolean secMirrorX,
            Vector3f localCenter,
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

    public void setPlayerSkin(int[] skin64x64, ClothingDesign activeDesign) {
        this.playerSkin64x64 = skin64x64;
        if (activeDesign != null) {
            refreshColors(activeDesign);
        }
    }

    public void spawnFullStudio(
            ClothingDesign activeDesign,
            Map<GarmentSlot, ClothingDesign> collectionOutfit,
            int[] initialSkin,
            UvRegion region,
            String headerStatus
    ) {
        destroyAll();
        this.playerSkin64x64 = initialSkin;
        outfitBySlot.clear();
        if (collectionOutfit != null) outfitBySlot.putAll(collectionOutfit);
        outfitBySlot.put(activeDesign.getSlot(), activeDesign);

        spawnCanvasForRegion(activeDesign, region, headerStatus);
        spawnMannequin(activeDesign);
        setMannequinRotation(idealRotationForRegion(region));
    }

    public void spawnMannequinOnly(ClothingDesign design, int[] initialSkin) {
        destroyAll();
        this.playerSkin64x64 = initialSkin;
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

    private void spawnCanvasForRegion(ClothingDesign design, UvRegion region, String headerStatus) {
        this.activeRegion = region;
        this.hoverLx = -1;
        this.hoverLy = -1;

        World world = easelOrigin.getWorld();
        if (world == null) return;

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

        for (BodyFace bf : mannequinFaces) {
            Component grid = buildBodyFaceComponent(bf);
            for (TextDisplay layer : bf.layers()) {
                if (layer != null && layer.isValid()) {
                    layer.text(grid);
                }
            }
        }
    }

    /**
     * Composites a mannequin face in exact Minecraft armor order:
     *   Player 64x64 Skin (base + 2nd layer) -> Leather Underlay (optional) -> Secondary Armor -> Primary Armor.
     */
    private Component buildBodyFaceComponent(BodyFace bf) {
        ClothingDesign primary = outfitBySlot.get(bf.primarySlot());
        ClothingDesign secondary = bf.secondarySlot() != null ? outfitBySlot.get(bf.secondarySlot()) : null;

        TextComponent.Builder builder = Component.text();
        for (int row = 0; row < bf.h(); row++) {
            if (row > 0) builder.append(Component.newline());
            for (int col = 0; col < bf.w(); col++) {
                // 1. Player's real Minecraft skin (or fallback skin tone if offline/loading)
                int rgb = FALLBACK_SKIN_RGB;
                if (playerSkin64x64 != null) {
                    int sampledSkin = PlayerSkinCache.sampleComposite(
                            playerSkin64x64,
                            bf.skinBaseX() + col, bf.skinBaseY() + row,
                            bf.skinOverX() + col, bf.skinOverY() + row
                    );
                    if (((sampledSkin >>> 24) & 0xFF) >= 128) {
                        rgb = sampledSkin & 0xFFFFFF;
                    }
                }

                // 2. Optional leather armor underlay (when toggled on for equipped slots)
                if (leatherUnderlayEnabled && primary != null) {
                    boolean edge = (col == 0 || col == bf.w() - 1 || row == 0 || row == bf.h() - 1);
                    rgb = edge ? LEATHER_STITCH_RGB : LEATHER_BASE_RGB;
                }

                // 3. Lower-priority armor layer (e.g. Leggings waistband under Chestplate, or Leggings under Boots)
                if (secondary != null && row >= bf.secRowStart()) {
                    int secCol = bf.secMirrorX() ? (bf.w() - 1 - col) : col;
                    int secRow = row - bf.secRowStart();
                    int argb = secondary.getPixel(bf.secArmorX() + secCol, bf.secArmorY() + secRow);
                    if (((argb >>> 24) & 0xFF) >= 128) {
                        rgb = argb & 0xFFFFFF;
                    }
                }

                // 4. Top-priority armor layer (Boots over Leggings, Chestplate over Waist, Helmet over Head)
                if (primary != null) {
                    int pCol = bf.armorMirrorX() ? (bf.w() - 1 - col) : col;
                    int argb = primary.getPixel(bf.armorX() + pCol, bf.armorY() + row);
                    if (((argb >>> 24) & 0xFF) >= 128) {
                        rgb = argb & 0xFFFFFF;
                    }
                }

                // If Boots is secondary (on Leggings face) and Boots covers lower rows, layer Boots ON TOP of Leggings
                if (bf.secondarySlot() == GarmentSlot.BOOTS && secondary != null && row >= bf.secRowStart()) {
                    int bCol = bf.secMirrorX() ? (bf.w() - 1 - col) : col;
                    int bRow = row - bf.secRowStart();
                    int argb = secondary.getPixel(bf.secArmorX() + bCol, bf.secArmorY() + bRow);
                    if (((argb >>> 24) & 0xFF) >= 128) {
                        rgb = argb & 0xFFFFFF;
                    }
                }

                builder.append(Component.text("█", TextColor.color(rgb)));
            }
        }
        return builder.build();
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

    // ---- Unified 20-Face Real-Skin + Armor 3D Mannequin ----

    private void spawnMannequin(ClothingDesign activeDesign) {
        World world = mannequinBase.getWorld();
        if (world == null) return;

        // Inner opaque core blocks (prevents any see-through cracks when viewing at 45° angles)
        addLimb(world, new Vector3f(-0.24f, 1.51f, -0.24f), new Vector3f(0.48f, 0.48f, 0.48f));
        addLimb(world, new Vector3f(-0.24f, 0.76f, -0.115f), new Vector3f(0.48f, 0.73f, 0.23f));
        addLimb(world, new Vector3f(-0.49f, 0.76f, -0.115f), new Vector3f(0.23f, 0.73f, 0.23f));
        addLimb(world, new Vector3f(0.26f, 0.76f, -0.115f), new Vector3f(0.23f, 0.73f, 0.23f));
        addLimb(world, new Vector3f(-0.24f, 0.01f, -0.115f), new Vector3f(0.23f, 0.73f, 0.23f));
        addLimb(world, new Vector3f(0.01f, 0.01f, -0.115f), new Vector3f(0.23f, 0.73f, 0.23f));

        float pad = 0.012f;

        // Head (8x8): Skin Head + Hat Overlay + HELMET armor
        addBodyFace(world, 8, 8, 8, 8, 40, 8, GarmentSlot.HELMET, 8, 8, false, null, 0, 0, 0, false, new Vector3f(0f, 1.50f, 0.25f + pad), 0f);
        addBodyFace(world, 8, 8, 24, 8, 56, 8, GarmentSlot.HELMET, 24, 8, false, null, 0, 0, 0, false, new Vector3f(0f, 1.50f, -0.25f - pad), 180f);
        addBodyFace(world, 8, 8, 0, 8, 32, 8, GarmentSlot.HELMET, 0, 8, false, null, 0, 0, 0, false, new Vector3f(-0.25f - pad, 1.50f, 0f), 90f);
        addBodyFace(world, 8, 8, 16, 8, 48, 8, GarmentSlot.HELMET, 16, 8, false, null, 0, 0, 0, false, new Vector3f(0.25f + pad, 1.50f, 0f), -90f);

        // Torso (8x12): Skin Torso + Jacket Overlay + CHESTPLATE over LEGGINGS waist (rows 7..11)
        addBodyFace(world, 8, 12, 20, 20, 20, 36, GarmentSlot.CHESTPLATE, 20, 20, false, GarmentSlot.LEGGINGS, 20, 27, 7, false, new Vector3f(0f, 0.75f, 0.125f + pad), 0f);
        addBodyFace(world, 8, 12, 32, 20, 32, 36, GarmentSlot.CHESTPLATE, 32, 20, false, GarmentSlot.LEGGINGS, 32, 27, 7, false, new Vector3f(0f, 0.75f, -0.125f - pad), 180f);
        addBodyFace(world, 4, 12, 16, 20, 16, 36, GarmentSlot.CHESTPLATE, 16, 20, false, GarmentSlot.LEGGINGS, 16, 27, 7, false, new Vector3f(-0.25f - pad, 0.75f, 0f), 90f);
        addBodyFace(world, 4, 12, 28, 20, 28, 36, GarmentSlot.CHESTPLATE, 28, 20, false, GarmentSlot.LEGGINGS, 16, 27, 7, false, new Vector3f(0.25f + pad, 0.75f, 0f), -90f);

        // Right Arm (4x12): Skin R-Arm + Sleeve Overlay + CHESTPLATE sleeve
        addBodyFace(world, 4, 12, 44, 20, 44, 36, GarmentSlot.CHESTPLATE, 44, 20, false, null, 0, 0, 0, false, new Vector3f(-0.375f, 0.75f, 0.125f + pad), 0f);
        addBodyFace(world, 4, 12, 52, 20, 52, 36, GarmentSlot.CHESTPLATE, 52, 20, false, null, 0, 0, 0, false, new Vector3f(-0.375f, 0.75f, -0.125f - pad), 180f);
        addBodyFace(world, 4, 12, 40, 20, 40, 36, GarmentSlot.CHESTPLATE, 40, 20, false, null, 0, 0, 0, false, new Vector3f(-0.50f - pad, 0.75f, 0f), 90f);

        // Left Arm (4x12): Skin L-Arm (64x64) + Sleeve Overlay + CHESTPLATE mirrored sleeve
        addBodyFace(world, 4, 12, 36, 52, 52, 52, GarmentSlot.CHESTPLATE, 44, 20, true, null, 0, 0, 0, false, new Vector3f(0.375f, 0.75f, 0.125f + pad), 0f);
        addBodyFace(world, 4, 12, 44, 52, 60, 52, GarmentSlot.CHESTPLATE, 52, 20, true, null, 0, 0, 0, false, new Vector3f(0.375f, 0.75f, -0.125f - pad), 180f);
        addBodyFace(world, 4, 12, 40, 52, 56, 52, GarmentSlot.CHESTPLATE, 40, 20, true, null, 0, 0, 0, false, new Vector3f(0.50f + pad, 0.75f, 0f), -90f);

        // Right Leg (4x12): Skin R-Leg + Pants Overlay + LEGGINGS + BOOTS (rows 5..11 -> uvY 25..31)
        addBodyFace(world, 4, 12, 4, 20, 4, 36, GarmentSlot.LEGGINGS, 4, 20, false, GarmentSlot.BOOTS, 4, 25, 5, false, new Vector3f(-0.125f, 0.00f, 0.125f + pad), 0f);
        addBodyFace(world, 4, 12, 12, 20, 12, 36, GarmentSlot.LEGGINGS, 12, 20, false, GarmentSlot.BOOTS, 12, 25, 5, false, new Vector3f(-0.125f, 0.00f, -0.125f - pad), 180f);
        addBodyFace(world, 4, 12, 0, 20, 0, 36, GarmentSlot.LEGGINGS, 0, 20, false, GarmentSlot.BOOTS, 0, 25, 5, false, new Vector3f(-0.25f - pad, 0.00f, 0f), 90f);

        // Left Leg (4x12): Skin L-Leg (64x64) + Pants Overlay + LEGGINGS + BOOTS (mirrored)
        addBodyFace(world, 4, 12, 20, 52, 4, 52, GarmentSlot.LEGGINGS, 4, 20, true, GarmentSlot.BOOTS, 4, 25, 5, true, new Vector3f(0.125f, 0.00f, 0.125f + pad), 0f);
        addBodyFace(world, 4, 12, 28, 52, 12, 52, GarmentSlot.LEGGINGS, 12, 20, true, GarmentSlot.BOOTS, 12, 25, 5, true, new Vector3f(0.125f, 0.00f, -0.125f - pad), 180f);
        addBodyFace(world, 4, 12, 24, 52, 8, 52, GarmentSlot.LEGGINGS, 0, 20, true, GarmentSlot.BOOTS, 0, 25, 5, true, new Vector3f(0.25f + pad, 0.00f, 0f), -90f);

        refreshColors(activeDesign);
    }

    private void addLimb(World world, Vector3f localPos, Vector3f scale) {
        Location loc = transformMannequinPoint(localPos, 0f);
        BlockDisplay bd = world.spawn(loc, BlockDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false);
            entity.setBlock(Material.SMOOTH_SANDSTONE.createBlockData());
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

    private void addBodyFace(
            World world, int w, int h,
            int skinBaseX, int skinBaseY, int skinOverX, int skinOverY,
            GarmentSlot primarySlot, int armorX, int armorY, boolean armorMirrorX,
            GarmentSlot secondarySlot, int secArmorX, int secArmorY, int secRowStart, boolean secMirrorX,
            Vector3f localCenter, float localYawDeg
    ) {
        float[][] shifts = {
                {0f, 0f, 0f},
                {GAP_SHIFT_X, 0f, -0.0010f},
                {0f, GAP_SHIFT_Y, -0.0020f},
                {GAP_SHIFT_X, GAP_SHIFT_Y, -0.0030f}
        };
        TextDisplay[] layers = new TextDisplay[4];
        Location loc = transformMannequinPoint(localCenter, localYawDeg);

        for (int i = 0; i < 4; i++) {
            Vector3f trans = new Vector3f(shifts[i][0], shifts[i][1], shifts[i][2]);
            TextDisplay td = world.spawn(loc, TextDisplay.class, entity -> {
                entity.setPersistent(false);
                entity.setVisibleByDefault(false);
                entity.setBillboard(Display.Billboard.FIXED);
                entity.setBackgroundColor(TRANSPARENT_BG);
                entity.setBrightness(new Display.Brightness(15, 15));
                entity.setShadowed(false);
                entity.setSeeThrough(false);
                entity.setLineWidth(512);
                entity.setTransformation(new Transformation(
                        trans,
                        new AxisAngle4f(),
                        new Vector3f(BLOCK_CHAR_SX, BLOCK_CHAR_SY, 1.0f),
                        new AxisAngle4f()
                ));
            });
            viewer.showEntity(plugin, td);
            layers[i] = td;
        }
        mannequinFaces.add(new BodyFace(
                layers, w, h,
                skinBaseX, skinBaseY, skinOverX, skinOverY,
                primarySlot, armorX, armorY, armorMirrorX,
                secondarySlot, secArmorX, secArmorY, secRowStart, secMirrorX,
                localCenter, localYawDeg
        ));
    }

    public void setMannequinRotation(float deg) {
        float normalized = ((deg % 360f) + 360f) % 360f;
        if (Math.abs(normalized - this.mannequinRotDeg) < 0.1f) return;
        this.mannequinRotDeg = normalized;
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
        for (BodyFace bf : mannequinFaces) {
            Location target = transformMannequinPoint(bf.localCenter(), bf.localYawDeg());
            for (TextDisplay layer : bf.layers()) {
                if (layer != null && layer.isValid()) {
                    layer.teleport(target);
                }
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
        for (BodyFace bf : mannequinFaces) {
            for (TextDisplay layer : bf.layers()) {
                if (layer != null && layer.isValid()) layer.remove();
            }
        }
        mannequinFaces.clear();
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
