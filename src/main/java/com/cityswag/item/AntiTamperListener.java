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
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Prevents washing, re-dyeing, vanilla loom consumption, or anvil spoofing of CitySwag items,
 * and blocks equipping revoked garments.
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
            player.sendMessage(Component.text("Custom garments cannot be washed in a cauldron.", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCraftTamper(PrepareItemCraftEvent event) {
        if (!plugin.getConfig().getBoolean("branding.anti-tamper", true)) return;
        ClothingItemFactory factory = plugin.getItemFactory();
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (factory.isAnyCitySwagSpecial(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilTamper(PrepareAnvilEvent event) {
        if (!plugin.getConfig().getBoolean("branding.anti-tamper", true)) return;
        ClothingItemFactory factory = plugin.getItemFactory();
        if (factory.isAnyCitySwagSpecial(event.getInventory().getFirstItem())
                || factory.isAnyCitySwagSpecial(event.getInventory().getSecondItem())) {
            event.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVanillaLoomProtect(InventoryClickEvent event) {
        if (event.getInventory().getType() != InventoryType.LOOM) return;
        ClothingItemFactory factory = plugin.getItemFactory();
        if (factory.isMasterPattern(event.getCursor())
                || factory.getColorfastPigmentDye(event.getCursor()) != null
                || (event.isShiftClick() && (factory.isMasterPattern(event.getCurrentItem())
                || factory.getColorfastPigmentDye(event.getCurrentItem()) != null))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEquipRevokedClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (isRevokedGarment(event.getCurrentItem()) || isRevokedGarment(event.getCursor())) {
            if (event.getSlotType() == InventoryType.SlotType.ARMOR || event.isShiftClick()) {
                event.setCancelled(true);
                player.sendMessage(Component.text("This clothing design was revoked by staff.", NamedTextColor.RED));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEquipRevokedInteract(PlayerInteractEvent event) {
        if (isRevokedGarment(event.getItem())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("This clothing design was revoked by staff.", NamedTextColor.RED));
        }
    }

    private boolean isRevokedGarment(ItemStack item) {
        String id = plugin.getItemFactory().getDesignId(item);
        if (id == null) return false;
        ClothingDesign design = plugin.getDatabaseManager().getDesign(id);
        return design != null && design.isRevoked();
    }
}
