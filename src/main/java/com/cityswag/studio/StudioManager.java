package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DesignStatus;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates standing 2-panel ArtMap-style wooden easels, seated painting sessions,
 * 20 TPS live hover cursor updates, pooled MapViews, and seamless held-map moderator previews.
 */
public class StudioManager {
    private final CitySwagPlugin plugin;
    private final Map<UUID, StudioSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, ItemFrame> pendingEaselSelection = new ConcurrentHashMap<>();
    private final Map<UUID, ModeratorMapPreview> moderatorPreviews = new ConcurrentHashMap<>();

    private record ModeratorMapPreview(ItemStack previousMainHand, int slot, MapView mapView) {}

    public StudioManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
        startCursorTickTask();
    }

    /**
     * 20 TPS cursor tracker ONLY for players currently seated at an easel (O(activeSessions)).
     */
    private void startCursorTickTask() {
        final int[] tick = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (activeSessions.isEmpty()) return;
            tick[0]++;
            boolean sendHud = (tick[0] % 10) == 0;
            for (StudioSession session : activeSessions.values()) {
                Player p = Bukkit.getPlayer(session.getDesignerUuid());
                if (p == null || !p.isOnline() || !session.getEaselFrame().isValid()) {
                    endSession(session.getDesignerUuid(), true);
                    continue;
                }
                session.updateHoverCursor(p);
                if (sendHud) {
                    p.sendActionBar(Component.text(session.getActiveTool().getDisplayName(), NamedTextColor.AQUA)
                            .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                            .append(Component.text(PaletteUtil.toHex(session.getActiveColorRgb()),
                                    net.kyori.adventure.text.format.TextColor.color(session.getActiveColorRgb())))
                            .append(Component.text(" | Sym: " + (session.isMirrorEnabled() ? "ON" : "OFF"),
                                    session.isMirrorEnabled() ? NamedTextColor.YELLOW : NamedTextColor.GRAY))
                            .append(Component.text(" | Hold R-Click: Draw · Q: Undo · Shift: Exit", NamedTextColor.GRAY)));
                }
            }
        }, 1L, 1L);
    }

    public int getMaxDraftSlots(Player player) {
        int base = plugin.getConfig().getInt("studio.default-draft-slots", 5);
        int ceiling = plugin.getConfig().getInt("studio.max-draft-slots", 20);
        int best = base;
        for (int n = ceiling; n > base; n--) {
            if (player.hasPermission("cityswag.drafts." + n)) {
                best = n;
                break;
            }
        }
        return best;
    }

    /**
     * Spawns a standing 2-wide wooden ArtMap-style studio easel on top of {@code groundBlock}
     * facing toward {@code player}. Left panel = Drawing Canvas, Right panel = Live Mannequin Preview.
     */
    public boolean spawnStandingEasel(Player player, Block groundBlock) {
        World world = groundBlock.getWorld();
        BlockFace facing = player.getFacing().getOppositeFace();
        if (facing != BlockFace.NORTH && facing != BlockFace.SOUTH
                && facing != BlockFace.EAST && facing != BlockFace.WEST) {
            facing = BlockFace.SOUTH;
        }

        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();

        Block leftBase = groundBlock.getRelative(BlockFace.UP);
        Block rightBase = leftBase.getRelative(rightX, 0, rightZ);
        Block leftCanvasBlock = leftBase.getRelative(BlockFace.UP);
        Block rightPreviewBlock = rightBase.getRelative(BlockFace.UP);

        if (!leftBase.isPassable() || !rightBase.isPassable()
                || !leftCanvasBlock.isPassable() || !rightPreviewBlock.isPassable()) {
            player.sendMessage(Component.text("Clear a 2x2 upright space above this block to place the easel.", NamedTextColor.RED));
            return false;
        }

        // Spawn Left (Drawing Canvas) and Right (Live Mannequin Preview) upright GlowItemFrames
        GlowItemFrame canvasFrame = spawnFixedFrame(leftCanvasBlock.getLocation(), facing);
        GlowItemFrame previewFrame = spawnFixedFrame(rightPreviewBlock.getLocation(), facing);
        applyIdleCanvas(canvasFrame, previewFrame);

        String groupId = canvasFrame.getUniqueId().toString();
        var groupKey = plugin.getItemFactory().KEY_EASEL_GROUP;
        canvasFrame.getPersistentDataContainer().set(groupKey, PersistentDataType.STRING, groupId);
        previewFrame.getPersistentDataContainer().set(groupKey, PersistentDataType.STRING, groupId);

        // Spawn grounded wooden A-frame easel structure using BlockDisplays (clean oak & spruce beams)
        spawnWoodenFrameParts(world, leftBase.getLocation(), facing, groupId);

        plugin.getDatabaseManager().saveEasel(new DatabaseManager.PlacedEasel(
                canvasFrame.getUniqueId(),
                world.getName(),
                leftCanvasBlock.getX(),
                leftCanvasBlock.getY(),
                leftCanvasBlock.getZ(),
                facing,
                player.getUniqueId()
        ));
        return true;
    }

    private void applyIdleCanvas(ItemFrame canvasFrame, ItemFrame previewFrame) {
        ItemStack blankCanvas = new ItemStack(Material.WHITE_WOOL);
        ItemStack blankBoard = new ItemStack(Material.LIGHT_GRAY_WOOL);
        if (canvasFrame != null && canvasFrame.isValid()) {
            canvasFrame.setItem(blankCanvas, false);
        }
        if (previewFrame != null && previewFrame.isValid()) {
            previewFrame.setItem(blankBoard, false);
        }
    }

    private GlowItemFrame spawnFixedFrame(Location blockLoc, BlockFace facing) {
        return blockLoc.getWorld().spawn(blockLoc, GlowItemFrame.class, frame -> {
            frame.setFacingDirection(facing, true);
            frame.setFixed(true);
            frame.setVisible(false);
            frame.setSilent(true);
        });
    }

    private void spawnWoodenFrameParts(World world, Location leftBaseBlockLoc, BlockFace facing, String groupId) {
        float yaw = faceToYaw(facing);
        var groupKey = plugin.getItemFactory().KEY_EASEL_GROUP;
        // Origin at center-bottom of Left Base block.
        // GlowItemFrames sit at local z = -0.46875 (map face at -0.4375), so the wooden backing board
        // MUST sit strictly behind z = -0.50 (front face at -0.51) so it NEVER covers the maps!
        Location origin = leftBaseBlockLoc.clone().add(0.5, 0.0, 0.5);

        // 1. Oak backing board strictly behind both 1x1 canvases (z = -0.59 to -0.51)
        spawnDisplayPart(world, origin, yaw, Material.OAK_PLANKS,
                new Vector3f(-0.56f, 0.94f, -0.59f), new Vector3f(2.12f, 1.12f, 0.08f), groupKey, groupId);

        // 2. Dark oak brush tray ledge beneath the canvases (y = 0.85..0.94, extends slightly forward)
        spawnDisplayPart(world, origin, yaw, Material.DARK_OAK_PLANKS,
                new Vector3f(-0.60f, 0.85f, -0.59f), new Vector3f(2.20f, 0.09f, 0.24f), groupKey, groupId);

        // 3. Top dark oak trim rail above the canvases (y = 2.04..2.12)
        spawnDisplayPart(world, origin, yaw, Material.DARK_OAK_PLANKS,
                new Vector3f(-0.58f, 2.04f, -0.59f), new Vector3f(2.16f, 0.08f, 0.16f), groupKey, groupId);

        // 4. Three sturdy spruce legs grounded flush at y = 0.0 behind the frame
        spawnDisplayPart(world, origin, yaw, Material.SPRUCE_PLANKS,
                new Vector3f(-0.48f, 0.0f, -0.58f), new Vector3f(0.12f, 0.90f, 0.12f), groupKey, groupId);
        spawnDisplayPart(world, origin, yaw, Material.SPRUCE_PLANKS,
                new Vector3f(1.36f, 0.0f, -0.58f), new Vector3f(0.12f, 0.90f, 0.12f), groupKey, groupId);
        spawnDisplayPart(world, origin, yaw, Material.SPRUCE_PLANKS,
                new Vector3f(0.44f, 0.0f, -0.88f), new Vector3f(0.12f, 1.55f, 0.12f), groupKey, groupId);
    }

    private void spawnDisplayPart(
            World world,
            Location origin,
            float yawDeg,
            Material material,
            Vector3f localPos,
            Vector3f scale,
            org.bukkit.NamespacedKey groupKey,
            String groupId
    ) {
        double rad = Math.toRadians(yawDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);

        // Rotate local (x, y, z) around Y axis so local +Z points along `facing`
        double wx = localPos.x * cos - localPos.z * sin;
        double wz = localPos.x * sin + localPos.z * cos;

        Location loc = origin.clone().add(wx, localPos.y, wz);
        loc.setYaw(yawDeg);
        loc.setPitch(0f);

        world.spawn(loc, BlockDisplay.class, bd -> {
            bd.setBlock(material.createBlockData());
            bd.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(),
                    scale,
                    new AxisAngle4f()
            ));
            bd.getPersistentDataContainer().set(groupKey, PersistentDataType.STRING, groupId);
        });
    }

    /**
     * Resolves the Left (Drawing Canvas) ItemFrame for any clicked part of a standing easel.
     */
    public ItemFrame resolveCanvasFrame(Entity clicked) {
        if (clicked == null) return null;
        String groupId = clicked.getPersistentDataContainer()
                .get(plugin.getItemFactory().KEY_EASEL_GROUP, PersistentDataType.STRING);
        if (groupId != null) {
            try {
                Entity found = Bukkit.getEntity(UUID.fromString(groupId));
                if (found instanceof ItemFrame frame) return frame;
            } catch (IllegalArgumentException ignored) {}
        }
        if (clicked instanceof ItemFrame frame && plugin.getDatabaseManager().isEasel(frame.getUniqueId())) {
            return frame;
        }
        return null;
    }

    /**
     * Finds the paired Right (Live Mannequin Preview) ItemFrame belonging to the same easel group.
     */
    public ItemFrame resolvePreviewFrame(ItemFrame canvasFrame) {
        String groupId = canvasFrame.getUniqueId().toString();
        var groupKey = plugin.getItemFactory().KEY_EASEL_GROUP;
        for (Entity e : canvasFrame.getNearbyEntities(3.0, 3.0, 3.0)) {
            if (e instanceof ItemFrame f && !f.getUniqueId().equals(canvasFrame.getUniqueId())) {
                String g = f.getPersistentDataContainer().get(groupKey, PersistentDataType.STRING);
                if (groupId.equals(g)) return f;
            }
        }
        return null;
    }

    /**
     * Removes all entities belonging to a standing easel and drops 1 Design Easel item.
     */
    public boolean removeStandingEasel(ItemFrame canvasFrame) {
        if (getSessionByEasel(canvasFrame.getUniqueId()) != null) {
            return false;
        }
        String groupId = canvasFrame.getUniqueId().toString();
        var groupKey = plugin.getItemFactory().KEY_EASEL_GROUP;

        Location dropLoc = canvasFrame.getLocation().clone();
        for (Entity e : canvasFrame.getNearbyEntities(4.0, 4.0, 4.0)) {
            String g = e.getPersistentDataContainer().get(groupKey, PersistentDataType.STRING);
            if (groupId.equals(g)) {
                if (e instanceof ItemFrame f) f.setItem(null, false);
                e.remove();
            }
        }
        canvasFrame.setItem(null, false);
        canvasFrame.remove();

        plugin.getDatabaseManager().deleteEasel(canvasFrame.getUniqueId());
        dropLoc.getWorld().dropItemNaturally(dropLoc, plugin.getItemFactory().createEaselItem());
        return true;
    }

    public void setPendingEasel(Player player, ItemFrame frame) {
        pendingEaselSelection.put(player.getUniqueId(), frame);
    }

    public ItemFrame getPendingEasel(Player player) {
        return pendingEaselSelection.get(player.getUniqueId());
    }

    public void clearPendingEasel(Player player) {
        pendingEaselSelection.remove(player.getUniqueId());
    }

    public StudioSession getSession(UUID playerUuid) {
        return activeSessions.get(playerUuid);
    }

    public boolean isInStudio(UUID playerUuid) {
        return activeSessions.containsKey(playerUuid);
    }

    public StudioSession getSessionByEasel(UUID frameUuid) {
        for (StudioSession s : activeSessions.values()) {
            if (s.getEaselFrame().getUniqueId().equals(frameUuid)) return s;
        }
        return null;
    }

    public ClothingDesign createNewDraft(Player designer, GarmentTemplate template) {
        String id = "cs_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String defaultBrand = plugin.getConfig().getString("branding.default-brand", "Independent");
        String defaultCollection = plugin.getConfig().getString("branding.default-collection", "Core Line");
        int[] pixels = template.generatePixels();
        long now = System.currentTimeMillis();

        ClothingDesign design = new ClothingDesign(
                id,
                template.getDisplayName(),
                defaultBrand,
                defaultCollection,
                designer.getUniqueId(),
                designer.getName(),
                template.getSlot(),
                0xA06540,
                0,
                0,
                0,
                DesignStatus.DRAFT,
                false,
                0,
                0,
                pixels,
                now,
                now
        );
        design.setPrimaryColorRgb(design.computeDominantRgb());
        plugin.getDatabaseManager().saveDesign(design);
        return design;
    }

    public void startSession(Player player, ItemFrame easelFrame, ClothingDesign design) {
        dismissModeratorPreview(player);

        if (design.isLocked()) {
            player.sendMessage(Component.text("This design has already been produced and cannot be edited.", NamedTextColor.RED));
            return;
        }
        int maxConcurrent = plugin.getConfig().getInt("studio.max-concurrent-drawers", 12);
        if (!isInStudio(player.getUniqueId()) && activeSessions.size() >= maxConcurrent) {
            player.sendMessage(Component.text("All studio slots are busy (" + maxConcurrent + " active). Try again shortly.", NamedTextColor.RED));
            return;
        }
        if (isInStudio(player.getUniqueId())) {
            endSession(player.getUniqueId(), true);
        }
        if (getSessionByEasel(easelFrame.getUniqueId()) != null) {
            player.sendMessage(Component.text("Someone else is using this easel.", NamedTextColor.RED));
            return;
        }

        // 1. Crash-safe inventory backup
        byte[] invBytes = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
        plugin.getDatabaseManager().saveInventorySnapshot(player.getUniqueId(), invBytes);

        // 2. Mount pooled MapViews on Left (Drawing Canvas) and Right (Live Mannequin Preview)
        MapView canvasMap = plugin.getDatabaseManager().acquireEaselMap(easelFrame.getWorld());
        easelFrame.setItem(buildMapItem(canvasMap), false);

        ItemFrame previewFrame = resolvePreviewFrame(easelFrame);
        MapView previewMap = plugin.getDatabaseManager().acquireEaselMap(easelFrame.getWorld());
        if (previewFrame != null && previewFrame.isValid()) {
            previewFrame.setItem(buildMapItem(previewMap), false);
        }

        // 3. Seat player centered in front of the 2-panel easel so both Canvas and Preview are in view
        Location returnLoc = player.getLocation().clone();
        BlockFace facing = easelFrame.getFacing();
        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();
        Location seatLoc = easelFrame.getLocation().clone().add(
                facing.getModX() * 1.95 + rightX * 0.42,
                -0.95,
                facing.getModZ() * 1.95 + rightZ * 0.42
        );
        seatLoc.setYaw(faceToYaw(facing.getOppositeFace()));
        seatLoc.setPitch(0f);

        ArmorStand seat = easelFrame.getWorld().spawn(seatLoc, ArmorStand.class, stand -> {
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setMarker(true);
            stand.setPersistent(false);
            stand.setSilent(true);
        });
        player.teleport(seatLoc);
        seat.addPassenger(player);

        int maxUndo = plugin.getConfig().getInt("studio.max-undo-steps", 40);
        StudioSession session = new StudioSession(
                player.getUniqueId(),
                design,
                easelFrame,
                previewFrame,
                canvasMap,
                previewMap,
                seat,
                returnLoc,
                maxUndo
        );
        activeSessions.put(player.getUniqueId(), session);

        equipStudioHotbar(player);
        session.refreshVisuals(true);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (activeSessions.get(player.getUniqueId()) == session) {
                session.refreshVisuals(true);
            }
        }, 2L);

        player.sendMessage(Component.text("Seated at Design Easel. ", NamedTextColor.GOLD)
                .append(Component.text("Hold Right-Click to draw, Left-Click to pick color, Q to undo, Shift to stand up & save.", NamedTextColor.GRAY)));
    }

    private ItemStack buildMapItem(MapView view) {
        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) mapItem.getItemMeta();
        meta.setMapView(view);
        mapItem.setItemMeta(meta);
        return mapItem;
    }

    private void equipStudioHotbar(Player player) {
        player.getInventory().clear();
        ClothingItemFactory f = plugin.getItemFactory();

        player.getInventory().setItem(0, f.createStudioTool(
                Material.FEATHER, "brush_1", "1px Brush", NamedTextColor.AQUA,
                "Hold Right-click on canvas to paint smooth strokes.",
                "Left-click canvas to eyedropper."));
        player.getInventory().setItem(1, f.createStudioTool(
                Material.BRUSH, "brush_2", "2px Brush", NamedTextColor.AQUA,
                "Hold Right-click to paint 2x2 strokes."));
        player.getInventory().setItem(2, f.createStudioTool(
                Material.WATER_BUCKET, "fill", "Fill Bucket", NamedTextColor.BLUE,
                "Right-click a UV panel to flood-fill."));
        player.getInventory().setItem(3, f.createStudioTool(
                Material.BLAZE_ROD, "shapes", "Shape Tool (Line / Box)", NamedTextColor.GOLD,
                "Left-click air to cycle Line, Outline Box, Filled Box.",
                "Right-click two points in a panel to draw."));
        player.getInventory().setItem(4, f.createStudioTool(
                Material.SPONGE, "eraser", "Eraser", NamedTextColor.RED,
                "Hold Right-click to erase pixels."));
        player.getInventory().setItem(5, f.createStudioTool(
                Material.RED_DYE, "palette", "Color Palette", NamedTextColor.LIGHT_PURPLE,
                "Right-click: swatches, saved colors, or #HEX."));
        player.getInventory().setItem(6, f.createStudioTool(
                Material.AMETHYST_SHARD, "mirror", "Toggle Symmetry", NamedTextColor.YELLOW,
                "Right-click: toggle horizontal mirror symmetry."));
        player.getInventory().setItem(7, f.createStudioTool(
                Material.SPYGLASS, "web_preview", "Web Preview & Redo", NamedTextColor.GREEN,
                "Right-click: open Web 3D Preview link.",
                "Left-click: redo last undone stroke (Q = undo)."));
        player.getInventory().setItem(8, f.createStudioTool(
                Material.EMERALD, "publish_exit", "Submit / Save & Exit", NamedTextColor.GREEN,
                "Right-click: open Submit / Publish menu.",
                "Left-click (or Shift): save draft and stand up."));

        player.getInventory().setHeldItemSlot(0);
    }

    public void endSession(UUID playerUuid, boolean saveDraft) {
        StudioSession session = activeSessions.remove(playerUuid);
        if (session != null) {
            if (saveDraft) {
                session.getDesign().setPrimaryColorRgb(session.getDesign().computeDominantRgb());
                plugin.getDatabaseManager().saveDesign(session.getDesign());
            }
            if (session.getEaselFrame().isValid()) {
                applyIdleCanvas(session.getEaselFrame(), session.getPreviewFrame());
            }
            plugin.getDatabaseManager().releaseEaselMap(session.getCanvasMapView());
            plugin.getDatabaseManager().releaseEaselMap(session.getPreviewMapView());
            session.cleanup();

            Player p = Bukkit.getPlayer(playerUuid);
            if (p != null && p.isOnline() && session.getReturnLocation() != null) {
                p.teleport(session.getReturnLocation());
            }
        }

        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null && player.isOnline()) {
            restoreInventoryIfPresent(player);
        }
    }

    // ---- Seamless Held-Map Moderator Inspection ----

    public void showModeratorPreview(Player moderator, ClothingDesign design) {
        dismissModeratorPreview(moderator);

        int slot = moderator.getInventory().getHeldItemSlot();
        ItemStack previous = moderator.getInventory().getItem(slot);

        MapView view = plugin.getDatabaseManager().acquireEaselMap(moderator.getWorld());
        view.getRenderers().forEach(view::removeRenderer);
        view.addRenderer(new MannequinMapRenderer(moderator.getUniqueId(), design));

        ItemStack mapItem = buildMapItem(view);
        MapMeta meta = (MapMeta) mapItem.getItemMeta();
        meta.displayName(Component.text("Inspect: " + design.getName(), NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        mapItem.setItemMeta(meta);

        moderator.getInventory().setItem(slot, mapItem);
        moderatorPreviews.put(moderator.getUniqueId(), new ModeratorMapPreview(previous, slot, view));
        moderator.sendMessage(Component.text("Inspecting '" + design.getName() + "' by " + design.getDesignerName()
                + ". Press Q or right-click to return to Moderation Queue.", NamedTextColor.AQUA));
    }

    public boolean isModeratorPreviewing(UUID uuid) {
        return moderatorPreviews.containsKey(uuid);
    }

    public boolean dismissModeratorPreview(Player moderator) {
        ModeratorMapPreview prev = moderatorPreviews.remove(moderator.getUniqueId());
        if (prev == null) return false;
        moderator.getInventory().setItem(prev.slot(), prev.previousMainHand());
        plugin.getDatabaseManager().releaseEaselMap(prev.mapView());
        return true;
    }

    public void dismissModeratorPreviewOffline(UUID uuid) {
        ModeratorMapPreview prev = moderatorPreviews.remove(uuid);
        if (prev != null) {
            plugin.getDatabaseManager().releaseEaselMap(prev.mapView());
        }
    }

    public void restoreInventoryIfPresent(Player player) {
        DatabaseManager db = plugin.getDatabaseManager();
        byte[] data = db.loadInventorySnapshot(player.getUniqueId());
        if (data != null) {
            try {
                ItemStack[] contents = ItemStack.deserializeItemsFromBytes(data);
                player.getInventory().setContents(contents);
            } catch (Exception e) {
                plugin.getLogger().severe("Failed to restore inventory snapshot for " + player.getName() + ": " + e.getMessage());
            } finally {
                db.deleteInventorySnapshot(player.getUniqueId());
            }
        }
    }

    public void shutdownAll() {
        for (UUID uuid : activeSessions.keySet().toArray(new UUID[0])) {
            endSession(uuid, true);
        }
        for (UUID uuid : moderatorPreviews.keySet().toArray(new UUID[0])) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) dismissModeratorPreview(p);
            else dismissModeratorPreviewOffline(uuid);
        }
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
