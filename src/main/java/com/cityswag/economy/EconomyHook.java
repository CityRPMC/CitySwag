package com.cityswag.economy;

import com.cityswag.CitySwagPlugin;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Soft Vault economy wrapper for tailoring and Master Pattern fees.
 */
public class EconomyHook {
    private final CitySwagPlugin plugin;
    private Economy vaultEconomy;

    public EconomyHook(CitySwagPlugin plugin) {
        this.plugin = plugin;
        setupVault();
    }

    private void setupVault() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return;
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            this.vaultEconomy = rsp.getProvider();
            plugin.getLogger().info("Hooked into Vault economy: " + vaultEconomy.getName());
        }
    }

    public boolean hasVault() {
        return vaultEconomy != null;
    }

    public String format(double amount) {
        if (amount <= 0.0) return "Free";
        if (vaultEconomy != null) return vaultEconomy.format(amount);
        return String.format("$%.2f", amount);
    }

    public boolean hasBalance(Player player, double amount) {
        if (amount <= 0.0 || vaultEconomy == null) return true;
        return vaultEconomy.has(player, amount);
    }

    public boolean withdraw(Player player, double amount) {
        if (amount <= 0.0 || vaultEconomy == null) return true;
        return vaultEconomy.withdrawPlayer(player, amount).transactionSuccess();
    }
}
