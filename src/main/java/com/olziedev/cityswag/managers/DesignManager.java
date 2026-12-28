package com.olziedev.cityswag.managers;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Design;
import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.designs.ResourcePack;
import com.olziedev.cityswag.painting.Painting;
import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.cityswag.utils.Utils;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;
import java.util.logging.Level;

public class DesignManager extends Manager {

    private BukkitTask reloadTask;

    public DesignManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {}

    /** Registers a painting as an approved design. */
    public void create(Player player, String name, Painting painting) {
        Garment garment = painting.getGarment();
        Design design = new Design(garment.id() + "_" + UUID.randomUUID().toString().substring(0, 8), name, garment,
                player.getUniqueId(), player.getName(), System.currentTimeMillis(), 0, null);
        try {
            this.pack().write(design, painting.toTexture());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not create a design for " + player.getName(), ex);
            Utils.send(player, "create-failed");
            return;
        }
        Utils.send(player, "creating");
        CitySwag.getDatabaseManager().addDesign(design, saved -> {
            if (!saved) {
                Utils.send(player, "create-failed");
                return;
            }
            CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), garment);
            plugin.getLogger().info(player.getName() + " designed " + design.getId() + " (" + design.getName() + ")");
            Utils.send(player, "created", "%name%", design.getName());
            if (player.isOnline() && Configuration.getConfig().getBoolean("settings.give-designer-first-copy")) {
                this.giveCopy(player, design);
            }
            if (this.scheduleReload()) Utils.send(player, "pack-pending");
        });
    }

    public boolean giveCopy(Player player, Design design) {
        if (design.isRemoved()) return false;
        if (player.getInventory().firstEmpty() == -1) {
            Utils.send(player, "inventory-full");
            return false;
        }
        player.getInventory().addItem(this.createItem(design, player));
        return true;
    }

    private ItemStack createItem(Design design, Player copier) {
        Material material = switch (design.getType()) {
            case HAT -> Material.LEATHER_HELMET;
            case SHIRT -> Material.LEATHER_CHESTPLATE;
            case PANTS -> Material.LEATHER_LEGGINGS;
            case BOOTS -> Material.LEATHER_BOOTS;
        };
        EquipmentSlot slot = switch (design.getType()) {
            case HAT -> EquipmentSlot.HEAD;
            case SHIRT -> EquipmentSlot.CHEST;
            case PANTS -> EquipmentSlot.LEGS;
            case BOOTS -> EquipmentSlot.FEET;
        };
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.lore(Configuration.getConfig().getStringList("lang.item-lore").stream()
                .map(line -> Utils.mini(this.replace(line, design)
                        .replace("%copier%", copier.getName())))
                .toList());
        PersistentDataContainer data = meta.getPersistentDataContainer();
        this.set(data, "design_id", design.getId());
        this.set(data, "design_name", design.getName());
        this.set(data, "designer_uuid", design.getDesignerUuid().toString());
        this.set(data, "designer_name", design.getDesignerName());
        this.set(data, "copier_uuid", copier.getUniqueId().toString());
        this.set(data, "copier_name", copier.getName());
        data.set(new NamespacedKey(plugin, "designed_at"), PersistentDataType.LONG, design.getCreatedAt());
        data.set(new NamespacedKey(plugin, "copied_at"), PersistentDataType.LONG, System.currentTimeMillis());
        item.setItemMeta(meta);

        item.setData(DataComponentTypes.ITEM_NAME, Component.text(design.getName()));
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(slot)
                .assetId(Key.key(ResourcePack.NAMESPACE, design.getId())).build());
        return item;
    }

    private void set(PersistentDataContainer data, String key, String value) {
        data.set(new NamespacedKey(plugin, key), PersistentDataType.STRING, value);
    }

    /** Fills the design placeholders used by item lore and menus. */
    public String replace(String text, Design design) {
        return text.replace("%name%", MiniMessage.miniMessage().escapeTags(design.getName()))
                .replace("%designer%", design.getDesignerName())
                .replace("%uuid%", design.getDesignerUuid().toString())
                .replace("%type%", design.getType().title())
                .replace("%date%", new SimpleDateFormat(Configuration.getConfig().getString("settings.date-format"))
                        .format(new Date(design.getCreatedAt())))
                .replace("%id%", design.getId());
    }

    public boolean remove(Design design, Player staff) {
        if (design.isRemoved()) return false;
        try {
            this.pack().revertToLeather(design);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not remove " + design.getId(), ex);
            Utils.send(staff, "remove-failed");
            return false;
        }
        CitySwag.getDatabaseManager().removeDesign(design, staff.getName());
        plugin.getLogger().info(staff.getName() + " removed " + design.getId() + " by " + design.getDesignerName());
        Utils.send(staff, "removed", "%name%", design.getName(), "%designer%", design.getDesignerName());
        this.scheduleReload();
        return true;
    }

    private ResourcePack pack() {
        return new ResourcePack(Path.of(Configuration.getConfig().getString("settings.pack-dir")));
    }

    /** Returns whether an automatic reload is on its way. */
    private boolean scheduleReload() {
        long delay = Configuration.getConfig().getLong("settings.pack-reload-delay-seconds");
        if (delay <= 0) return false;
        if (reloadTask == null) {
            reloadTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                reloadTask = null;
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        Configuration.getConfig().getString("settings.pack-reload-command"));
            }, delay * 20);
        }
        return true;
    }
}
