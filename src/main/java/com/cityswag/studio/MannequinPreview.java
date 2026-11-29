package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Live 3D Mannequin preview spawned next to the easel, visible ONLY to the active designer
 * (using per-player non-persistent TextDisplay panels). Updates in real time as pixels are
 * painted with zero Nexo resource pack reloads.
 */
public class MannequinPreview {
    private static final int SKIN_BODY = 0xD2A679;
    private static final int SKIN_HEAD = 0xE0B589;
    private static final int SKIN_SHADE = 0xBC9065;

    private final CitySwagPlugin plugin;
    private final Player designer;
    private final Location baseLocation;
    private final float baseYaw;
    private final List<PanelBinding> panels = new ArrayList<>();
    private float rotationOffsetDeg = 0f;

    private record PanelBinding(
            TextDisplay entity,
            int uvX,
            int uvY,
            int uvW,
            int uvH,
            int fallbackColor,
            boolean mirrorX,
            Vector3f localOffset,
            float localYawDeg
    ) {}

    public MannequinPreview(CitySwagPlugin plugin, Player designer, Location easelLoc, BlockFace easelFacing) {
        this.plugin = plugin;
        this.designer = designer;
        double offset = plugin.getConfig().getDouble("studio.mannequin-offset-blocks", 1.45);

        // Place mannequin slightly to the right and in front of the easel wall
        double rightX = -easelFacing.getModZ();
        double rightZ = easelFacing.getModX();
        double fwdX = easelFacing.getModX();
        double fwdZ = easelFacing.getModZ();

        this.baseLocation = easelLoc.clone().add(
                0.5 + rightX * offset + fwdX * 0.55,
                -0.65,
                0.5 + rightZ * offset + fwdZ * 0.55
        );
        this.baseYaw = faceToYaw(easelFacing);
    }

    public void spawn(ClothingDesign design) {
        destroy();
        World world = baseLocation.getWorld();
        if (world == null) return;

        // Pixel scale: 1 Minecraft armor pixel = 0.0625 blocks (1/16th block).
        // TextDisplay block char '█' is ~0.225 blocks tall at scale 1.0 -> scale ~0.28 gives crisp 1:1 humanoid proportions.
        float s = 0.28f;

        // Build full humanoid mannequin (Head + Torso + Both Arms + Both Legs), highlighting active garment slot
        // Torso (8x12x4 -> width 0.5, height 0.75, depth 0.25)
        addPanel(world, 20, 20, 8, 12, SKIN_BODY, false, new Vector3f(0f, 1.12f, 0.13f), 0f, s);       // Torso Front
        addPanel(world, 32, 20, 8, 12, SKIN_SHADE, false, new Vector3f(0f, 1.12f, -0.13f), 180f, s);   // Torso Back
        addPanel(world, 16, 20, 4, 12, SKIN_SHADE, false, new Vector3f(-0.25f, 1.12f, 0f), -90f, s);   // Torso Right
        addPanel(world, 28, 20, 4, 12, SKIN_SHADE, false, new Vector3f(0.25f, 1.12f, 0f), 90f, s);     // Torso Left

        // Head (8x8x8 -> centered above torso)
        addPanel(world, 8, 8, 8, 8, SKIN_HEAD, false, new Vector3f(0f, 1.78f, 0.25f), 0f, s);          // Head Front
        addPanel(world, 24, 8, 8, 8, SKIN_SHADE, false, new Vector3f(0f, 1.78f, -0.25f), 180f, s);     // Head Back

        // Right & Left Arms (4x12x4)
        addPanel(world, 44, 20, 4, 12, SKIN_BODY, false, new Vector3f(-0.39f, 1.12f, 0.13f), 0f, s);   // Right Arm Front
        addPanel(world, 44, 20, 4, 12, SKIN_BODY, true, new Vector3f(0.39f, 1.12f, 0.13f), 0f, s);     // Left Arm Front
        addPanel(world, 52, 20, 4, 12, SKIN_SHADE, false, new Vector3f(-0.39f, 1.12f, -0.13f), 180f, s);
        addPanel(world, 52, 20, 4, 12, SKIN_SHADE, true, new Vector3f(0.39f, 1.12f, -0.13f), 180f, s);

        // Right & Left Legs (4x12x4)
        addPanel(world, 4, 20, 4, 12, SKIN_BODY, false, new Vector3f(-0.13f, 0.36f, 0.13f), 0f, s);    // Right Leg Front
        addPanel(world, 4, 20, 4, 12, SKIN_BODY, true, new Vector3f(0.13f, 0.36f, 0.13f), 0f, s);      // Left Leg Front
        addPanel(world, 12, 20, 4, 12, SKIN_SHADE, false, new Vector3f(-0.13f, 0.36f, -0.13f), 180f, s);
        addPanel(world, 12, 20, 4, 12, SKIN_SHADE, true, new Vector3f(0.13f, 0.36f, -0.13f), 180f, s);

        update(design);
    }

    private void addPanel(
            World world,
            int uvX, int uvY, int uvW, int uvH,
            int fallbackColor,
            boolean mirrorX,
            Vector3f localOffset,
            float localYawDeg,
            float scale
    ) {
        Location panelLoc = computePanelLocation(localOffset, localYawDeg);
        TextDisplay display = world.spawn(panelLoc, TextDisplay.class, entity -> {
            entity.setPersistent(false);
            entity.setVisibleByDefault(false);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            entity.setShadowed(false);
            entity.setSeeThrough(false);
            entity.setLineWidth(512);
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f()
            ));
        });
        designer.showEntity(plugin, display);
        panels.add(new PanelBinding(display, uvX, uvY, uvW, uvH, fallbackColor, mirrorX, localOffset, localYawDeg));
    }

    public void rotate(float deltaDeg) {
        this.rotationOffsetDeg = (this.rotationOffsetDeg + deltaDeg) % 360f;
        for (PanelBinding p : panels) {
            if (p.entity().isValid()) {
                p.entity().teleport(computePanelLocation(p.localOffset(), p.localYawDeg()));
            }
        }
    }

    public void update(ClothingDesign design) {
        GarmentSlot slot = design.getSlot();
        for (PanelBinding p : panels) {
            if (!p.entity().isValid()) continue;
            boolean relevant = isPanelRelevantToSlot(p, slot);
            p.entity().text(buildPixelGrid(design, p, relevant));
        }
    }

    private boolean isPanelRelevantToSlot(PanelBinding p, GarmentSlot slot) {
        return switch (slot) {
            case HELMET -> p.uvY() < 16;
            case CHESTPLATE -> p.uvY() >= 16 && p.uvX() >= 16;
            case LEGGINGS -> p.uvY() >= 16 && (p.uvX() < 16 || p.uvX() < 40);
            case BOOTS -> p.uvY() >= 16 && p.uvX() < 16;
        };
    }

    private Component buildPixelGrid(ClothingDesign design, PanelBinding p, boolean useDesignPixels) {
        TextComponent.Builder builder = Component.text();
        for (int row = 0; row < p.uvH(); row++) {
            if (row > 0) {
                builder.append(Component.newline());
            }
            for (int col = 0; col < p.uvW(); col++) {
                int sampleCol = p.mirrorX() ? (p.uvW() - 1 - col) : col;
                int rgb = p.fallbackColor();
                if (useDesignPixels) {
                    int argb = design.getPixel(p.uvX() + sampleCol, p.uvY() + row);
                    if (((argb >>> 24) & 0xFF) >= 128) {
                        rgb = argb & 0xFFFFFF;
                    }
                }
                builder.append(Component.text("█", TextColor.color(rgb)));
            }
        }
        return builder.build();
    }

    private Location computePanelLocation(Vector3f localOffset, float localYawDeg) {
        double totalYawRad = Math.toRadians(baseYaw + rotationOffsetDeg);
        double cos = Math.cos(totalYawRad);
        double sin = Math.sin(totalYawRad);
        double rx = localOffset.x * cos - localOffset.z * sin;
        double rz = localOffset.x * sin + localOffset.z * cos;

        Location loc = baseLocation.clone().add(rx, localOffset.y, rz);
        loc.setYaw(baseYaw + rotationOffsetDeg + localYawDeg);
        loc.setPitch(0f);
        return loc;
    }

    public void destroy() {
        for (PanelBinding p : panels) {
            if (p.entity().isValid()) {
                p.entity().remove();
            }
        }
        panels.clear();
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
