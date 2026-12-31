package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Compile-decoupled runtime bridge to CityCorp so CitySwag requires zero proprietary Maven dependencies
 * while integrating natively with CityCorp corporations, employees, role permissions, and treasuries.
 */
public final class CityCorpHook {

    public static final String PERM_TAILOR_GARMENTS = "TAILOR_GARMENTS";
    public static final String PERM_PRINT_PATTERNS = "PRINT_PATTERNS";
    public static final String PERM_MANAGE_FACTORIES = "MANAGE_FACTORIES";

    public record CorpSummary(long id, String name, double balance, boolean owner) {}
    public record CorpPermGrant(long corpId, long positionId, String permId) {}

    private CityCorpHook() {}

    public static boolean isAvailable() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("CityCorp");
        return plugin != null && plugin.isEnabled();
    }

    /**
     * Dynamically registers TAILOR_GARMENTS and PRINT_PATTERNS inside CityCorp's CorpPermission registry
     * and in-memory config so they appear in /corp Role Editor GUIs and CityDashboard REST APIs.
     */
    public static boolean registerRolePermissions() {
        if (!isAvailable()) return false;
        try {
            Plugin cc = Bukkit.getPluginManager().getPlugin("CityCorp");
            if (cc == null) return false;
            ClassLoader cl = cc.getClass().getClassLoader();

            // 1. Populate CityCorp's in-memory Configuration so CorpPermission.clone() always resolves name & description
            Class<?> cfgClass = Class.forName("com.olziedev.citycorp.utils.Configuration", true, cl);
            FileConfiguration ccConfig = (FileConfiguration) cfgClass.getMethod("getConfig").invoke(null);
            if (ccConfig != null) {
                injectPermConfig(ccConfig, PERM_TAILOR_GARMENTS, "Tailor Garments",
                        "Craft clothes from company designs.");
                injectPermConfig(ccConfig, PERM_PRINT_PATTERNS, "Print Patterns",
                        "Print 16-use patterns from company designs.");
                injectPermConfig(ccConfig, PERM_MANAGE_FACTORIES, "Manage Factories",
                        "Set up and run company clothing factories.");
            }

            // 2. Instantiate CorpPermission(String id, Class<T> type) if not yet registered
            Class<?> permClass = Class.forName("com.olziedev.citycorp.corp.staff.CorpPermission", true, cl);
            Map<?, ?> reg = (Map<?, ?>) permClass.getMethod("getPermissions").invoke(null);
            Constructor<?> ctor = permClass.getDeclaredConstructor(String.class, Class.class);
            ctor.setAccessible(true);

            if (!reg.containsKey(PERM_TAILOR_GARMENTS)) {
                Object p = ctor.newInstance(PERM_TAILOR_GARMENTS, Void.class);
                ensurePermLabels(permClass, p, "Tailor Garments",
                        "Craft clothes from company designs.");
            }
            if (!reg.containsKey(PERM_PRINT_PATTERNS)) {
                Object p = ctor.newInstance(PERM_PRINT_PATTERNS, Void.class);
                ensurePermLabels(permClass, p, "Print Patterns",
                        "Print 16-use patterns from company designs.");
            }
            if (!reg.containsKey(PERM_MANAGE_FACTORIES)) {
                Object p = ctor.newInstance(PERM_MANAGE_FACTORIES, Void.class);
                ensurePermLabels(permClass, p, "Manage Factories",
                        "Set up and run company clothing factories.");
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void injectPermConfig(FileConfiguration cfg, String id, String name, String desc) {
        String base = "settings.permissions." + id;
        if (!cfg.contains(base + ".name")) cfg.set(base + ".name", name);
        if (!cfg.contains(base + ".description")) cfg.set(base + ".description", desc);
    }

    private static void ensurePermLabels(Class<?> permClass, Object permObj, String name, String desc) throws Exception {
        Object curName = permClass.getMethod("getName").invoke(permObj);
        if (curName == null || String.valueOf(curName).isBlank()) {
            permClass.getMethod("setName", String.class).invoke(permObj, name);
            permClass.getMethod("setDescription", String.class).invoke(permObj, desc);
        }
    }

    /**
     * Re-attaches saved CitySwag role permissions onto CityCorp's live CorpPositions after a server restart
     * (since CityCorp loads its DB in onEnable() before CitySwag registers custom CorpPermissions).
     */
    public static void restoreSavedPermissions(Collection<CorpPermGrant> savedGrants) {
        if (!isAvailable() || savedGrants == null || savedGrants.isEmpty()) return;
        try {
            Plugin cc = Bukkit.getPluginManager().getPlugin("CityCorp");
            if (cc == null) return;
            ClassLoader cl = cc.getClass().getClassLoader();
            Class<?> permClass = Class.forName("com.olziedev.citycorp.corp.staff.CorpPermission", true, cl);
            Method valueOf = permClass.getMethod("valueOf", String.class);
            Method cloneMethod = permClass.getMethod("clone");

            Map<Long, List<CorpPermGrant>> byCorp = new HashMap<>();
            for (CorpPermGrant g : savedGrants) {
                byCorp.computeIfAbsent(g.corpId(), k -> new ArrayList<>()).add(g);
            }

            for (Object corp : allCorporationObjects()) {
                long corpId = ((Number) corp.getClass().getMethod("getID").invoke(corp)).longValue();
                List<CorpPermGrant> grants = byCorp.get(corpId);
                if (grants == null || grants.isEmpty()) continue;

                Collection<?> positions = (Collection<?>) corp.getClass().getMethod("getPositions").invoke(corp);
                if (positions == null) continue;
                for (Object pos : positions) {
                    long posId = ((Number) pos.getClass().getMethod("getID").invoke(pos)).longValue();
                    for (CorpPermGrant grant : grants) {
                        if (grant.positionId() != posId) continue;
                        Object proto = valueOf.invoke(null, grant.permId());
                        if (proto == null) continue;
                        Boolean already = (Boolean) pos.getClass().getMethod("hasPermission", permClass).invoke(pos, proto);
                        if (!Boolean.TRUE.equals(already)) {
                            Object cloned = cloneMethod.invoke(proto);
                            pos.getClass().getMethod("addPermission", permClass).invoke(pos, cloned);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    /** Snapshots all active TAILOR_GARMENTS and PRINT_PATTERNS role grants across all CityCorp positions. */
    public static Set<CorpPermGrant> snapshotActivePermissions() {
        if (!isAvailable()) return Set.of();
        try {
            Set<CorpPermGrant> active = new HashSet<>();
            for (Object corp : allCorporationObjects()) {
                long corpId = ((Number) corp.getClass().getMethod("getID").invoke(corp)).longValue();
                Collection<?> positions = (Collection<?>) corp.getClass().getMethod("getPositions").invoke(corp);
                if (positions == null) continue;
                for (Object pos : positions) {
                    long posId = ((Number) pos.getClass().getMethod("getID").invoke(pos)).longValue();
                    Collection<?> perms = (Collection<?>) pos.getClass().getMethod("getPermissions").invoke(pos);
                    if (perms == null) continue;
                    for (Object p : perms) {
                        String id = String.valueOf(p.getClass().getMethod("getId").invoke(p));
                        if (PERM_TAILOR_GARMENTS.equals(id)
                                || PERM_PRINT_PATTERNS.equals(id)
                                || PERM_MANAGE_FACTORIES.equals(id)) {
                            active.add(new CorpPermGrant(corpId, posId, id));
                        }
                    }
                }
            }
            return active;
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    /**
     * Checks whether {@code playerUuid} is an active member of {@code corpId} whose role has {@code permId}
     * (Corp Owners always return true automatically via CorpStaff.hasPermission).
     */
    public static boolean hasRolePermission(long corpId, UUID playerUuid, String permId) {
        if (!isAvailable() || corpId <= 0 || playerUuid == null) return false;
        try {
            Object corp = findCorpObject(corpId);
            if (corp == null) return false;
            Object staff = corp.getClass().getMethod("getStaff", UUID.class).invoke(corp, playerUuid);
            if (staff == null) return false;
            boolean isOwner = Boolean.TRUE.equals(staff.getClass().getMethod("isOwner").invoke(staff));
            if (isOwner) return true;

            Plugin cc = Bukkit.getPluginManager().getPlugin("CityCorp");
            if (cc == null) return false;
            Class<?> permClass = Class.forName("com.olziedev.citycorp.corp.staff.CorpPermission", true, cc.getClass().getClassLoader());
            Object permObj = permClass.getMethod("valueOf", String.class).invoke(null, permId);
            if (permObj == null) return false;
            return Boolean.TRUE.equals(staff.getClass().getMethod("hasPermission", permClass).invoke(staff, permObj));
        } catch (Throwable ignored) {
            return false;
        }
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

    /** Returns true if {@code loc} is registered as an active CityCorp ChestShop container or sign. */
    public static boolean isShopBlock(org.bukkit.Location loc) {
        if (!isAvailable() || loc == null) return false;
        try {
            Plugin cc = Bukkit.getPluginManager().getPlugin("CityCorp");
            if (cc == null) return false;
            Object shopManager = cc.getClass().getMethod("getShopManager").invoke(null);
            if (shopManager == null) return false;
            return shopManager.getClass().getMethod("getShop", org.bukkit.Location.class).invoke(shopManager, loc) != null;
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
