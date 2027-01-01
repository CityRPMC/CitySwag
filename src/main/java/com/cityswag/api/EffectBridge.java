package com.cityswag.api;

import com.cityswag.CitySwag;
import com.cityswag.managers.TailorManager;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.utils.Configuration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Public reflection-friendly bridge exposed via {@link CitySwag#getEffectManager()} for
 * CityArmory (TacticalArmorBridge), CityHealth, CitySpices, CityVehicles, and CityPolice.
 */
public final class EffectBridge {

    /**
     * Snapshot of a player's active worn CitySwag upgrades & Phase 7 6-material jewelry perks.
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
            double glareShieldReduction,
            double gunRecoilReduction,
            double vehicleRepairBonus,
            double crashTraumaReduction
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
                    0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }

        public ActiveFit(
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
            this(projectileBonus, impactBonus, headshotReduction, smokeBlindImmune,
                    fallInjuryReduction, bleedInjuryReduction, maskFilterReduction, hasChestGarment,
                    steadyHandsBonus, watchPrecisionBonus, glareShieldReduction, 0.0, 0.0, 0.0);
        }

        public static final ActiveFit EMPTY = new ActiveFit(
                0.0, 0.0, 0.0, false, 0.0, 0.0, 0.0, false,
                0.0, 0.0, 0.0, 0.0, 0.0, 0.0
        );
    }

    private final TailorManager tailorManager;

    public EffectBridge(TailorManager tailorManager) {
        this.tailorManager = tailorManager;
    }

    public ActiveFit getActiveFit(UUID playerId) {
        if (playerId == null || tailorManager == null) {
            return ActiveFit.EMPTY;
        }
        return tailorManager.getActiveFit(playerId);
    }

    public boolean isGarment(ItemStack stack) {
        return GarmentItem.isGarment(stack);
    }

    public String getGarmentUuid(ItemStack stack) {
        return GarmentItem.getGarmentUuid(stack);
    }

    public String ensureGarmentUuid(ItemStack stack) {
        if (!GarmentItem.isGarment(stack)) return null;
        return GarmentItem.ensureGarmentUuid(stack);
    }

    public boolean hasNonEmptyPockets(ItemStack stack) {
        return tailorManager != null && tailorManager.hasNonEmptyPockets(stack);
    }

    public void closeOpenPockets(Player player) {
        if (tailorManager != null && player != null) {
            tailorManager.closeOpenPocketsIfAny(player);
        }
    }

    public List<ItemStack> extractMatchingFromWornPockets(Player player, Predicate<ItemStack> filter) {
        if (tailorManager == null || player == null || filter == null) {
            return List.of();
        }
        return tailorManager.extractMatchingFromWornPockets(player, filter);
    }

    public List<ItemStack> returnItemsToWornPockets(Player player, List<ItemStack> items) {
        if (tailorManager == null || player == null || items == null || items.isEmpty()) {
            return items == null ? List.of() : List.copyOf(items);
        }
        return tailorManager.returnItemsToWornPockets(player, items);
    }

    /** Master toggle in CitySwag jewelry.yml (defaults to FALSE at launch). */
    public boolean isClothingPickpocketAllowed() {
        return Configuration.getJewelry() != null
                && Configuration.getJewelry().getBoolean("pickpocketing.allow-clothing-theft", false);
    }

    /** Master toggle in CitySwag jewelry.yml (defaults to FALSE at launch). */
    public boolean isJewelryPickpocketAllowed() {
        return Configuration.getJewelry() != null
                && Configuration.getJewelry().getBoolean("pickpocketing.allow-jewelry-theft", false);
    }

    /**
     * Optional CityPolice pickpocket hook: snatches one random equipped pickpocketable Jewelry piece
     * (NECK, FACE, WRIST, or PIN — never Matched Wedding Rings or non-empty Bags) ONLY when
     * {@code pickpocketing.allow-jewelry-theft} is enabled in jewelry.yml (defaults to false).
     */
    public ItemStack snatchRandomEquippedJewelry(Player victim) {
        if (!isJewelryPickpocketAllowed() || tailorManager == null || victim == null) return null;
        return tailorManager.snatchRandomEquippedJewelry(victim);
    }

    public ItemStack stealRandomEquippedJewelry(Player victim) {
        return snatchRandomEquippedJewelry(victim);
    }

    public void refreshPlayerFit(Player player) {
        if (tailorManager != null && player != null) {
            tailorManager.recalculatePlayerAttributes(player);
        }
    }
}
