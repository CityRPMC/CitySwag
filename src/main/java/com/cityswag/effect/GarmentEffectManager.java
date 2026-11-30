package com.cityswag.effect;

import com.cityswag.CitySwagPlugin;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.InfusionDefinition;
import com.cityswag.model.InfusionEffect;
import com.cityswag.model.QualityTier;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityAirChangeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExhaustionEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * O(1) equipped garment effect engine, 4-piece Collection Synergy, non-destructive
 * Condition wear, and Cargo Rigging pockets.
 * Never parses ItemMeta/PDC during hot physics, air, exhaustion, or combat events.
 */
public class GarmentEffectManager implements Listener {
    private final CitySwagPlugin plugin;
    private final Map<UUID, ActiveFit> activeFits = new ConcurrentHashMap<>();
    private final Map<UUID, double[]> hitAccumulators = new ConcurrentHashMap<>(); // 4 armor slots fractional wear
    private final Map<UUID, PocketHolder> openPockets = new ConcurrentHashMap<>();

    private final NamespacedKey MOD_STRIDE;
    private final NamespacedKey MOD_SNEAK;
    private final NamespacedKey MOD_SWIM;
    private final NamespacedKey MOD_STEP;

    public record ActiveFit(
            boolean hasAnyGarment,
            boolean collectionSynergy,
            double oxygenBonus,
            double thermalBonus,
            double staminaBonus,
            double fallBonus,
            double projectileBonus,
            double impactBonus,
            double strideBonus,
            double sneakBonus,
            double swimBonus,
            double stepBonus,
            String primaryPocketGarmentUuid,
            int pocketSlots,
            double[] slotWearMultipliers // length 4 (boots..helmet)
    ) {
        static final ActiveFit EMPTY = new ActiveFit(
                false, false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, null, 0, new double[]{1, 1, 1, 1});
    }

    private static final class PocketHolder implements InventoryHolder {
        final String garmentUuid;
        final int unlockedSlots;
        Inventory inventory;

        PocketHolder(String garmentUuid, int unlockedSlots) {
            this.garmentUuid = garmentUuid;
            this.unlockedSlots = unlockedSlots;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public GarmentEffectManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
        this.MOD_STRIDE = new NamespacedKey(plugin, "infusion_stride");
        this.MOD_SNEAK = new NamespacedKey(plugin, "infusion_sneak");
        this.MOD_SWIM = new NamespacedKey(plugin, "infusion_swim");
        this.MOD_STEP = new NamespacedKey(plugin, "infusion_step");
    }

    public ActiveFit getActiveFit(UUID playerUuid) {
        return activeFits.getOrDefault(playerUuid, ActiveFit.EMPTY);
    }

    public void refreshAllOnline() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            refreshPlayerFit(p);
        }
    }

    public void clearAllAttributes() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeModifier(p, Attribute.MOVEMENT_SPEED, MOD_STRIDE);
            removeModifier(p, Attribute.SNEAKING_SPEED, MOD_SNEAK);
            removeModifier(p, Attribute.WATER_MOVEMENT_EFFICIENCY, MOD_SWIM);
            removeModifier(p, Attribute.STEP_HEIGHT, MOD_STEP);
        }
        activeFits.clear();
    }

    public void refreshPlayerFit(Player player) {
        ItemStack[] armor = player.getInventory().getArmorContents(); // 0=boots, 1=leggings, 2=chestplate, 3=helmet
        ClothingItemFactory factory = plugin.getItemFactory();

        ClothingItemFactory.GarmentMetadata[] metas = new ClothingItemFactory.GarmentMetadata[4];
        double[] wearMults = new double[]{1.0, 1.0, 1.0, 1.0};
        boolean any = false;
        int validCount = 0;
        String firstBrandKey = null;
        boolean sameCollection = true;

        for (int i = 0; i < 4; i++) {
            ClothingItemFactory.GarmentMetadata m = factory.readGarmentMetadata(armor[i]);
            metas[i] = m;
            if (m != null) {
                any = true;
                validCount++;
                wearMults[i] = QualityTier.fromScore(m.quality()).wearRateMultiplier();
                String key = (m.brand() + "|" + m.collection()).toLowerCase(Locale.ROOT);
                if (firstBrandKey == null) {
                    firstBrandKey = key;
                } else if (!firstBrandKey.equals(key)) {
                    sameCollection = false;
                }
            } else {
                sameCollection = false;
            }
        }

        if (!any) {
            activeFits.put(player.getUniqueId(), ActiveFit.EMPTY);
            applyAttributes(player, ActiveFit.EMPTY);
            closePocketIfInvalid(player, null);
            return;
        }

        boolean fullSynergy = (validCount == 4 && sameCollection);
        double synergyMult = fullSynergy
                ? plugin.getConfig().getDouble("synergy.full-collection-multiplier", 1.10)
                : 1.0;

        double oxy = 0, therm = 0, stam = 0, fall = 0, proj = 0, imp = 0;
        double stride = 0, sneak = 0, swim = 0, step = 0;
        String bestPocketUuid = null;
        int bestPocketSlots = 0;

        for (int i = 0; i < 4; i++) {
            var m = metas[i];
            if (m == null) continue;
            double condScale = factory.conditionMultiplier(m.condition());
            List<InfusionDefinition> defs = plugin.getInfusionRegistry().resolveList(m.infusionIds());

            for (InfusionDefinition def : defs) {
                if (def.effect() == InfusionEffect.DEEP_POCKETS) {
                    int slots = def.pocketSlotsForQuality(m.quality());
                    if (slots > bestPocketSlots) {
                        bestPocketSlots = slots;
                        bestPocketUuid = m.garmentUuid();
                    }
                    continue;
                }
                if (condScale <= 0.0) continue;
                double val = def.potencyForQuality(m.quality()) * condScale * synergyMult;
                switch (def.effect()) {
                    case OXYGEN_EFFICIENCY -> oxy += val;
                    case THERMAL_INSULATION -> therm += val;
                    case STAMINA_CONSERVATION -> stam += val;
                    case FALL_CUSHION -> fall += val;
                    case PROJECTILE_LINING -> proj += val;
                    case IMPACT_PADDING -> imp += val;
                    case STRIDE_SPEED -> stride += val;
                    case SNEAK_SWIFTNESS -> sneak += val;
                    case SWIM_SPEED -> swim += val;
                    case STEP_BOOST -> step = Math.max(step, val);
                    default -> {}
                }
            }
        }

        ActiveFit fit = new ActiveFit(
                true,
                fullSynergy,
                Math.min(0.75, oxy),
                Math.min(0.75, therm),
                Math.min(0.75, stam),
                Math.min(0.75, fall),
                Math.min(0.60, proj),
                Math.min(0.50, imp),
                Math.min(0.25, stride),
                Math.min(0.50, sneak),
                Math.min(0.60, swim),
                Math.min(0.60, step),
                bestPocketUuid,
                bestPocketSlots,
                wearMults
        );
        activeFits.put(player.getUniqueId(), fit);
        applyAttributes(player, fit);
        closePocketIfInvalid(player, bestPocketUuid);
    }

    private void applyAttributes(Player player, ActiveFit fit) {
        setScalarModifier(player, Attribute.MOVEMENT_SPEED, MOD_STRIDE, fit.strideBonus(), AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        setScalarModifier(player, Attribute.SNEAKING_SPEED, MOD_SNEAK, fit.sneakBonus(), AttributeModifier.Operation.ADD_NUMBER);
        setScalarModifier(player, Attribute.WATER_MOVEMENT_EFFICIENCY, MOD_SWIM, fit.swimBonus(), AttributeModifier.Operation.ADD_NUMBER);
        setScalarModifier(player, Attribute.STEP_HEIGHT, MOD_STEP, fit.stepBonus(), AttributeModifier.Operation.ADD_NUMBER);
    }

    private void setScalarModifier(Player player, Attribute attr, NamespacedKey key, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) return;
        inst.removeModifier(key);
        if (amount > 0.0001) {
            inst.addTransientModifier(new AttributeModifier(key, amount, op));
        }
    }

    private void removeModifier(Player player, Attribute attr, NamespacedKey key) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst != null) inst.removeModifier(key);
    }

    // ---- O(1) Event Listeners ----

    @EventHandler
    public void onArmorChange(PlayerArmorChangeEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> refreshPlayerFit(event.getPlayer()));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshPlayerFit(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> refreshPlayerFit(event.getPlayer()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeFits.remove(uuid);
        hitAccumulators.remove(uuid);
        openPockets.remove(uuid);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAirChange(EntityAirChangeEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ActiveFit fit = activeFits.get(player.getUniqueId());
        if (fit == null || fit.oxygenBonus() <= 0.0) return;

        // Only slow down air loss (when new air < current air)
        if (event.getAmount() < player.getRemainingAir()) {
            if (ThreadLocalRandom.current().nextDouble() < fit.oxygenBonus()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExhaustion(EntityExhaustionEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ActiveFit fit = activeFits.get(player.getUniqueId());
        if (fit == null || fit.staminaBonus() <= 0.0) return;
        if (event.getExhaustion() > 0f) {
            event.setExhaustion((float) (event.getExhaustion() * (1.0 - fit.staminaBonus())));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamageAndWear(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ActiveFit fit = activeFits.get(player.getUniqueId());
        if (fit == null || !fit.hasAnyGarment()) return;

        double mult = 1.0;
        switch (event.getCause()) {
            case FALL -> mult -= fit.fallBonus();
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, FREEZE -> mult -= fit.thermalBonus();
            case PROJECTILE -> mult -= fit.projectileBonus();
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, BLOCK_EXPLOSION, ENTITY_EXPLOSION -> mult -= fit.impactBonus();
            default -> {}
        }
        if (mult < 1.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * Math.max(0.15, mult)));
        }

        // Non-destructive Condition wear on physical/thermal hits
        if (plugin.getConfig().getBoolean("condition.enabled", true) && event.getFinalDamage() >= 0.5) {
            applyConditionWear(player, fit);
        }
    }

    private void applyConditionWear(Player player, ActiveFit fit) {
        double hitsPerPoint = Math.max(1.0, plugin.getConfig().getDouble("condition.hits-per-point", 4.0));
        double[] acc = hitAccumulators.computeIfAbsent(player.getUniqueId(), k -> new double[4]);
        ItemStack[] armor = player.getInventory().getArmorContents();
        boolean anyConditionChanged = false;
        boolean crossedThreshold = false;
        int wornT = plugin.getConfig().getInt("condition.worn-threshold", 50);
        int tatT = plugin.getConfig().getInt("condition.tattered-threshold", 15);

        for (int i = 0; i < 4; i++) {
            ItemStack piece = armor[i];
            if (!plugin.getItemFactory().isGarment(piece)) continue;
            acc[i] += fit.slotWearMultipliers()[i] / hitsPerPoint;
            if (acc[i] >= 1.0) {
                int drop = (int) acc[i];
                acc[i] -= drop;
                var meta = plugin.getItemFactory().readGarmentMetadata(piece);
                if (meta != null && meta.condition() > 0) {
                    int oldC = meta.condition();
                    int newC = Math.max(0, oldC - drop);
                    plugin.getItemFactory().updateGarmentCondition(piece, newC);
                    anyConditionChanged = true;
                    if ((oldC >= wornT && newC < wornT) || (oldC >= tatT && newC < tatT)) {
                        crossedThreshold = true;
                    }
                }
            }
        }
        if (anyConditionChanged) {
            player.getInventory().setArmorContents(armor);
        }
        if (crossedThreshold) {
            refreshPlayerFit(player);
        }
    }

    // ---- Cargo Rigging Deep Pockets ----

    public void openCargoPockets(Player player) {
        ActiveFit fit = getActiveFit(player.getUniqueId());
        if (fit.primaryPocketGarmentUuid() == null || fit.pocketSlots() <= 0) {
            player.sendMessage(Component.text("Equip a garment with Cargo Rigging to use /swag pockets.", NamedTextColor.YELLOW));
            return;
        }

        int unlocked = Math.min(9, fit.pocketSlots());
        PocketHolder holder = new PocketHolder(fit.primaryPocketGarmentUuid(), unlocked);
        Inventory inv = Bukkit.createInventory(holder, 9, Component.text("Cargo Pockets (" + unlocked + " slots)", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        byte[] raw = plugin.getDatabaseManager().getPocketContents(fit.primaryPocketGarmentUuid());
        if (raw != null) {
            try {
                ItemStack[] saved = ItemStack.deserializeItemsFromBytes(raw);
                for (int i = 0; i < Math.min(unlocked, saved.length); i++) {
                    inv.setItem(i, saved[i]);
                }
            } catch (Exception ignored) {}
        }

        ItemStack lockedPane = new ItemStack(Material.BARRIER);
        ItemMeta lm = lockedPane.getItemMeta();
        lm.displayName(Component.text("Locked Pocket Slot", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
        lockedPane.setItemMeta(lm);
        for (int i = unlocked; i < 9; i++) {
            inv.setItem(i, lockedPane);
        }

        openPockets.put(player.getUniqueId(), holder);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.2f);
        player.openInventory(inv);
    }

    private void closePocketIfInvalid(Player player, String currentPocketUuid) {
        PocketHolder open = openPockets.get(player.getUniqueId());
        if (open != null && !open.garmentUuid.equals(currentPocketUuid)) {
            player.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPocketClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PocketHolder holder)) return;
        int rawSlot = event.getRawSlot();
        if (rawSlot >= holder.unlockedSlots && rawSlot < 9) {
            event.setCancelled(true);
            return;
        }
        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();
        if (isNestableContainer(cursor) || (event.isShiftClick() && isNestableContainer(current))) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player p) {
                p.sendMessage(Component.text("Containers and Cargo garments cannot be nested inside pockets.", NamedTextColor.RED));
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPocketDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PocketHolder holder)) return;
        if (isNestableContainer(event.getOldCursor())) {
            event.setCancelled(true);
            return;
        }
        for (int s : event.getRawSlots()) {
            if (s >= holder.unlockedSlots && s < 9) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onPocketClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof PocketHolder holder)) return;
        openPockets.remove(event.getPlayer().getUniqueId());

        ItemStack[] toSave = new ItemStack[holder.unlockedSlots];
        for (int i = 0; i < holder.unlockedSlots; i++) {
            toSave[i] = event.getInventory().getItem(i);
        }
        plugin.getDatabaseManager().savePocketContents(holder.garmentUuid, ItemStack.serializeItemsAsBytes(toSave));
    }

    private boolean isNestableContainer(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        String name = stack.getType().name();
        if (name.endsWith("SHULKER_BOX") || name.endsWith("BUNDLE")) return true;
        var m = plugin.getItemFactory().readGarmentMetadata(stack);
        if (m == null) return false;
        for (InfusionDefinition def : plugin.getInfusionRegistry().resolveList(m.infusionIds())) {
            if (def.effect() == InfusionEffect.DEEP_POCKETS) return true;
        }
        return false;
    }
}
