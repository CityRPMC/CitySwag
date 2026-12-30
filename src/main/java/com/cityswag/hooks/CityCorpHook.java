package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Compile-decoupled runtime bridge to CityCorp so CitySwag requires zero proprietary Maven dependencies
 * while integrating natively with CityCorp corporations, employees, and corporate balances.
 */
public final class CityCorpHook {

    public record CorpSummary(long id, String name, double balance, boolean owner) {}

    private CityCorpHook() {}

    public static boolean isAvailable() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("CityCorp");
        return plugin != null && plugin.isEnabled();
    }

    /** Returns all CityCorp businesses where {@code playerUuid} is an owner or staff member. */
    public static List<CorpSummary> getPlayerCorporations(UUID playerUuid) {
        if (!isAvailable() || playerUuid == null) return List.of();
        try {
            Collection<?> corps = allCorporationObjects();
            List<CorpSummary> list = new ArrayList<>();
            for (Object corp : corps) {
                Object staff = corp.getClass().getMethod("getStaff", UUID.class).invoke(corp, playerUuid);
                if (staff == null) continue;
                long id = ((Number) corp.getClass().getMethod("getID").invoke(corp)).longValue();
                String name = String.valueOf(corp.getClass().getMethod("getName").invoke(corp));
                double bal = ((Number) corp.getClass().getMethod("getBalance").invoke(corp)).doubleValue();
                boolean isOwner = (Boolean) staff.getClass().getMethod("isOwner").invoke(staff);
                list.add(new CorpSummary(id, name, bal, isOwner));
            }
            list.sort(Comparator.comparing(CorpSummary::owner).reversed()
                    .thenComparing(c -> c.name().toLowerCase(Locale.ROOT)));
            return list;
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    public static CorpSummary getCorporation(long corpId, UUID viewerUuid) {
        if (!isAvailable() || corpId <= 0) return null;
        try {
            Object corp = findCorpObject(corpId);
            if (corp == null) return null;
            long id = ((Number) corp.getClass().getMethod("getID").invoke(corp)).longValue();
            String name = String.valueOf(corp.getClass().getMethod("getName").invoke(corp));
            double bal = ((Number) corp.getClass().getMethod("getBalance").invoke(corp)).doubleValue();
            boolean isOwner = false;
            if (viewerUuid != null) {
                Object staff = corp.getClass().getMethod("getStaff", UUID.class).invoke(corp, viewerUuid);
                if (staff != null) {
                    isOwner = (Boolean) staff.getClass().getMethod("isOwner").invoke(staff);
                }
            }
            return new CorpSummary(id, name, bal, isOwner);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isMember(long corpId, UUID playerUuid) {
        if (!isAvailable() || corpId <= 0 || playerUuid == null) return false;
        try {
            Object corp = findCorpObject(corpId);
            if (corp == null) return false;
            return corp.getClass().getMethod("getStaff", UUID.class).invoke(corp, playerUuid) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Debits {@code amount} from a CityCorp corporation's treasury (firing CorpWithdrawEvent). */
    public static boolean withdrawCorporation(long corpId, OfflinePlayer actor, double amount) {
        if (amount <= 0) return true;
        if (!isAvailable() || corpId <= 0) return false;
        try {
            Object corp = findCorpObject(corpId);
            if (corp == null) return false;
            double bal = ((Number) corp.getClass().getMethod("getBalance").invoke(corp)).doubleValue();
            if (bal < amount) return false;
            Method withdraw = corp.getClass().getMethod("withdraw", OfflinePlayer.class, double.class);
            return Boolean.TRUE.equals(withdraw.invoke(corp, actor, amount));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object findCorpObject(long corpId) throws Exception {
        for (Object corp : allCorporationObjects()) {
            long id = ((Number) corp.getClass().getMethod("getID").invoke(corp)).longValue();
            if (id == corpId) return corp;
        }
        return null;
    }

    private static Collection<?> allCorporationObjects() throws Exception {
        Plugin cc = Bukkit.getPluginManager().getPlugin("CityCorp");
        if (cc == null) return List.of();
        Object corpManager = cc.getClass().getMethod("getCorpManager").invoke(null);
        if (corpManager == null) return List.of();
        Map<?, ?> map = (Map<?, ?>) corpManager.getClass().getMethod("getCorporationMap").invoke(corpManager);
        return map == null ? List.of() : map.values();
    }
}
