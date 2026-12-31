package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.closet.ClosetOutfit;
import com.cityswag.designs.Garment;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Event-driven Wardrobe Closet manager (0 background tick tasks).
 * Citizens can view their 5 saved outfits anywhere, and store/swap/withdraw empty-pocketed
 * CitySwag clothes, jewelry, and bags when standing near a Loom outside PvP combat and police cuffs.
 */
public class ClosetManager extends Manager implements Listener {

    private static final EquipmentSlot[] ARMOR_ORDER = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final List<Garment> ACCESSORY_ORDER = AccessoryLoadout.SLOTS; // indices 4..9

    private final Map<UUID, Long> lastPvpCombatMs = new ConcurrentHashMap<>();

    public ClosetManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public void close() {
        lastPvpCombatMs.clear();
    }

    public int getMaxOutfits() {
        return Math.clamp(Configuration.getMannequins().getInt("closet.max-outfits", ClosetOutfit.MAX_OUTFITS), 1, 5);
    }

    public boolean isInCombatCooldown(Player player) {
        long last = lastPvpCombatMs.getOrDefault(player.getUniqueId(), 0L);
        if (last <= 0L) return false;
        long cooldownMs = Math.max(0L, Configuration.getMannequins().getLong("closet.combat-cooldown-seconds", 15L)) * 1000L;
        return (System.currentTimeMillis() - last) < cooldownMs;
    }

    public long remainingCombatSeconds(Player player) {
        long last = lastPvpCombatMs.getOrDefault(player.getUniqueId(), 0L);
        long cooldownMs = Math.max(0L, Configuration.getMannequins().getLong("closet.combat-cooldown-seconds", 15L)) * 1000L;
        long remMs = cooldownMs - (System.currentTimeMillis() - last);
        return Math.max(1L, (remMs + 999L) / 1000L);
    }

    public boolean hasNearbyLoomForSwap(Player player) {
        return player.hasPermission("cityswag.bypass.limits")
                || CitySwag.getPaintManager().getNearbyRememberedLoom(player) != null;
    }

    /** Validates that {@code player} is allowed to store, swap, or withdraw Closet items right now. */
    public boolean checkCanSwap(Player player) {
        if (CitySwag.getTailorManager().isRestrictedByPolice(player)) {
            Text.send(player, "pockets-cuffed");
            return false;
        }
        if (isInCombatCooldown(player)) {
            Text.send(player, "closet-combat-cooldown", "%seconds%", String.valueOf(remainingCombatSeconds(player)));
            return false;
        }
        if (!hasNearbyLoomForSwap(player)) {
            Text.send(player, "closet-loom-required");
            return false;
        }
        return true;
    }

    /** Stores currently worn empty-pocketed CitySwag clothes, jewelry & bag into an empty Closet slot. */
    public boolean storeCurrentOutfit(Player player, int slotIdx) {
        if (!checkCanSwap(player)) return false;
        TailorManager tm = CitySwag.getTailorManager();
        tm.closeOpenPocketsIfAny(player);

        ClosetOutfit existing = CitySwag.getDatabaseManager().getClosetOutfit(player.getUniqueId(), slotIdx);
        if (existing != null && !existing.isEmpty()) {
            return swapOutfit(player, slotIdx);
        }

        PlayerInventory inv = player.getInventory();
        for (EquipmentSlot eq : ARMOR_ORDER) {
            ItemStack worn = inv.getItem(eq);
            if (tm.hasNonEmptyPockets(worn)) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                Text.send(player, "pocket-unequip-blocked");
                return false;
            }
        }
        AccessoryLoadout acc = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        ItemStack wornBag = acc.get(Garment.BACK);
        if (tm.hasNonEmptyPockets(wornBag)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "bag-unequip-blocked");
            return false;
        }

        String name = existing != null ? existing.getName() : ClosetOutfit.defaultName(slotIdx);
        ClosetOutfit stored = new ClosetOutfit(player.getUniqueId(), slotIdx, name, null, System.currentTimeMillis());
        int moved = 0;

        for (int i = 0; i < ARMOR_ORDER.length; i++) {
            ItemStack worn = inv.getItem(ARMOR_ORDER[i]);
            if (GarmentItem.isGarment(worn)) {
                stored.setItem(i, worn.clone());
                inv.setItem(ARMOR_ORDER[i], null);
                moved++;
            }
        }

        boolean accChanged = false;
        for (int j = 0; j < ACCESSORY_ORDER.size(); j++) {
            Garment slot = ACCESSORY_ORDER.get(j);
            ItemStack equipped = acc.get(slot);
            if (!GarmentItem.isGarment(equipped)) continue;
            // Keep the player's ONE Primary Active Wedding Ring on their finger unless manually unequipped
            if (slot == Garment.FINGER && tm.isProtectedPrimaryWeddingRing(player.getUniqueId(), acc, equipped)) {
                continue;
            }
            stored.setItem(4 + j, equipped.clone());
            acc.set(slot, null);
            accChanged = true;
            moved++;
        }

        if (moved == 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "closet-nothing-worn");
            return false;
        }

        if (accChanged) {
            CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
            if (CitySwag.getRiderRenderer() != null) {
                CitySwag.getRiderRenderer().refreshOwner(player);
            }
        }
        CitySwag.getDatabaseManager().saveClosetOutfit(stored);
        tm.recalculatePlayerAttributes(player);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.85f, 1.1f);
        Text.send(player, "closet-stored", "%name%", stored.getName());
        return true;
    }

    /** Atomically swaps the player's worn CitySwag clothes & accessories with Closet slot {@code slotIdx}. */
    public boolean swapOutfit(Player player, int slotIdx) {
        if (!checkCanSwap(player)) return false;
        TailorManager tm = CitySwag.getTailorManager();
        tm.closeOpenPocketsIfAny(player);

        ClosetOutfit target = CitySwag.getDatabaseManager().getClosetOutfit(player.getUniqueId(), slotIdx);
        if (target == null || target.isEmpty()) {
            return storeCurrentOutfit(player, slotIdx);
        }

        PlayerInventory inv = player.getInventory();
        int displacedNonSwag = 0;
        for (int i = 0; i < ARMOR_ORDER.length; i++) {
            ItemStack worn = inv.getItem(ARMOR_ORDER[i]);
            if (tm.hasNonEmptyPockets(worn)) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                Text.send(player, "pocket-unequip-blocked");
                return false;
            }
            ItemStack incoming = target.getItem(i);
            if (incoming != null && worn != null && !worn.getType().isAir() && !GarmentItem.isGarment(worn)) {
                displacedNonSwag++;
            }
        }

        AccessoryLoadout acc = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        if (tm.hasNonEmptyPockets(acc.get(Garment.BACK))) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "bag-unequip-blocked");
            return false;
        }

        if (displacedNonSwag > countEmptyStorageSlots(inv)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "inventory-full");
            return false;
        }

        ItemStack[] nextClosetItems = new ItemStack[ClosetOutfit.TOTAL_SLOTS];
        List<ItemStack> displacedVanilla = new ArrayList<>();
        boolean needsUnsyncedPack = false;

        for (int i = 0; i < ARMOR_ORDER.length; i++) {
            EquipmentSlot eq = ARMOR_ORDER[i];
            ItemStack worn = inv.getItem(eq);
            ItemStack incoming = target.getItem(i);

            if (GarmentItem.isGarment(worn)) {
                nextClosetItems[i] = worn.clone();
                inv.setItem(eq, null);
            } else if (incoming != null && worn != null && !worn.getType().isAir()) {
                displacedVanilla.add(worn.clone());
                inv.setItem(eq, null);
            }

            if (incoming != null) {
                inv.setItem(eq, incoming.clone());
                var d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(incoming));
                if (d != null && !d.isSyncedToNexo()) {
                    needsUnsyncedPack = true;
                }
            }
        }

        boolean accChanged = false;
        for (int j = 0; j < ACCESSORY_ORDER.size(); j++) {
            Garment slot = ACCESSORY_ORDER.get(j);
            int closetCol = 4 + j;
            ItemStack wornAcc = acc.get(slot);
            ItemStack incomingAcc = target.getItem(closetCol);

            // Preserve equipped Primary Active Wedding Ring if the saved Closet outfit has no ring in FINGER
            if (slot == Garment.FINGER
                    && tm.isProtectedPrimaryWeddingRing(player.getUniqueId(), acc, wornAcc)
                    && incomingAcc == null) {
                continue;
            }

            if (GarmentItem.isGarment(wornAcc)) {
                nextClosetItems[closetCol] = wornAcc.clone();
                acc.set(slot, null);
                accChanged = true;
            }
            if (incomingAcc != null) {
                acc.set(slot, incomingAcc.clone());
                accChanged = true;
                var d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(incomingAcc));
                if (d != null && !d.isSyncedToNexo()) {
                    needsUnsyncedPack = true;
                }
            }
        }

        for (ItemStack extra : displacedVanilla) {
            inv.addItem(extra);
        }

        if (accChanged) {
            CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
            if (CitySwag.getRiderRenderer() != null) {
                CitySwag.getRiderRenderer().refreshOwner(player);
            }
        }

        ClosetOutfit updated = new ClosetOutfit(
                player.getUniqueId(), slotIdx, target.getName(), nextClosetItems, System.currentTimeMillis());
        CitySwag.getDatabaseManager().saveClosetOutfit(updated);

        if (needsUnsyncedPack && CitySwag.getTempPackServer() != null) {
            CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(player);
        }
        tm.recalculatePlayerAttributes(player);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.9f, 1.15f);
        Text.send(player, "closet-equipped", "%name%", target.getName());
        return true;
    }

    /** Withdraws all pieces from Closet slot {@code slotIdx} directly into {@code player}'s inventory. */
    public boolean withdrawOutfit(Player player, int slotIdx) {
        if (!checkCanSwap(player)) return false;
        ClosetOutfit target = CitySwag.getDatabaseManager().getClosetOutfit(player.getUniqueId(), slotIdx);
        if (target == null || target.isEmpty()) return false;

        PlayerInventory inv = player.getInventory();
        if (countEmptyStorageSlots(inv) < target.pieceCount()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "inventory-full");
            return false;
        }

        for (int i = 0; i < ClosetOutfit.TOTAL_SLOTS; i++) {
            ItemStack piece = target.getItem(i);
            if (piece != null) {
                inv.addItem(piece);
            }
        }
        ClosetOutfit cleared = new ClosetOutfit(
                player.getUniqueId(), slotIdx, target.getName(), null, System.currentTimeMillis());
        CitySwag.getDatabaseManager().saveClosetOutfit(cleared);
        player.playSound(player.getLocation(), Sound.ITEM_BUNDLE_REMOVE_ONE, 0.8f, 1.1f);
        Text.send(player, "closet-withdrawn", "%name%", target.getName());
        return true;
    }

    private static int countEmptyStorageSlots(PlayerInventory inv) {
        int empty = 0;
        for (ItemStack it : inv.getStorageContents()) {
            if (it == null || it.getType().isAir()) empty++;
        }
        return empty;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker != null && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            long now = System.currentTimeMillis();
            lastPvpCombatMs.put(victim.getUniqueId(), now);
            lastPvpCombatMs.put(attacker.getUniqueId(), now);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastPvpCombatMs.remove(event.getPlayer().getUniqueId());
    }
}
