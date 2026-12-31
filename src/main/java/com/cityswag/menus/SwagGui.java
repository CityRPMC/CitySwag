package com.cityswag.menus;

import com.cityswag.designs.Design;
import com.cityswag.designs.ResourcePack;
import com.cityswag.utils.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lightweight native Paper InventoryHolder menu with per-slot click handlers.
 */
public class SwagGui implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();
    private Consumer<InventoryClickEvent> bottomClickHandler;

    public SwagGui(int rows, Component title) {
        this.inventory = Bukkit.createInventory(this, rows * 9, title);
    }

    public void setBottomClickHandler(Consumer<InventoryClickEvent> bottomClickHandler) {
        this.bottomClickHandler = bottomClickHandler;
    }

    public void handleBottomClick(InventoryClickEvent event) {
        if (bottomClickHandler != null) {
            bottomClickHandler.accept(event);
        }
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> onClick) {
        inventory.setItem(slot, item);
        if (onClick != null) {
            actions.put(slot, onClick);
        } else {
            actions.remove(slot);
        }
    }

    public void fillBorder(Material glassMaterial) {
        ItemStack pane = item(glassMaterial, " ");
        int size = inventory.getSize();
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int r = i / 9, c = i % 9;
            if (r == 0 || r == rows - 1 || c == 0 || c == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    public void handleClick(InventoryClickEvent event) {
        Consumer<InventoryClickEvent> handler = actions.get(event.getRawSlot());
        if (handler != null) {
            handler.accept(event);
        }
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    public static ItemStack item(Material material, String miniName, String... miniLore) {
        return item(material, miniName, Arrays.asList(miniLore));
    }

    public static ItemStack item(Material material, String miniName, List<String> miniLore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(Text.mini(miniName));
        if (miniLore != null && !miniLore.isEmpty()) {
            meta.lore(miniLore.stream().map(Text::mini).toList());
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack leatherItem(Material leatherMaterial, int rgb, String miniName, String... miniLore) {
        return leatherItem(leatherMaterial, rgb, miniName, Arrays.asList(miniLore));
    }

    public static ItemStack leatherItem(Material leatherMaterial, int rgb, String miniName, List<String> miniLore) {
        ItemStack stack = new ItemStack(leatherMaterial);
        ItemMeta meta = stack.getItemMeta();
        if (meta instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(rgb & 0xFFFFFF));
        }
        meta.displayName(Text.mini(miniName));
        if (miniLore != null && !miniLore.isEmpty()) {
            meta.lore(miniLore.stream().map(Text::mini).toList());
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        stack.setItemMeta(meta);
        return stack;
    }

    public static ItemStack designItem(Design design, String miniName, List<String> miniLore) {
        ItemStack stack = leatherItem(design.getType().leatherMaterial, design.getDominantRgb(), miniName, miniLore);
        if (design.getType().isAccessory()) {
            try {
                stack.setData(DataComponentTypes.ITEM_MODEL, Key.key(ResourcePack.NAMESPACE, design.getId()));
            } catch (Throwable ignored) {}
        }
        return stack;
    }

    public static ItemStack withGlint(ItemStack stack, boolean glint) {
        if (!glint || stack == null) return stack;
        ItemMeta meta = stack.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);
        return stack;
    }
}
