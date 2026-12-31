package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Compile-decoupled reflection bridge to Minetorio (MTAPI / Battery2 / PowerGrid).
 * Allows [Barrel] - [Loom] - [Barrel] Factories adjacent to an authorized Minetorio Battery
 * to run overclocked (1.5x speed and 50% less mechanical Tune-Up wear).
 */
public final class MinetorioPowerHook {

    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static boolean resolved = false;
    private static boolean available = false;

    private static Method mtApiGetDevice;
    private static Class<?> battery2Class;
    private static Method batteryHasPower;
    private static Method batteryRemovePower;
    private static Method deviceIsAuthorizedUuid;
    private static Method deviceGetPlacerUuid;
    private static Method deviceGetGrid;
    private static Method gridHasPower;
    private static Method gridConsumePower;

    private MinetorioPowerHook() {}

    public static boolean isAvailable() {
        resolveIfNeeded();
        return available;
    }

    private static synchronized void resolveIfNeeded() {
        if (resolved) return;
        resolved = true;
        try {
            if (Bukkit.getServer() == null || !Bukkit.getPluginManager().isPluginEnabled("Minetorio")) {
                return;
            }
            Class<?> mtApi = Class.forName("com.MT.xxxtrigger50xxx.API.MTAPI");
            Class<?> deviceClass = Class.forName("com.MT.xxxtrigger50xxx.Devices.Device");
            Class<?> gridClass = Class.forName("com.MT.xxxtrigger50xxx.PowerGrid.PowerGrid");
            battery2Class = Class.forName("com.MT.xxxtrigger50xxx.Devices.Battery2");

            mtApiGetDevice = mtApi.getMethod("getDevice", Location.class);
            batteryHasPower = battery2Class.getMethod("hasPower", int.class);
            batteryRemovePower = battery2Class.getMethod("removePower", int.class);
            deviceIsAuthorizedUuid = deviceClass.getMethod("isAuthorized", UUID.class);
            deviceGetPlacerUuid = deviceClass.getMethod("getPlacerUUID");
            deviceGetGrid = deviceClass.getMethod("getGrid");
            gridHasPower = gridClass.getMethod("hasPower", int.class);
            gridConsumePower = gridClass.getMethod("consumePower", deviceClass, int.class);
            available = true;
        } catch (Throwable ignored) {
            available = false;
        }
    }

    /** True if any block adjacent to {@code loom} is an authorized Minetorio Battery / Grid with {@code >= powerCost} stored. */
    public static boolean hasAdjacentPower(Block loom, UUID ownerUuid, int powerCost) {
        if (powerCost <= 0 || loom == null || !isAvailable()) return false;
        for (BlockFace face : ADJACENT_FACES) {
            Block rel = loom.getRelative(face);
            if (checkOrDrain(rel.getLocation(), ownerUuid, powerCost, false)) {
                return true;
            }
        }
        return false;
    }

    /** Atomically drains {@code powerCost} from an adjacent authorized Minetorio Battery / PowerGrid. */
    public static boolean drainAdjacentPower(Block loom, UUID ownerUuid, int powerCost) {
        if (powerCost <= 0) return true;
        if (loom == null || !isAvailable()) return false;
        for (BlockFace face : ADJACENT_FACES) {
            Block rel = loom.getRelative(face);
            if (checkOrDrain(rel.getLocation(), ownerUuid, powerCost, true)) {
                return true;
            }
        }
        return false;
    }

    private static boolean checkOrDrain(Location loc, UUID ownerUuid, int powerCost, boolean drain) {
        try {
            Object dev = mtApiGetDevice.invoke(null, loc);
            if (dev == null || !battery2Class.isInstance(dev)) return false;

            if (ownerUuid != null) {
                boolean auth = Boolean.TRUE.equals(deviceIsAuthorizedUuid.invoke(dev, ownerUuid));
                if (!auth) {
                    Object placer = deviceGetPlacerUuid.invoke(dev);
                    auth = ownerUuid.equals(placer);
                }
                if (!auth) return false;
            }

            if (Boolean.TRUE.equals(batteryHasPower.invoke(dev, powerCost))) {
                if (drain) batteryRemovePower.invoke(dev, powerCost);
                return true;
            }
            Object grid = deviceGetGrid.invoke(dev);
            if (grid != null && Boolean.TRUE.equals(gridHasPower.invoke(grid, powerCost))) {
                if (drain) gridConsumePower.invoke(grid, dev, powerCost);
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
