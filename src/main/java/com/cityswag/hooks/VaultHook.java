package com.cityswag.hooks;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;

/**
 * Reflection-backed Vault economy bridge so pom.xml stays free of external JitPack dependencies.
 */
public final class VaultHook {

    private static final String ECONOMY_CLASS = "net.milkbowl.vault.economy.Economy";

    private VaultHook() {}

    private static Object provider() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return null;
        try {
            Class<?> econClass = Class.forName(ECONOMY_CLASS);
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            return rsp != null ? rsp.getProvider() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isAvailable() {
        return provider() != null;
    }

    public static double getBalance(OfflinePlayer player) {
        Object econ = provider();
        if (econ == null || player == null) return 0.0;
        try {
            return ((Number) econ.getClass().getMethod("getBalance", OfflinePlayer.class).invoke(econ, player)).doubleValue();
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public static boolean withdraw(OfflinePlayer player, double amount) {
        if (amount <= 0) return true;
        Object econ = provider();
        if (econ == null || player == null) return false;
        try {
            double bal = getBalance(player);
            if (bal < amount) return false;
            Object resp = econ.getClass().getMethod("withdrawPlayer", OfflinePlayer.class, double.class)
                    .invoke(econ, player, amount);
            if (resp == null) return false;
            Method success = resp.getClass().getMethod("transactionSuccess");
            return Boolean.TRUE.equals(success.invoke(resp));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean deposit(OfflinePlayer player, double amount) {
        if (amount <= 0) return false;
        Object econ = provider();
        if (econ == null || player == null) return false;
        try {
            Object resp = econ.getClass().getMethod("depositPlayer", OfflinePlayer.class, double.class)
                    .invoke(econ, player, amount);
            if (resp == null) return false;
            Method success = resp.getClass().getMethod("transactionSuccess");
            return Boolean.TRUE.equals(success.invoke(resp));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String format(double amount) {
        Object econ = provider();
        if (econ != null) {
            try {
                return String.valueOf(econ.getClass().getMethod("format", double.class).invoke(econ, amount));
            } catch (Throwable ignored) {}
        }
        return String.format("$%.2f", amount);
    }
}
