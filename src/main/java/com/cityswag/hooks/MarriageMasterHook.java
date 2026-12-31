package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.UUID;

/**
 * Compile-decoupled reflection bridge to MarriageMaster so Jewelers can craft verified
 * Matched Wedding Ring Pairs for married couples on CityRP.
 */
public final class MarriageMasterHook {

    private MarriageMasterHook() {}

    public static boolean isAvailable() {
        Plugin p = Bukkit.getPluginManager().getPlugin("MarriageMaster");
        return p != null && p.isEnabled();
    }

    /**
     * Checks whether {@code playerA} and {@code playerB} are currently married in MarriageMaster.
     * Returns true if MarriageMaster is not installed (or configured not to require it).
     */
    public static boolean areMarried(UUID playerA, UUID playerB) {
        if (playerA == null || playerB == null || playerA.equals(playerB)) return false;
        Plugin mm = Bukkit.getPluginManager().getPlugin("MarriageMaster");
        if (mm == null || !mm.isEnabled()) {
            return true;
        }
        try {
            Object playerDataA = resolveMarriagePlayer(mm, playerA);
            if (playerDataA == null) return false;

            Boolean isMarried = (Boolean) playerDataA.getClass().getMethod("isMarried").invoke(playerDataA);
            if (!Boolean.TRUE.equals(isMarried)) return false;

            // MarriageMaster v2 supports multi-partner getPartners() as well as single getPartner()
            try {
                Object partnersObj = playerDataA.getClass().getMethod("getPartners").invoke(playerDataA);
                if (partnersObj instanceof Collection<?> col) {
                    for (Object entry : col) {
                        UUID uid = extractUuid(entry, playerDataA);
                        if (playerB.equals(uid)) return true;
                    }
                }
            } catch (NoSuchMethodException ignored) {}

            try {
                Object partner = playerDataA.getClass().getMethod("getPartner").invoke(playerDataA);
                UUID uid = extractUuid(partner, playerDataA);
                if (playerB.equals(uid)) return true;
            } catch (NoSuchMethodException ignored) {}

            // Also check isPartner(MarriagePlayer) if exposed
            Object playerDataB = resolveMarriagePlayer(mm, playerB);
            if (playerDataB != null) {
                for (var m : playerDataA.getClass().getMethods()) {
                    if (m.getName().equals("isPartner") && m.getParameterCount() == 1) {
                        Object res = m.invoke(playerDataA, playerDataB);
                        if (Boolean.TRUE.equals(res)) return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static Object resolveMarriagePlayer(Plugin mm, UUID uuid) throws Exception {
        try {
            return mm.getClass().getMethod("getPlayerData", UUID.class).invoke(mm, uuid);
        } catch (NoSuchMethodException ignored) {
            OfflinePlayer off = Bukkit.getOfflinePlayer(uuid);
            return mm.getClass().getMethod("getPlayerData", OfflinePlayer.class).invoke(mm, off);
        }
    }

    private static UUID extractUuid(Object entry, Object selfPlayerData) {
        if (entry == null) return null;
        if (entry instanceof UUID u) return u;
        try {
            Object u = entry.getClass().getMethod("getUUID").invoke(entry);
            if (u instanceof UUID uuid) return uuid;
        } catch (Throwable ignored) {}
        try {
            // Marriage relation object -> getPartner(MarriagePlayer)
            for (var m : entry.getClass().getMethods()) {
                if (m.getName().equals("getPartner") && m.getParameterCount() == 1) {
                    Object partnerObj = m.invoke(entry, selfPlayerData);
                    if (partnerObj != null) {
                        Object u = partnerObj.getClass().getMethod("getUUID").invoke(partnerObj);
                        if (u instanceof UUID uuid) return uuid;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
