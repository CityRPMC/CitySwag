package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.ProtectionHook;
import com.cityswag.mannequin.Mannequin;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-tick Storefront Mannequin manager.
 * Registered ArmorStands run with {@code setCanTick(false)} and {@code setGravity(false)} (0.00 ms/tick idle CPU),
 * enforce strict per-chunk / per-brand caps, and provide 1-click client-packet "Try On" previews.
 */
public class MannequinManager extends Manager implements Listener {

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final Map<UUID, BukkitTask> activeTryOnTasks = new ConcurrentHashMap<>();

    public MannequinManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        for (Mannequin m : CitySwag.getDatabaseManager().getMannequins()) {
            Entity ent = Bukkit.getEntity(m.getEntityUuid());
            if (ent instanceof ArmorStand stand) {
                applyStandFlags(stand, m.getPose());
            }
        }
    }

    @Override
    public void close() {
        for (Map.Entry<UUID, BukkitTask> entry : activeTryOnTasks.entrySet()) {
            entry.getValue().cancel();
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null && p.isOnline()) {
                restoreRealEquipmentPackets(p);
            }
        }
        activeTryOnTasks.clear();
    }

    public Mannequin getMannequin(UUID entityUuid) {
        return CitySwag.getDatabaseManager().getMannequin(entityUuid);
    }

    public boolean isMannequin(Entity entity) {
        return entity instanceof ArmorStand && getMannequin(entity.getUniqueId()) != null;
    }

    public boolean canManage(Player player, Mannequin m) {
        if (player == null || m == null) return false;
        if (player.hasPermission("cityswag.command.staff")) return true;
        if (!m.isCorporate()) {
            return m.getOwnerUuid().equals(player.getUniqueId());
        }
        if (CityCorpHook.isAvailable()) {
            return CityCorpHook.hasRolePermission(m.getCorpId(), player.getUniqueId(),
                    CityCorpHook.PERM_MANAGE_FACTORIES);
        }
        return m.getOwnerUuid().equals(player.getUniqueId());
    }

    public List<Mannequin> listAccessible(Player player) {
        List<Mannequin> out = new ArrayList<>();
        for (Mannequin m : CitySwag.getDatabaseManager().getMannequins()) {
            if (canManage(player, m)) {
                out.add(m);
            }
        }
        out.sort(Comparator.comparingLong(Mannequin::getCreatedAt).reversed());
        return out;
    }

    public int countInChunk(String worldName, int chunkX, int chunkZ) {
        int count = 0;
        for (Mannequin m : CitySwag.getDatabaseManager().getMannequins()) {
            if (m.getChunkX() == chunkX && m.getChunkZ() == chunkZ
                    && m.getWorldName().equalsIgnoreCase(worldName)) {
                count++;
            }
        }
        return count;
    }

    public int countBySoloPlayer(UUID ownerUuid) {
        int count = 0;
        for (Mannequin m : CitySwag.getDatabaseManager().getMannequins()) {
            if (!m.isCorporate() && m.getOwnerUuid().equals(ownerUuid)) count++;
        }
        return count;
    }

    public int countByCorp(long corpId) {
        int count = 0;
        for (Mannequin m : CitySwag.getDatabaseManager().getMannequins()) {
            if (m.getCorpId() == corpId) count++;
        }
        return count;
    }

    /** Finds an ArmorStand the player is looking at within 5 blocks, or null. */
    public ArmorStand findTargetArmorStand(Player player) {
        Entity target = player.getTargetEntity(5);
        if (target instanceof ArmorStand stand && !stand.isMarker()) {
            return stand;
        }
        return null;
    }

    private static boolean hasNonSwagEquipment(ArmorStand stand) {
        EntityEquipment eq = stand.getEquipment();
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack it = eq.getItem(slot);
            if (it != null && !it.getType().isAir() && !GarmentItem.isGarment(it)) {
                return true;
            }
        }
        ItemStack main = eq.getItemInMainHand();
        ItemStack off = eq.getItemInOffHand();
        return (main != null && !main.getType().isAir()) || (off != null && !off.getType().isAir());
    }

    public Mannequin registerMannequin(Player player, ArmorStand stand, long corpId, String rawTitle) {
        if (stand == null || !stand.isValid() || isMannequin(stand)) return null;

        // Do not hijack studio Test Fit preview stands or armor stands holding vanilla gear
        if (!stand.isVisible() || stand.isMarker()) return null;
        if (hasNonSwagEquipment(stand)) {
            Text.send(player, "mannequin-must-be-empty");
            return null;
        }

        Block standBlock = stand.getLocation().getBlock();
        if (!ProtectionHook.canManageBlock(player, standBlock)) {
            Text.send(player, "factory-no-build");
            return null;
        }

        boolean bypass = player.hasPermission("cityswag.bypass.limits");
        World world = stand.getWorld();
        int chunkX = stand.getLocation().getBlockX() >> 4;
        int chunkZ = stand.getLocation().getBlockZ() >> 4;

        int maxChunk = Configuration.getMannequins().getInt("mannequins.max-per-chunk", 4);
        if (!bypass && countInChunk(world.getName(), chunkX, chunkZ) >= maxChunk) {
            Text.send(player, "mannequin-chunk-limit", "%max%", String.valueOf(maxChunk));
            return null;
        }

        String brandName = player.getName();
        long finalCorpId = 0L;
        if (corpId > 0 && CityCorpHook.isAvailable()) {
            if (!CityCorpHook.hasRolePermission(corpId, player.getUniqueId(), CityCorpHook.PERM_MANAGE_FACTORIES)) {
                Text.send(player, "corp-no-factory-perm");
                return null;
            }
            int maxCorp = Configuration.getMannequins().getInt("mannequins.max-per-corp", 8);
            if (!bypass && countByCorp(corpId) >= maxCorp) {
                Text.send(player, "mannequin-limit-reached", "%max%", String.valueOf(maxCorp));
                return null;
            }
            CityCorpHook.CorpSummary corpSummary = CityCorpHook.getCorporation(corpId, player.getUniqueId());
            brandName = (corpSummary == null || corpSummary.name().isBlank()) ? ("Corp #" + corpId) : corpSummary.name();
            finalCorpId = corpId;
        } else {
            int maxSolo = Configuration.getMannequins().getInt("mannequins.max-per-player", 4);
            if (!bypass && countBySoloPlayer(player.getUniqueId()) >= maxSolo) {
                Text.send(player, "mannequin-limit-reached", "%max%", String.valueOf(maxSolo));
                return null;
            }
        }

        String cleanTitle = (rawTitle == null || rawTitle.isBlank()) ? (brandName + " Display") : rawTitle.trim();
        if (cleanTitle.length() > 36) cleanTitle = cleanTitle.substring(0, 36);

        Mannequin created = new Mannequin(
                stand.getUniqueId(),
                world.getName(),
                chunkX,
                chunkZ,
                stand.getLocation().getX(),
                stand.getLocation().getY(),
                stand.getLocation().getZ(),
                player.getUniqueId(),
                player.getName(),
                finalCorpId,
                brandName,
                cleanTitle,
                Mannequin.PosePreset.CLASSIC,
                System.currentTimeMillis()
        );

        applyStandFlags(stand, created.getPose());
        CitySwag.getDatabaseManager().saveMannequin(created);
        player.playSound(stand.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.9f, 1.15f);
        Text.send(player, "mannequin-created", "%title%", created.getTitle());
        return created;
    }

    public void applyStandFlags(ArmorStand stand, Mannequin.PosePreset pose) {
        stand.setGravity(false);
        stand.setArms(true);
        stand.setBasePlate(true);
        stand.setInvulnerable(true);
        stand.setPersistent(true);
        stand.setCanTick(false);
        Mannequin.PosePreset p = pose == null ? Mannequin.PosePreset.CLASSIC : pose;
        stand.setHeadPose(p.getHead());
        stand.setRightArmPose(p.getRightArm());
        stand.setLeftArmPose(p.getLeftArm());
        stand.setRightLegPose(p.getRightLeg());
        stand.setLeftLegPose(p.getLeftLeg());
    }

    public ArmorStand resolveLoadedStand(Mannequin m) {
        if (m == null) return null;
        Entity ent = Bukkit.getEntity(m.getEntityUuid());
        return (ent instanceof ArmorStand stand && stand.isValid()) ? stand : null;
    }

    /** Equips a CitySwag garment from {@code player}'s storage slot onto {@code stand}, swapping any existing piece back. */
    public boolean equipFromPlayerStorage(Player player, Mannequin m, ArmorStand stand, int playerStorageSlot) {
        if (stand == null || !canManage(player, m)) return false;
        ItemStack[] storage = player.getInventory().getStorageContents();
        if (playerStorageSlot < 0 || playerStorageSlot >= storage.length) return false;
        ItemStack clicked = storage[playerStorageSlot];
        if (!GarmentItem.isGarment(clicked)) return false;

        if (CitySwag.getTailorManager().hasNonEmptyPockets(clicked)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "pocket-unequip-blocked");
            return false;
        }

        Garment garmentType = CitySwag.getTailorManager().resolveGarmentSlot(clicked);
        if (garmentType == null || !garmentType.isClothing() || garmentType.equipmentSlot == null) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "mannequin-clothing-only");
            return false;
        }
        EquipmentSlot targetSlot = garmentType.equipmentSlot;
        EntityEquipment eq = stand.getEquipment();
        ItemStack previous = eq.getItem(targetSlot);

        ItemStack oneToEquip = clicked.clone();
        oneToEquip.setAmount(1);

        if (clicked.getAmount() > 1) {
            if (previous != null && !previous.getType().isAir() && player.getInventory().firstEmpty() == -1) {
                Text.send(player, "inventory-full");
                return false;
            }
            clicked.setAmount(clicked.getAmount() - 1);
            storage[playerStorageSlot] = clicked;
            player.getInventory().setStorageContents(storage);
            if (previous != null && !previous.getType().isAir()) {
                player.getInventory().addItem(previous.clone());
            }
        } else {
            storage[playerStorageSlot] = (previous != null && !previous.getType().isAir()) ? previous.clone() : null;
            player.getInventory().setStorageContents(storage);
        }

        eq.setItem(targetSlot, oneToEquip);
        player.playSound(stand.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.85f, 1.15f);
        return true;
    }

    /** Removes one equipped garment from {@code stand} back into {@code player}'s inventory. */
    public boolean unequipSlotToPlayer(Player player, Mannequin m, ArmorStand stand, EquipmentSlot slot) {
        if (stand == null || !canManage(player, m)) return false;
        EntityEquipment eq = stand.getEquipment();
        ItemStack cur = eq.getItem(slot);
        if (cur == null || cur.getType().isAir()) return false;
        if (player.getInventory().firstEmpty() == -1) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "inventory-full");
            return false;
        }
        eq.setItem(slot, null);
        player.getInventory().addItem(cur.clone());
        player.playSound(stand.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 0.95f);
        return true;
    }

    /** Unregisters {@code m}, returning all equipped items to {@code actor} (or dropping at stand location) and restoring normal ArmorStand physics. */
    public void unregisterMannequin(Player actor, Mannequin m) {
        ArmorStand stand = resolveLoadedStand(m);
        if (stand != null) {
            EntityEquipment eq = stand.getEquipment();
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack piece = eq.getItem(slot);
                if (piece != null && !piece.getType().isAir()) {
                    eq.setItem(slot, null);
                    if (actor != null && actor.isOnline()) {
                        actor.getInventory().addItem(piece.clone()).values()
                                .forEach(over -> stand.getWorld().dropItemNaturally(stand.getLocation(), over));
                    } else {
                        stand.getWorld().dropItemNaturally(stand.getLocation(), piece.clone());
                    }
                }
            }
            stand.setInvulnerable(false);
            stand.setCanTick(true);
            stand.setGravity(true);
        }
        CitySwag.getDatabaseManager().deleteMannequin(m.getEntityUuid());
    }

    /** Sends a 12-second zero-item client equipment packet preview of {@code stand}'s outfit to {@code viewer}. */
    public void startTryOnPreview(Player viewer, ArmorStand stand) {
        if (viewer == null || !viewer.isOnline() || stand == null) return;
        cancelTryOnPreview(viewer);

        EntityEquipment eq = stand.getEquipment();
        Map<EquipmentSlot, ItemStack> previewItems = new EnumMap<>(EquipmentSlot.class);
        boolean anyUnsynced = false;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = eq.getItem(slot);
            if (GarmentItem.isGarment(piece)) {
                previewItems.put(slot, piece.clone());
                Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(piece));
                if (d != null && !d.isSyncedToNexo()) {
                    anyUnsynced = true;
                }
            }
        }
        if (previewItems.isEmpty()) {
            Text.send(viewer, "mannequin-empty");
            return;
        }

        if (anyUnsynced && CitySwag.getTempPackServer() != null) {
            CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(viewer);
        }

        int seconds = Math.clamp(Configuration.getMannequins().getInt("mannequins.try-on-seconds", 12), 5, 30);
        viewer.closeInventory();

        // Send after 2 ticks so the inventory-close equipment resync does not overwrite our preview packets
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!viewer.isOnline()) return;
            for (Map.Entry<EquipmentSlot, ItemStack> e : previewItems.entrySet()) {
                viewer.sendEquipmentChange(viewer, e.getKey(), e.getValue());
            }
            viewer.playSound(viewer.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.85f, 1.2f);
            Text.send(viewer, "mannequin-tryon-started", "%seconds%", String.valueOf(seconds));
        }, 2L);

        BukkitTask restoreTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            activeTryOnTasks.remove(viewer.getUniqueId());
            if (viewer.isOnline()) {
                restoreRealEquipmentPackets(viewer);
                Text.send(viewer, "mannequin-tryon-ended");
            }
        }, seconds * 20L + 2L);
        activeTryOnTasks.put(viewer.getUniqueId(), restoreTask);
    }

    public void cancelTryOnPreview(Player viewer) {
        BukkitTask prev = activeTryOnTasks.remove(viewer.getUniqueId());
        if (prev != null) {
            prev.cancel();
            if (viewer.isOnline()) {
                restoreRealEquipmentPackets(viewer);
            }
        }
    }

    private static void restoreRealEquipmentPackets(Player viewer) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack real = viewer.getInventory().getItem(slot);
            viewer.sendEquipmentChange(viewer, slot, real);
        }
    }

    // ---- Event Listeners ----

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteractAtMannequin(PlayerInteractAtEntityEvent event) {
        if (!(event.getRightClicked() instanceof ArmorStand stand)) return;
        Mannequin m = getMannequin(stand.getUniqueId());
        if (m == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();

        // Ensure any unsynced textures on the mannequin load for viewers clicking it
        EntityEquipment eq = stand.getEquipment();
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack piece = eq.getItem(slot);
            if (GarmentItem.isGarment(piece)) {
                Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(piece));
                if (d != null && !d.isSyncedToNexo() && CitySwag.getTempPackServer() != null) {
                    CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(player);
                    break;
                }
            }
        }

        if (player.isSneaking() && canManage(player, m)) {
            CitySwag.getMenuManager().openMannequinEditor(player, m);
        } else {
            CitySwag.getMenuManager().openMannequinShowcase(player, m);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onManipulateMannequin(PlayerArmorStandManipulateEvent event) {
        if (isMannequin(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamageMannequin(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof ArmorStand stand)) return;
        Mannequin m = getMannequin(stand.getUniqueId());
        if (m == null) return;
        event.setCancelled(true);
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) {
            if (entity instanceof ArmorStand stand) {
                Mannequin m = getMannequin(stand.getUniqueId());
                if (m != null) {
                    applyStandFlags(stand, m.getPose());
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClickEndTryOn(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && activeTryOnTasks.containsKey(player.getUniqueId())) {
            cancelTryOnPreview(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        BukkitTask task = activeTryOnTasks.remove(event.getPlayer().getUniqueId());
        if (task != null) task.cancel();
    }
}
