package com.cityswag.item;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Protects CitySwag designer garments from cauldron washing, crafting-table re-dyeing,
 * anvil spoofing, and blocks equipping revoked designs.
 */
public class AntiTamperListener implements Listener {
    private final CitySwagPlugin plugin;

    public AntiTamperListener(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCauldronWash(CauldronLevelChangeEvent event) {
        if (!plugin.getConfig().getBoolean("branding.anti-tamper", true)) return;
        if (event.getReason() != CauldronLevelChangeEvent.ChangeReason.ARMOR_WASH) return;
        if (!(event.getEntity() instanceof Player player)) return;

        ClothingItemFactory factory = plugin.getItemFactory();
        if (factory.isGarment(player.getInventory().getItemInMainHand())
                || factory.isGarment(player.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
            player.sendMessage(Component.text("Designer garments cannot be washed in a cauldron.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCraftDye(PrepareItemCraftEvent event) {
        if (!plugin.getConfig().getBoolean("branding.anti-tamper", true)) return;
        ClothingItemFactory factory = plugin.getItemFactory();
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (factory.isGarment(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilTamper(PrepareAnvilEvent event) {
        if (!plugin.getConfig().getBoolean("branding.anti-tamper", true)) return;
        ClothingItemFactory factory = plugin.getItemFactory();
        ItemStack first = event.getInventory().getFirstItem();
        ItemStack second = event.getInventory().getSecondItem();
        if (factory.isGarment(first) || factory.isGarment(second)) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEquipRevokedClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        if (isRevokedGarment(current) || isRevokedGarment(cursor)) {
            if (event.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.ARMOR || event.isShiftClick()) {
                event.setCancelled(true);
                player.sendMessage(Component.text("This clothing design has been revoked by staff and cannot be worn.", NamedTextColor.RED));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEquipRevokedInteract(PlayerInteractEvent event) {
        if (isRevokedGarment(event.getItem())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("This clothing design has been revoked by staff and cannot be worn.", NamedTextColor.RED));
        }
    }

    private boolean isRevokedGarment(ItemStack item) {
        String id = plugin.getItemFactory().getDesignId(item);
        if (id == null) return false;
        ClothingDesign design = plugin.getDatabaseManager().getDesign(id);
        return design != null && design.isRevoked();
    }
}
