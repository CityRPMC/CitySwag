package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DesignStatus;
import com.cityswag.model.GarmentSlot;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.storage.DatabaseManager;
import com.cityswag.web.WebPreviewServer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages placed Design Easels (OAK_FENCE + OAK_PLANKS stand with floating label),
 * seated TextDisplay studio sessions (DisplayStudioBoard), and moderator 3D mannequin inspection.
 */
public class StudioManager {
    private final CitySwagPlugin plugin;
    private final PlayerSkinCache skinCache;
    private final Map<UUID, StudioSession> activeSessions = new ConcurrentHashMap<>();
    private final Map<UUID, DatabaseManager.PlacedEasel> pendingEaselSelection = new ConcurrentHashMap<>();
    private final Map<UUID, DisplayStudioBoard> moderatorPreviews = new ConcurrentHashMap<>();

    public StudioManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
        this.skinCache = new PlayerSkinCache(plugin);
        startHoverAndHudTask();
    }

    private void startHoverAndHudTask() {
        final int[] tick = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (activeSessions.isEmpty()) return;
            tick[0]++;
            boolean sendHud = (tick[0] % 10) == 0;
            for (StudioSession session : activeSessions.values()) {
                Player p = Bukkit.getPlayer(session.getDesignerUuid());
                if (p == null || !p.isOnline()) {
                    endSession(session.getDesignerUuid(), true);
                    continue;
                }
                session.updateHover(p);
                if (sendHud) {
                    p.sendActionBar(Component.text(session.getActiveRegion().label() + " · " + session.getActiveTool().getDisplayName(), NamedTextColor.AQUA)
                            .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                            .append(Component.text(PaletteUtil.toHex(session.getActiveColorRgb()),
                                    TextColor.color(session.getActiveColorRgb())))
                            .append(Component.text(" | R-Click: Draw · L-Click: Pick · F: Test Fit · Q: Undo · Shift: Exit", NamedTextColor.GRAY)));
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
     * Places a compact standing Design Easel (OAK_FENCE base + OAK_PLANKS top + floating TextDisplay sign).
     */
    public boolean spawnStandingEasel(Player player, Block groundBlock) {
        World world = groundBlock.getWorld();
        BlockFace facing = player.getFacing().getOppositeFace();
        if (facing != BlockFace.NORTH && facing != BlockFace.SOUTH
                && facing != BlockFace.EAST && facing != BlockFace.WEST) {
            facing = BlockFace.SOUTH;
        }

        Block leg = groundBlock.getRelative(BlockFace.UP);
        Block board = leg.getRelative(BlockFace.UP);
        if (!leg.isPassable() || !board.isPassable()) {
            player.sendMessage(Component.text("Clear 2 vertical blocks above this spot to place the easel.", NamedTextColor.RED));
            return false;
        }

        leg.setType(Material.OAK_FENCE, false);
        board.setType(Material.OAK_PLANKS, false);

        UUID easelId = UUID.randomUUID();
        Location labelLoc = board.getLocation().add(0.5, 1.15, 0.5);
        world.spawn(labelLoc, TextDisplay.class, td -> {
            td.setBillboard(Display.Billboard.CENTER);
            td.setBackgroundColor(Color.fromARGB(160, 18, 22, 32));
            td.text(Component.text("Design Easel\n", NamedTextColor.GOLD)
                    .append(Component.text("Right-click to paint", NamedTextColor.GRAY)));
            td.getPersistentDataContainer().set(plugin.getItemFactory().KEY_EASEL_GROUP, PersistentDataType.STRING, easelId.toString());
        });

        plugin.getDatabaseManager().saveEasel(new DatabaseManager.PlacedEasel(
                easelId,
                world.getName(),
                leg.getX(),
                leg.getY(),
                leg.getZ(),
                facing,
                player.getUniqueId()
        ));
        return true;
    }

    /**
     * Finds a placed easel matching the clicked leg (y) or board (y+1) block.
     */
    public DatabaseManager.PlacedEasel findEaselAtBlock(Block block) {
        if (block == null) return null;
        String w = block.getWorld().getName();
        int bx = block.getX(), by = block.getY(), bz = block.getZ();
        for (DatabaseManager.PlacedEasel e : plugin.getDatabaseManager().getAllEasels()) {
            if (e.worldName().equals(w) && e.x() == bx && e.z() == bz && (e.y() == by || e.y() + 1 == by)) {
                return e;
            }
        }
        return null;
    }

    public boolean removeStandingEasel(DatabaseManager.PlacedEasel easel) {
        if (getSessionByEasel(easel.frameUuid()) != null) return false;
        Location baseLoc = easel.toLocation();
        if (baseLoc != null && baseLoc.getWorld() != null) {
            Block leg = baseLoc.getBlock();
            Block board = leg.getRelative(BlockFace.UP);
            if (leg.getType() == Material.OAK_FENCE) leg.setType(Material.AIR, false);
            if (board.getType() == Material.OAK_PLANKS) board.setType(Material.AIR, false);

            String idStr = easel.frameUuid().toString();
            var key = plugin.getItemFactory().KEY_EASEL_GROUP;
            for (Entity ent : baseLoc.getWorld().getNearbyEntities(baseLoc, 3.0, 4.0, 3.0)) {
                if (idStr.equals(ent.getPersistentDataContainer().get(key, PersistentDataType.STRING))) {
                    ent.remove();
                }
            }
            baseLoc.getWorld().dropItemNaturally(baseLoc.clone().add(0.5, 0.5, 0.5), plugin.getItemFactory().createEaselItem());
        }
        plugin.getDatabaseManager().deleteEasel(easel.frameUuid());
        return true;
    }

    public void setPendingEasel(Player player, DatabaseManager.PlacedEasel easel) {
        pendingEaselSelection.put(player.getUniqueId(), easel);
    }

    public DatabaseManager.PlacedEasel getPendingEasel(Player player) {
        return pendingEaselSelection.get(player.getUniqueId());
    }

    public void clearPendingEasel(Player player) {
        pendingEaselSelection.remove(player.getUniqueId());
    }

    public PlayerSkinCache getSkinCache() { return skinCache; }
    public StudioSession getSession(UUID playerUuid) { return activeSessions.get(playerUuid); }
    public boolean isInStudio(UUID playerUuid) { return activeSessions.containsKey(playerUuid); }

    public StudioSession getSessionByEasel(UUID easelId) {
        for (StudioSession s : activeSessions.values()) {
            if (s.getEaselId().equals(easelId)) return s;
        }
        return null;
    }

    public ClothingDesign createNewDraft(Player designer, GarmentTemplate template) {
        String id = "cs_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        String defaultBrand = plugin.getConfig().getString("branding.default-brand", "Independent");
        String defaultCollection = plugin.getConfig().getString("branding.default-collection", "Core Line");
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
                template.generatePixels(),
                now,
                now
        );
        design.setPrimaryColorRgb(design.computeDominantRgb());
        plugin.getDatabaseManager().saveDesign(design);
        return design;
    }

    public void startSession(Player player, DatabaseManager.PlacedEasel easel, ClothingDesign design) {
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
        if (isInStudio(player.getUniqueId())) endSession(player.getUniqueId(), true);
        if (getSessionByEasel(easel.frameUuid()) != null) {
            player.sendMessage(Component.text("Someone else is using this easel.", NamedTextColor.RED));
            return;
        }

        Location easelBase = easel.toLocation();
        if (easelBase == null || easelBase.getWorld() == null) return;

        // 1. Crash-safe inventory backup
        byte[] invBytes = ItemStack.serializeItemsAsBytes(player.getInventory().getContents());
        plugin.getDatabaseManager().saveInventorySnapshot(player.getUniqueId(), invBytes);

        // 2. Spawn seamless TextDisplay canvas + 3D wooden mannequin
        Location origin = easelBase.clone().add(0.5, 0.0, 0.5);
        BlockFace facing = easel.facing();
        DisplayStudioBoard board = new DisplayStudioBoard(plugin, player, origin, facing);

        // 3. Seat player squarely in front of the canvas & mannequin
        Location returnLoc = player.getLocation().clone();
        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();
        Location seatLoc = origin.clone().add(
                facing.getModX() * 2.55 + rightX * 0.45,
                0.25,
                facing.getModZ() * 2.55 + rightZ * 0.45
        );
        seatLoc.setYaw(faceToYaw(facing.getOppositeFace()));
        seatLoc.setPitch(0f);

        ArmorStand seat = easelBase.getWorld().spawn(seatLoc, ArmorStand.class, stand -> {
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
                easel.frameUuid(),
                design,
                board,
                seat,
                returnLoc,
                maxUndo,
                () -> plugin.getWebPreviewServer().notifyDesignChanged(design.getId())
        );
        activeSessions.put(player.getUniqueId(), session);
        plugin.getWebPreviewServer().notifyDesignChanged(design.getId());

        java.util.Map<GarmentSlot, ClothingDesign> fullOutfit = resolveLiveOutfit(design);
        int[] cachedSkin = skinCache.getCached(player.getUniqueId());
        board.spawnFullStudio(design, fullOutfit, cachedSkin, session.getActiveRegion(), session.buildHeaderText());
        board.updateHeader(session.buildHeaderText(), session.getActiveColorRgb());
        setIdleLabelVisible(player, easel, false);
        equipStudioHotbar(player);

        if (cachedSkin == null) {
            skinCache.loadAsync(player, skinPixels -> {
                if (activeSessions.get(player.getUniqueId()) == session) {
                    board.setPlayerSkin(skinPixels, session.getDesign());
                }
            });
        }

        player.sendMessage(Component.text("Studio ready. ", NamedTextColor.GOLD)
                .append(Component.text("Right-Click to paint · Compass (slot 7) to switch sides · F for real-armor Test Fit · Q to undo · Shift to exit.", NamedTextColor.GRAY)));
        if (plugin.getWebPreviewServer().isRunning()) {
            sendLiveWebPreviewLink(player, design);
        }
    }

    /**
     * Collects the designer's latest non-revoked pieces from the same Brand + Collection
     * for the other armor slots so both the 3D mannequin and previews show the complete outfit.
     */
    public java.util.Map<GarmentSlot, ClothingDesign> resolveLiveOutfit(ClothingDesign active) {
        java.util.Map<GarmentSlot, ClothingDesign> map = new java.util.EnumMap<>(GarmentSlot.class);
        for (ClothingDesign candidate : plugin.getDatabaseManager().getAllDesigns()) {
            if (candidate.isRevoked() || candidate.getSlot() == active.getSlot()) continue;
            if (!candidate.getDesignerUuid().equals(active.getDesignerUuid())) continue;
            if (!candidate.getCollection().equalsIgnoreCase(active.getCollection())) continue;
            ClothingDesign existing = map.get(candidate.getSlot());
            if (existing == null || candidate.getUpdatedAt() > existing.getUpdatedAt()) {
                map.put(candidate.getSlot(), candidate);
            }
        }
        map.put(active.getSlot(), active);
        return map;
    }

    /**
     * Sends a clickable link to the live-updating 3D WebGL preview for this design.
     */
    public void sendLiveWebPreviewLink(Player player, ClothingDesign design) {
        String url = plugin.getWebPreviewServer().createPreviewUrl(design);
        if (url == null) {
            player.sendMessage(Component.text("Web 3D Preview server is disabled in config.yml.", NamedTextColor.YELLOW));
            return;
        }
        player.sendMessage(Component.text("Live 3D Web Preview: ", NamedTextColor.AQUA)
                .append(Component.text(url, NamedTextColor.GREEN)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(url))));
    }

    /**
     * Packages the designer's live draft outfit into a tiny ~5 KB temporary resource pack,
     * pushes it privately to just this designer (stacked on top of Nexo), and equips a real
     * private ArmorStand beside the easel with the exact final equippable armor items.
     */
    public void triggerTestFit(Player player) {
        StudioSession session = activeSessions.get(player.getUniqueId());
        if (session == null) return;
        if (!plugin.getWebPreviewServer().isRunning()) {
            player.sendMessage(Component.text("Test Fit requires web-preview.enabled: true in config.yml to serve the temporary preview pack.", NamedTextColor.RED));
            return;
        }

        DatabaseManager.PlacedEasel easel = plugin.getDatabaseManager().getEasel(session.getEaselId());
        if (easel == null || easel.toLocation() == null || easel.toLocation().getWorld() == null) return;

        java.util.Map<GarmentSlot, ClothingDesign> outfit = resolveLiveOutfit(session.getDesign());
        WebPreviewServer.TempPackInfo info = plugin.getWebPreviewServer().registerTempPreviewPack(outfit);
        if (info == null) {
            player.sendMessage(Component.text("Could not package Test Fit preview.", NamedTextColor.RED));
            return;
        }

        // Remove previous temporary pack from this player if one was active
        if (session.getActiveTestFitPackUuid() != null) {
            player.removeResourcePack(session.getActiveTestFitPackUuid());
            plugin.getWebPreviewServer().removeTempPreviewPack(session.getActiveTestFitPackId());
        }
        session.setActiveTestFitPack(info.packUuid(), info.packId());

        // Spawn or refresh a private real ArmorStand to the left of the easel facing the designer
        Location origin = easel.toLocation().clone().add(0.5, 0.0, 0.5);
        BlockFace facing = easel.facing();
        int rightX = facing.getModZ();
        int rightZ = -facing.getModX();
        Location standLoc = origin.clone().add(
                -rightX * 1.25 + facing.getModX() * 0.60,
                0.0,
                -rightZ * 1.25 + facing.getModZ() * 0.60
        );
        standLoc.setYaw(faceToYaw(facing) - 22f);
        standLoc.setPitch(0f);

        ArmorStand stand = session.getTestFitStand();
        if (stand == null || !stand.isValid()) {
            stand = origin.getWorld().spawn(standLoc, ArmorStand.class, s -> {
                s.setVisibleByDefault(false);
                s.setArms(true);
                s.setBasePlate(false);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setPersistent(false);
                s.setSilent(true);
                s.customName(Component.text("Test Fit (Real Armor)", NamedTextColor.GOLD));
                s.setCustomNameVisible(true);
            });
            player.showEntity(plugin, stand);
            session.setTestFitStand(stand);
        }

        EntityEquipment eq = stand.getEquipment();
        if (eq != null) {
            eq.clear();
            ClothingItemFactory factory = plugin.getItemFactory();
            for (java.util.Map.Entry<GarmentSlot, ClothingDesign> e : outfit.entrySet()) {
                GarmentSlot slot = e.getKey();
                ClothingDesign d = e.getValue();
                String assetId = info.assetIds().get(slot);
                if (assetId == null) continue;
                ItemStack piece = factory.createTestFitArmorPiece(slot, assetId, d.getPrimaryColorRgb());
                switch (slot) {
                    case HELMET -> eq.setHelmet(piece);
                    case CHESTPLATE -> eq.setChestplate(piece);
                    case LEGGINGS -> eq.setLeggings(piece);
                    case BOOTS -> eq.setBoots(piece);
                }
            }
            if (!outfit.containsKey(GarmentSlot.HELMET)) {
                ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta sm = (SkullMeta) skull.getItemMeta();
                sm.setOwningPlayer(player);
                skull.setItemMeta(sm);
                eq.setHelmet(skull);
            }
        }

        player.addResourcePack(
                info.packUuid(),
                info.url(),
                info.sha1(),
                "CitySwag Test Fit: loading live preview of your real armor.",
                false
        );
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 1.15f);
        player.sendMessage(Component.text("Test Fit updated on the Armor Stand to your left. ", NamedTextColor.GOLD)
                .append(Component.text("Press F again after more edits to refresh, or Shift to exit (auto-removes temp pack).", NamedTextColor.GRAY)));
    }

    private void equipStudioHotbar(Player player) {
        player.getInventory().clear();
        ClothingItemFactory f = plugin.getItemFactory();

        player.getInventory().setItem(0, f.createStudioTool(
                Material.FEATHER, "brush_1", "1px Brush", NamedTextColor.AQUA,
                "Hold Right-click on canvas to paint.",
                "Left-click canvas to pick color."));
        player.getInventory().setItem(1, f.createStudioTool(
                Material.BRUSH, "brush_2", "2px Brush", NamedTextColor.AQUA,
                "Hold Right-click to paint 2x2 strokes."));
        player.getInventory().setItem(2, f.createStudioTool(
                Material.WATER_BUCKET, "fill", "Fill Bucket", NamedTextColor.BLUE,
                "Right-click to flood-fill connected pixels."));
        player.getInventory().setItem(3, f.createStudioTool(
                Material.BLAZE_ROD, "shapes", "Shape Tool (Line / Box)", NamedTextColor.GOLD,
                "Left-click air: cycle Line, Outline Box, Filled Box.",
                "Right-click two pixels on the canvas to draw."));
        player.getInventory().setItem(4, f.createStudioTool(
                Material.SPONGE, "eraser", "Eraser", NamedTextColor.RED,
                "Hold Right-click to erase to transparent."));
        player.getInventory().setItem(5, f.createStudioTool(
                Material.RED_DYE, "palette", "Color Palette", NamedTextColor.LIGHT_PURPLE,
                "Right-click: swatches, saved colors, or #HEX."));
        player.getInventory().setItem(6, f.createStudioTool(
                Material.COMPASS, "switch_side", "Switch Side / Rotate 3D", NamedTextColor.YELLOW,
                "Right-click: next garment panel (auto-rotates mannequin).",
                "Left-click: manually rotate 3D mannequin 45 degrees."));
        player.getInventory().setItem(7, f.createStudioTool(
                Material.AMETHYST_SHARD, "mirror_underlay", "Symmetry / Leather Base", NamedTextColor.GREEN,
                "Right-click: toggle horizontal mirror symmetry.",
                "Left-click: toggle Leather Armor underlay on mannequin."));
        player.getInventory().setItem(8, f.createStudioTool(
                Material.EMERALD, "publish_exit", "Submit / Save & Exit", NamedTextColor.GREEN,
                "Right-click: open Submit / Publish menu.",
                "Left-click (or Shift): save draft and exit."));

        player.getInventory().setHeldItemSlot(0);
    }

    public void endSession(UUID playerUuid, boolean saveDraft) {
        plugin.getMenuManager().clearPrompt(playerUuid);
        StudioSession session = activeSessions.remove(playerUuid);
        if (session != null) {
            if (saveDraft) {
                session.getDesign().setPrimaryColorRgb(session.getDesign().computeDominantRgb());
                plugin.getDatabaseManager().saveDesign(session.getDesign());
            }
            session.cleanup();

            Player p = Bukkit.getPlayer(playerUuid);
            if (session.getActiveTestFitPackUuid() != null) {
                if (p != null && p.isOnline()) {
                    p.removeResourcePack(session.getActiveTestFitPackUuid());
                }
                plugin.getWebPreviewServer().removeTempPreviewPack(session.getActiveTestFitPackId());
                session.setActiveTestFitPack(null, null);
            }
            if (p != null && p.isOnline()) {
                DatabaseManager.PlacedEasel easel = plugin.getDatabaseManager().getEasel(session.getEaselId());
                if (easel != null) setIdleLabelVisible(p, easel, true);
                if (session.getReturnLocation() != null) {
                    p.teleport(session.getReturnLocation());
                }
            }
        }

        Player player = Bukkit.getPlayer(playerUuid);
        if (player != null && player.isOnline()) {
            restoreInventoryIfPresent(player);
        }
    }

    private void setIdleLabelVisible(Player player, DatabaseManager.PlacedEasel easel, boolean visible) {
        Location baseLoc = easel.toLocation();
        if (baseLoc == null || baseLoc.getWorld() == null) return;
        String idStr = easel.frameUuid().toString();
        var key = plugin.getItemFactory().KEY_EASEL_GROUP;
        for (Entity ent : baseLoc.getWorld().getNearbyEntities(baseLoc, 3.0, 4.0, 3.0)) {
            if (ent instanceof TextDisplay && idStr.equals(ent.getPersistentDataContainer().get(key, PersistentDataType.STRING))) {
                if (visible) player.showEntity(plugin, ent);
                else player.hideEntity(plugin, ent);
            }
        }
    }

    // ---- Seamless 3D Wooden Mannequin Moderator Inspection ----

    public void showModeratorPreview(Player moderator, ClothingDesign design) {
        dismissModeratorPreview(moderator);
        BlockFace face = moderator.getFacing().getOppositeFace();
        if (face != BlockFace.NORTH && face != BlockFace.SOUTH && face != BlockFace.EAST && face != BlockFace.WEST) {
            face = BlockFace.SOUTH;
        }
        Location inFront = moderator.getLocation().getBlock().getRelative(moderator.getFacing(), 2).getLocation().add(0.5, 0.0, 0.5);
        DisplayStudioBoard preview = new DisplayStudioBoard(plugin, moderator, inFront.clone().add(-face.getModZ() * 1.45, 0, face.getModX() * 1.45), face);
        int[] cachedSkin = skinCache.getCached(moderator.getUniqueId());
        preview.spawnMannequinOnly(design, cachedSkin);
        moderatorPreviews.put(moderator.getUniqueId(), preview);
        if (cachedSkin == null) {
            skinCache.loadAsync(moderator, skinPixels -> {
                if (moderatorPreviews.get(moderator.getUniqueId()) == preview) {
                    preview.setPlayerSkin(skinPixels, design);
                }
            });
        }
        moderator.sendMessage(Component.text("Inspecting '" + design.getName() + "' by " + design.getDesignerName()
                + ". Press Shift to return to Moderation Queue.", NamedTextColor.AQUA));
    }

    public boolean isModeratorPreviewing(UUID uuid) {
        return moderatorPreviews.containsKey(uuid);
    }

    public boolean dismissModeratorPreview(Player moderator) {
        DisplayStudioBoard prev = moderatorPreviews.remove(moderator.getUniqueId());
        if (prev == null) return false;
        prev.destroyAll();
        return true;
    }

    public void restoreInventoryIfPresent(Player player) {
        DatabaseManager db = plugin.getDatabaseManager();
        byte[] data = db.loadInventorySnapshot(player.getUniqueId());
        if (data != null) {
            try {
                player.getInventory().setContents(ItemStack.deserializeItemsFromBytes(data));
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
        for (DisplayStudioBoard prev : moderatorPreviews.values()) {
            prev.destroyAll();
        }
        moderatorPreviews.clear();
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
