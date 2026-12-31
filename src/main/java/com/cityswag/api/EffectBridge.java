package com.cityswag.api;

import com.cityswag.CitySwag;
import com.cityswag.managers.TailorManager;
import com.cityswag.tailoring.GarmentItem;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Public reflection-friendly bridge exposed via {@link CitySwag#getEffectManager()} for
 * CityArmory (TacticalArmorBridge), CityHealth, CitySpices, and CityPolice.
 */
public final class EffectBridge {

    /**
     * Snapshot of a player's active worn CitySwag upgrades & gemstone perks
     * (already scaled by Condition and 4-piece / 5-piece Brand Set bonus).
     */
    public record ActiveFit(
            double projectileBonus,
            double impactBonus,
            double headshotReduction,
            boolean smokeBlindImmune,
            double fallInjuryReduction,
            double bleedInjuryReduction,
            double maskFilterReduction,
            boolean hasChestGarment,
            double steadyHandsBonus,
            double watchPrecisionBonus,
            double glareShieldReduction
    ) {
        public ActiveFit(
                double projectileBonus,
                double impactBonus,
                double headshotReduction,
                boolean smokeBlindImmune,
                double fallInjuryReduction,
                double bleedInjuryReduction,
                double maskFilterReduction,
                boolean hasChestGarment
        ) {
            this(projectileBonus, impactBonus, headshotReduction, smokeBlindImmune,
                    fallInjuryReduction, bleedInjuryReduction, maskFilterReduction, hasChestGarment,
                    0.0, 0.0, 0.0);
        }

        public static final ActiveFit EMPTY = new ActiveFit(
                0.0, 0.0, 0.0, false, 0.0, 0.0, 0.0, false, 0.0, 0.0, 0.0
        );
    }

    private final TailorManager tailorManager;

    public EffectBridge(TailorManager tailorManager) {
        this.tailorManager = tailorManager;
    }

    /** Returns the cached worn upgrade profile for {@code playerId} (never null). */
    public ActiveFit getActiveFit(UUID playerId) {
        if (playerId == null || tailorManager == null) {
            return ActiveFit.EMPTY;
        }
        return tailorManager.getActiveFit(playerId);
    }

    /** True if {@code stack} is a physical CitySwag garment, jewelry piece, or wearable bag. */
    public boolean isGarment(ItemStack stack) {
        return GarmentItem.isGarment(stack);
    }

    /** Returns the unique garment UUID on {@code stack}, or null if none is stamped yet. */
    public String getGarmentUuid(ItemStack stack) {
        return GarmentItem.getGarmentUuid(stack);
    }

    /** Ensures {@code stack} has a unique garment UUID stamped on it and returns it (or null if not a garment). */
    public String ensureGarmentUuid(ItemStack stack) {
        if (!GarmentItem.isGarment(stack)) return null;
        return GarmentItem.ensureGarmentUuid(stack);
    }

    /** True if {@code stack} is a CitySwag garment or wearable bag whose pockets hold at least one item. */
    public boolean hasNonEmptyPockets(ItemStack stack) {
        return tailorManager != null && tailorManager.hasNonEmptyPockets(stack);
    }

    /** Flushes and closes any open {@code /swag pockets} GUI for {@code player}. */
    public void closeOpenPockets(Player player) {
        if (tailorManager != null && player != null) {
            tailorManager.closeOpenPocketsIfAny(player);
        }
    }

    /**
     * Removes and returns all items matching {@code filter} from {@code player}'s worn Shirt, Pants & Wearable Bag,
     * persisting the updated pocket contents and refreshing worn lore.
     */
    public List<ItemStack> extractMatchingFromWornPockets(Player player, Predicate<ItemStack> filter) {
        if (tailorManager == null || player == null || filter == null) {
            return List.of();
        }
        return tailorManager.extractMatchingFromWornPockets(player, filter);
    }

    /**
     * Attempts to place {@code items} back into {@code player}'s worn Shirt, Pants & Wearable Bag
     * (used when returning unfound contraband after a police frisk) and returns any leftover items that did not fit.
     */
    public List<ItemStack> returnItemsToWornPockets(Player player, List<ItemStack> items) {
        if (tailorManager == null || player == null || items == null || items.isEmpty()) {
            return items == null ? List.of() : List.copyOf(items);
        }
        return tailorManager.returnItemsToWornPockets(player, items);
    }

    /**
     * Optional CityPolice pickpocket hook: snatches one random equipped pickpocketable Jewelry piece
     * (NECK, FACE, WRIST, or PIN — never Matched Wedding Rings or non-empty Bags) from {@code victim}, or null if none.
     */
    public ItemStack snatchRandomEquippedJewelry(Player victim) {
        if (tailorManager == null || victim == null) return null;
        return tailorManager.snatchRandomEquippedJewelry(victim);
    }

    /** Recalculates worn CitySwag attributes and cached {@link ActiveFit} for {@code player}. */
    public void refreshPlayerFit(Player player) {
        if (tailorManager != null && player != null) {
            tailorManager.recalculatePlayerAttributes(player);
        }
    }
}
