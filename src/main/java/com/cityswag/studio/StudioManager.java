package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.storage.DatabaseManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates active ArtMap-style studio sessions, crash-safe inventory snapshots,
 * studio hotbar assignment, and distance watchdogs.
 */
public class StudioManager {
    private final CitySwagPlugin plugin;
    private final Map<UUID, StudioSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, ItemFrame> pendingEaselSelection = new ConcurrentHashMap<>();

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
                    p.sendMessage(Component.text("Left easel range — your draft has been saved.", NamedTextColor.YELLOW));
                    endSession(p.getUniqueId(), true);
                }
            }
        }, 20L, 20L);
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
        String defaultBrand = plugin.getConfig().getString("branding.default-brand", "CitySwag Atelier");
        String defaultCollection = plugin.getConfig().getString("branding.default-collection", "Season 1");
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
                false,
                false,
                false,
                pixels,
                now,
                now
        );
        design.setPrimaryColorRgb(design.computeDominantRgb());
        plugin.getDatabaseManager().saveDesign(design);
        return design;
    }

    public void startSession(Player player, ItemFrame easelFrame, ClothingDesign design) {
        if (isInStudio(player.getUniqueId())) {
            endSession(player.getUniqueId(), true);
        }
        if (getSessionByEasel(easelFrame.getUniqueId()) != null) {
            player.sendMessage(Component.text("Another designer is currently using this easel.", NamedTextColor.RED));
            return;
        }

        // 1. Crash-safe inventory backup
        byte[] invBytes = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
        plugin.getDatabaseManager().saveInventorySnapshot(player.getUniqueId(), invBytes);

        // 2. Create MapView and mount on the easel ItemFrame
        MapView mapView = Bukkit.createMap(easelFrame.getWorld());
        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta mapMeta = (MapMeta) mapItem.getItemMeta();
        mapMeta.setMapView(mapView);
        mapItem.setItemMeta(mapMeta);
        easelFrame.setItem(mapItem, false);

        // 3. Spawn live client-side 3D TextDisplay mannequin preview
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

        // 4. Equip studio hotbar tools
        equipStudioHotbar(player);
        session.refreshVisuals(true);

        player.sendMessage(Component.text("Entered CitySwag Studio! ", NamedTextColor.GOLD)
                .append(Component.text("Right-click the easel to paint, Left-click to eyedropper. Sneak + click mannequin tool to rotate.", NamedTextColor.GRAY)));
    }

    private void equipStudioHotbar(Player player) {
        player.getInventory().clear();
        ClothingItemFactory f = plugin.getItemFactory();

        player.getInventory().setItem(0, f.createStudioTool(
                Material.FEATHER, "brush_1", "Fine Brush (1px)", NamedTextColor.AQUA,
                "Right-click easel to paint 1 pixel.", "Left-click easel to eyedropper."));
        player.getInventory().setItem(1, f.createStudioTool(
                Material.BRUSH, "brush_2", "Wide Brush (2px)", NamedTextColor.AQUA,
                "Right-click easel to paint 2x2 pixels."));
        player.getInventory().setItem(2, f.createStudioTool(
                Material.WATER_BUCKET, "fill", "Fill Bucket", NamedTextColor.BLUE,
                "Right-click a region to flood-fill."));
        player.getInventory().setItem(3, f.createStudioTool(
                Material.SPONGE, "eraser", "Eraser", NamedTextColor.RED,
                "Right-click easel to erase to transparent."));
        player.getInventory().setItem(4, f.createStudioTool(
                Material.RED_DYE, "palette", "Color Palette & Hex", NamedTextColor.LIGHT_PURPLE,
                "Right-click to open Color Swatches or enter a #HEX code."));
        player.getInventory().setItem(5, f.createStudioTool(
                Material.AMETHYST_SHARD, "mirror", "Toggle Symmetry / Rotate 3D", NamedTextColor.YELLOW,
                "Right-click: Toggle horizontal mirror symmetry.", "Left-click: Rotate 3D mannequin 45°."));
        player.getInventory().setItem(6, f.createStudioTool(
                Material.SPECTRAL_ARROW, "undo_redo", "Undo / Redo", NamedTextColor.GOLD,
                "Right-click: Undo last stroke.", "Left-click: Redo."));
        player.getInventory().setItem(7, f.createStudioTool(
                Material.SPYGLASS, "web_preview", "Web 3D Preview Link", NamedTextColor.GREEN,
                "Right-click to get a live 3D web preview link."));
        player.getInventory().setItem(8, f.createStudioTool(
                Material.EMERALD, "publish_exit", "Publish / Save & Exit", NamedTextColor.GREEN,
                "Right-click: Open Publish & Save menu.", "Left-click: Save draft & exit studio."));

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
            session.cleanup();
        }

        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null && player.isOnline()) {
            restoreInventoryIfPresent(player);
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
    }
}
