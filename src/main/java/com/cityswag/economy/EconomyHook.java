package com.cityswag.economy;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.GarmentSlot;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Handles sewing costs: optional Vault currency fee + configurable vanilla leather materials.
 */
public class EconomyHook {
    private final CitySwagPlugin plugin;
    private Economy vaultEconomy;

    public EconomyHook(CitySwagPlugin plugin) {
        this.plugin = plugin;
        setupVault();
    }

    private void setupVault() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            this.vaultEconomy = rsp.getProvider();
            plugin.getLogger().info("Hooked into Vault economy: " + vaultEconomy.getName());
        }
    }

    public boolean hasVault() {
        return vaultEconomy != null;
    }

    public double getSewingFee() {
        return Math.max(0.0, plugin.getConfig().getDouble("sewing.vault-cost", 250.0));
    }

    public String formatFee() {
        double fee = getSewingFee();
        if (vaultEconomy != null) {
            return vaultEconomy.format(fee);
        }
        return String.format("$%.2f", fee);
    }

    /**
     * Checks and consumes sewing requirements (leather base + extra leather + Vault fee).
     * Returns null on success, or an error message explaining what is missing.
     */
    public String chargeForSewing(Player player, GarmentSlot slot) {
        boolean requireBase = plugin.getConfig().getBoolean("sewing.require-leather-base", true);
        int extraLeather = Math.max(0, plugin.getConfig().getInt("sewing.extra-leather-cost", 2));
        double fee = getSewingFee();

        // 1. Validate Vault balance
        if (fee > 0 && vaultEconomy != null && !vaultEconomy.has(player, fee)) {
            return "You need " + vaultEconomy.format(fee) + " to sew this garment.";
        }

        // 2. Validate vanilla (non-CitySwag) leather armor base
        int baseSlotIndex = -1;
        if (requireBase) {
            Material reqMat = slot.getLeatherMaterial();
            ItemStack[] contents = player.getInventory().getStorageContents();
            for (int i = 0; i < contents.length; i++) {
                ItemStack stack = contents[i];
                if (stack != null && stack.getType() == reqMat && !plugin.getItemFactory().isGarment(stack)) {
                    baseSlotIndex = i;
                    break;
                }
            }
            if (baseSlotIndex == -1) {
                return "You need a plain " + reqMat.name().toLowerCase().replace('_', ' ') + " in your inventory.";
            }
        }

        // 3. Validate extra leather
        if (extraLeather > 0 && !player.getInventory().contains(Material.LEATHER, extraLeather)) {
            return "You need " + extraLeather + "x Leather to sew this garment.";
        }

        // 4. Deduct everything atomically
        if (fee > 0 && vaultEconomy != null) {
            var resp = vaultEconomy.withdrawPlayer(player, fee);
            if (!resp.transactionSuccess()) {
                return "Payment failed: " + resp.errorMessage;
            }
        }

        if (requireBase && baseSlotIndex >= 0) {
            ItemStack stack = player.getInventory().getItem(baseSlotIndex);
            if (stack != null) {
                stack.setAmount(stack.getAmount() - 1);
                player.getInventory().setItem(baseSlotIndex, stack.getAmount() <= 0 ? null : stack);
            }
        }

        if (extraLeather > 0) {
            player.getInventory().removeItem(new ItemStack(Material.LEATHER, extraLeather));
        }

        return null; // success
    }
}
