package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DesignStatus;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages active easel drawing sessions, pooled MapView reuse, moderator 3D previews,
 * and crash-safe player inventory snapshots.
 */
public class StudioManager {
    private final CitySwagPlugin plugin;
    private final Map<UUID, StudioSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, ItemFrame> pendingEaselSelection = new ConcurrentHashMap<>();
    private final Map<UUID, MannequinPreview> moderatorPreviews = new ConcurrentHashMap<>();

    public StudioManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
        startDistanceWatchdog();
    }

    private void startDistanceWatchdog() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            double maxDist = plugin.getConfig().getDouble("studio.max-distance", 7.0);
            double maxDistSq = maxDist * maxDist;
            for (StudioSession session : activeSessions.values()) {
                Player p = Bukkit.getPlayer(session.getDesignerUuid());
                if (p == null || !p.isOnline()) {
                    endSession(session.getDesignerUuid(), true);
                    continue;
                }
                if (!session.getEaselFrame().isValid()
                        || !p.getWorld().equals(session.getEaselFrame().getWorld())
                        || p.getLocation().distanceSquared(session.getEaselFrame().getLocation()) > maxDistSq) {
                    p.sendMessage(Component.text("Left easel range. Draft saved.", NamedTextColor.YELLOW));
                    endSession(p.getUniqueId(), true);
                }
            }
        }, 20L, 20L);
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
            if (s.getEaselFrame().getUniqueId().equals(frameUuid)) {
                return s;
            }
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
        dismissModeratorPreview(player.getUniqueId());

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

        byte[] invBytes = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
        plugin.getDatabaseManager().saveInventorySnapshot(player.getUniqueId(), invBytes);

        MapView mapView = plugin.getDatabaseManager().acquireEaselMap(easelFrame.getWorld());
        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta mapMeta = (MapMeta) mapItem.getItemMeta();
        mapMeta.setMapView(mapView);
        mapItem.setItemMeta(mapMeta);
        easelFrame.setItem(mapItem, false);

        MannequinPreview mannequin = null;
        if (plugin.getConfig().getBoolean("studio.mannequin-preview-enabled", true)) {
            mannequin = new MannequinPreview(plugin, player, easelFrame.getLocation(), easelFrame.getFacing());
            mannequin.spawn(design);
        }

        int maxUndo = plugin.getConfig().getInt("studio.max-undo-steps", 40);
        StudioSession session = new StudioSession(
                player.getUniqueId(),
                design,
                easelFrame,
                mapView,
                mannequin,
                maxUndo
        );
        activeSessions.put(player.getUniqueId(), session);

        equipStudioHotbar(player);
        session.refreshVisuals(true);

        player.sendMessage(Component.text("Studio active. ", NamedTextColor.GOLD)
                .append(Component.text("Right-click easel to draw, Left-click to pick color, press Q to undo.", NamedTextColor.GRAY)));
    }

    private void equipStudioHotbar(Player player) {
        player.getInventory().clear();
        ClothingItemFactory f = plugin.getItemFactory();

        player.getInventory().setItem(0, f.createStudioTool(
                Material.FEATHER, "brush_1", "1px Brush", NamedTextColor.AQUA,
                "Right-click easel: paint 1 pixel.", "Left-click easel: eyedropper."));
        player.getInventory().setItem(1, f.createStudioTool(
                Material.BRUSH, "brush_2", "2px Brush", NamedTextColor.AQUA,
                "Right-click easel: paint 2x2 pixels."));
        player.getInventory().setItem(2, f.createStudioTool(
                Material.WATER_BUCKET, "fill", "Fill Bucket", NamedTextColor.BLUE,
                "Right-click a UV panel to flood-fill."));
        player.getInventory().setItem(3, f.createStudioTool(
                Material.BLAZE_ROD, "shapes", "Shape Tool (Line / Box)", NamedTextColor.GOLD,
                "Sneak + Right-click air: cycle Line, Outline Box, Filled Box.",
                "Click two points inside a UV panel to draw."));
        player.getInventory().setItem(4, f.createStudioTool(
                Material.SPONGE, "eraser", "Eraser", NamedTextColor.RED,
                "Right-click easel: clear pixel to transparent."));
        player.getInventory().setItem(5, f.createStudioTool(
                Material.RED_DYE, "palette", "Color Palette", NamedTextColor.LIGHT_PURPLE,
                "Right-click: swatches, saved colors, or #HEX input."));
        player.getInventory().setItem(6, f.createStudioTool(
                Material.AMETHYST_SHARD, "mirror", "Symmetry & 3D Turn", NamedTextColor.YELLOW,
                "Right-click: toggle horizontal symmetry.",
                "Left-click: rotate 3D mannequin 45 degrees."));
        player.getInventory().setItem(7, f.createStudioTool(
                Material.SPYGLASS, "web_preview", "Web Preview & Redo", NamedTextColor.GREEN,
                "Right-click: open Web 3D Preview link.",
                "Left-click: redo last undone stroke (Q = undo)."));
        player.getInventory().setItem(8, f.createStudioTool(
                Material.EMERALD, "publish_exit", "Publish or Save", NamedTextColor.GREEN,
                "Right-click: submit/publish menu.",
                "Left-click: save draft and exit studio."));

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
                session.getEaselFrame().setItem(null, false);
            }
            plugin.getDatabaseManager().releaseEaselMap(session.getMapView());
            session.cleanup();
        }

        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null && player.isOnline()) {
            restoreInventoryIfPresent(player);
        }
    }

    // ---- Moderator 3D Mannequin Inspection ----

    public void showModeratorPreview(Player moderator, ClothingDesign design) {
        dismissModeratorPreview(moderator.getUniqueId());
        BlockFace face = moderator.getFacing().getOppositeFace();
        Location frontLoc = moderator.getLocation().getBlock().getRelative(moderator.getFacing(), 2).getLocation();
        MannequinPreview preview = new MannequinPreview(plugin, moderator, frontLoc, face);
        preview.spawn(design);
        moderatorPreviews.put(moderator.getUniqueId(), preview);
        moderator.sendMessage(Component.text("Previewing '" + design.getName() + "' by " + design.getDesignerName()
                + ". Sneak to close preview.", NamedTextColor.AQUA));
    }

    public boolean dismissModeratorPreview(UUID uuid) {
        MannequinPreview prev = moderatorPreviews.remove(uuid);
        if (prev != null) {
            prev.destroy();
            return true;
        }
        return false;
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
            dismissModeratorPreview(uuid);
        }
    }
}
