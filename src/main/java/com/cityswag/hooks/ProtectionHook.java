package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Compile-decoupled protection verification for Factory registration across CityCorp ChestShops,
 * WorldGuard / PlotSquared regions, and Bolt container locks — without firing fake BlockBreakEvents.
 */
public final class ProtectionHook {

    private ProtectionHook() {}

    public static boolean canManageBlock(Player player, Block block) {
        if (player == null || block == null) return false;
        if (CityCorpHook.isShopBlock(block.getLocation())) return false;
        if (!player.isOp() && !player.hasPermission("cityswag.command.staff")) {
            if (!checkWorldGuardBuild(player, block)) return false;
            if (!checkBoltAccess(player, block)) return false;
        }
        return true;
    }

    private static boolean checkWorldGuardBuild(Player player, Block block) {
        Plugin wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg == null || !wg.isEnabled()) return true;
        try {
            Object query = wg.getClass().getMethod("createProtectionQuery").invoke(wg);
            Method testPlace = query.getClass().getMethod("testBlockPlace",
                    org.bukkit.entity.Entity.class, Location.class, Material.class);
            return Boolean.TRUE.equals(testPlace.invoke(query, player, block.getLocation(), block.getType()));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean checkBoltAccess(Player player, Block block) {
        Plugin boltPlugin = Bukkit.getPluginManager().getPlugin("Bolt");
        if (boltPlugin == null || !boltPlugin.isEnabled()) return true;
        try {
            ClassLoader cl = boltPlugin.getClass().getClassLoader();
            Class<?> apiClass = Class.forName("org.popcraft.bolt.BoltAPI", true, cl);
            Object api = Bukkit.getServicesManager().load(apiClass);
            if (api == null) return true;

            Object protection = apiClass.getMethod("findProtection", Block.class).invoke(api, block);
            if (protection == null) return true;

            // Player must be owner or have container interact/deposit/withdraw permission on locked barrels
            Method canAccess = apiClass.getMethod("canAccess", Object.class, UUID.class, String[].class);
            Object allowed = canAccess.invoke(api, protection, player.getUniqueId(),
                    new String[]{"interact", "open", "deposit", "withdraw"});
            return Boolean.TRUE.equals(allowed);
        } catch (Throwable ignored) {
            return true;
        }
    }
}
