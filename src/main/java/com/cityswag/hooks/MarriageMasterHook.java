package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * Compile-decoupled reflection bridge to MarriageMaster (and MarriagePaper fallback) with
 * multi-partner support, 5-second TTL caching (0 disk/DB spam on death/ticks), and live divorce detection.
 */
public final class MarriageMasterHook {

    private record CachedPair(boolean married, long expiresAtMs) {}

    private static final long CACHE_TTL_MS = 5_000L;
    private static final Map<String, CachedPair> PAIR_CACHE = new ConcurrentHashMap<>();
    private static volatile BiPredicate<UUID, UUID> testOverride = null;

    private MarriageMasterHook() {}

    /** Injects a deterministic marriage state oracle for headless JUnit tests. */
    public static void setTestOverride(BiPredicate<UUID, UUID> override) {
        testOverride = override;
        PAIR_CACHE.clear();
    }

    public static void clearCache() {
        PAIR_CACHE.clear();
    }

    public static boolean isAvailable() {
        if (testOverride != null) return true;
        if (Bukkit.getServer() == null) return false;
        Plugin mm = Bukkit.getPluginManager().getPlugin("MarriageMaster");
        if (mm != null && mm.isEnabled()) return true;
        Plugin mp = Bukkit.getPluginManager().getPlugin("MarriagePaper");
        return mp != null && mp.isEnabled();
    }

    /**
     * Checks whether {@code playerA} and {@code playerB} are currently married right now
     * (supporting multi-spouse marriages; returns false immediately after a divorce).
     * Returns true if no marriage plugin is installed and testOverride is null.
     */
    public static boolean areMarried(UUID playerA, UUID playerB) {
        if (playerA == null || playerB == null || playerA.equals(playerB)) return false;
        BiPredicate<UUID, UUID> override = testOverride;
        if (override != null) {
            return override.test(playerA, playerB);
        }
        if (Bukkit.getServer() == null) return true;

        Plugin mm = Bukkit.getPluginManager().getPlugin("MarriageMaster");
        Plugin mp = Bukkit.getPluginManager().getPlugin("MarriagePaper");
        boolean mmActive = mm != null && mm.isEnabled();
        boolean mpActive = mp != null && mp.isEnabled();
        if (!mmActive && !mpActive) {
            return true;
        }

        String cacheKey = pairKey(playerA, playerB);
        long now = System.currentTimeMillis();
        CachedPair cached = PAIR_CACHE.get(cacheKey);
        if (cached != null && now < cached.expiresAtMs()) {
            return cached.married();
        }

        boolean married = false;
        if (mmActive) {
            married = queryMarriageMaster(mm, playerA, playerB);
        } else if (mpActive) {
            married = queryMarriagePaper(playerA, playerB);
        }
        if (PAIR_CACHE.size() > 2048) {
            PAIR_CACHE.clear();
        }
        PAIR_CACHE.put(cacheKey, new CachedPair(married, now + CACHE_TTL_MS));
        return married;
    }

    private static String pairKey(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? (a + ":" + b) : (b + ":" + a);
    }

    private static boolean queryMarriageMaster(Plugin mm, UUID playerA, UUID playerB) {
        try {
            Object playerDataA = resolveMarriagePlayer(mm, playerA);
            if (playerDataA == null) return false;

            Boolean isMarried = (Boolean) playerDataA.getClass().getMethod("isMarried").invoke(playerDataA);
            if (!Boolean.TRUE.equals(isMarried)) return false;

            // 1. Multi-spouse getPartners()
            try {
                Object partnersObj = playerDataA.getClass().getMethod("getPartners").invoke(playerDataA);
                if (partnersObj instanceof Collection<?> col) {
                    for (Object entry : col) {
                        UUID uid = extractUuid(entry, playerDataA);
                        if (playerB.equals(uid)) return true;
                    }
                }
            } catch (NoSuchMethodException ignored) {}

            // 2. Multi-spouse getMarriageData() relations
            try {
                Object marriagesObj = playerDataA.getClass().getMethod("getMarriageData").invoke(playerDataA);
                if (marriagesObj instanceof Collection<?> col) {
                    for (Object rel : col) {
                        UUID uid = extractUuid(rel, playerDataA);
                        if (playerB.equals(uid)) return true;
                    }
                }
            } catch (NoSuchMethodException ignored) {}

            // 3. Direct isPartner(MarriagePlayer)
            Object playerDataB = resolveMarriagePlayer(mm, playerB);
            if (playerDataB != null) {
                for (Method m : playerDataA.getClass().getMethods()) {
                    if (m.getName().equals("isPartner") && m.getParameterCount() == 1) {
                        Object res = m.invoke(playerDataA, playerDataB);
                        if (Boolean.TRUE.equals(res)) return true;
                    }
                }
            }

            // 4. Single-partner getPartner() fallback
            try {
                Object partner = playerDataA.getClass().getMethod("getPartner").invoke(playerDataA);
                UUID uid = extractUuid(partner, playerDataA);
                if (playerB.equals(uid)) return true;
            } catch (NoSuchMethodException ignored) {}
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean queryMarriagePaper(UUID playerA, UUID playerB) {
        try {
            Class<?> handlerClass = Class.forName("com.beauver.minecraft.plugins.marriagePaper.Util.MarriageHandler");
            Object raw = handlerClass.getMethod("getMarriages").invoke(null);
            if (raw instanceof List<?> couples) {
                for (Object couple : couples) {
                    if (couple == null) continue;
                    Object p1 = couple.getClass().getMethod("getPartner1").invoke(couple);
                    Object p2 = couple.getClass().getMethod("getPartner2").invoke(couple);
                    if ((playerA.equals(p1) && playerB.equals(p2))
                            || (playerA.equals(p2) && playerB.equals(p1))) {
                        return true;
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
            for (Method m : entry.getClass().getMethods()) {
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
