package com.cityswag.item;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds physical CitySwag garments (dyed leather armor + 26.3+ Equippable asset_id),
 * placeable Design Easel items, and studio hotbar tools.
 */
public class ClothingItemFactory {
    private final CitySwagPlugin plugin;
    public final NamespacedKey KEY_DESIGN_ID;
    public final NamespacedKey KEY_EDITION;
    public final NamespacedKey KEY_DESIGNER_UUID;
    public final NamespacedKey KEY_EASEL_ITEM;
    public final NamespacedKey KEY_STUDIO_TOOL;

    public ClothingItemFactory(CitySwagPlugin plugin) {
        this.plugin = plugin;
        this.KEY_DESIGN_ID = new NamespacedKey(plugin, "design_id");
        this.KEY_EDITION = new NamespacedKey(plugin, "edition");
        this.KEY_DESIGNER_UUID = new NamespacedKey(plugin, "designer_uuid");
        this.KEY_EASEL_ITEM = new NamespacedKey(plugin, "easel_item");
        this.KEY_STUDIO_TOOL = new NamespacedKey(plugin, "studio_tool");
    }

    /**
     * Creates a physical wearable garment ItemStack for the given design and edition number.
     */
    public ItemStack createGarmentItem(ClothingDesign design, int editionNumber) {
        GarmentSlot slot = design.getSlot();
        ItemStack item = new ItemStack(slot.getLeatherMaterial());

        int rgb = design.getPrimaryColorRgb();
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(rgb & 0xFFFFFF));

        TextColor accent = TextColor.color(rgb & 0xFFFFFF);
        meta.displayName(Component.text(design.getName(), accent)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));

        List<Component> lore = new ArrayList<>();
        lore.add(Component.text(design.getBrand(), NamedTextColor.GOLD)
                .append(Component.text(" • " + design.getCollection(), NamedTextColor.GRAY))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Designed by ", NamedTextColor.DARK_GRAY)
                .append(Component.text(design.getDesignerName(), NamedTextColor.WHITE))
                .decoration(TextDecoration.ITALIC, false));

        if (design.getMaxEditions() > 0) {
            lore.add(Component.text("Limited Edition ", NamedTextColor.LIGHT_PURPLE)
                    .append(Component.text("#" + editionNumber + " / " + design.getMaxEditions(), NamedTextColor.WHITE))
                    .decoration(TextDecoration.ITALIC, false));
        } else {
            lore.add(Component.text("Atelier Edition #" + editionNumber, NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false));
        }

        if (!design.isSyncedToNexo()) {
            lore.add(Component.empty());
            lore.add(Component.text("⏳ Texture queued for next pack sync", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
        }

        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_DYE);

        // Optional custom armor defense attributes
        if (plugin.getConfig().getBoolean("sewing.custom-attributes.enabled", false)) {
            double armorVal = switch (slot) {
                case HELMET -> plugin.getConfig().getDouble("sewing.custom-attributes.helmet-armor", 2.0);
                case CHESTPLATE -> plugin.getConfig().getDouble("sewing.custom-attributes.chestplate-armor", 5.0);
                case LEGGINGS -> plugin.getConfig().getDouble("sewing.custom-attributes.leggings-armor", 4.0);
                case BOOTS -> plugin.getConfig().getDouble("sewing.custom-attributes.boots-armor", 2.0);
            };
            double toughness = plugin.getConfig().getDouble("sewing.custom-attributes.toughness", 0.0);
            EquipmentSlotGroup slotGroup = switch (slot) {
                case HELMET -> EquipmentSlotGroup.HEAD;
                case CHESTPLATE -> EquipmentSlotGroup.CHEST;
                case LEGGINGS -> EquipmentSlotGroup.LEGS;
                case BOOTS -> EquipmentSlotGroup.FEET;
            };
            meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(
                    new NamespacedKey(plugin, "armor_" + slot.getId()),
                    armorVal,
                    AttributeModifier.Operation.ADD_NUMBER,
                    slotGroup
            ));
            if (toughness > 0) {
                meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(
                        new NamespacedKey(plugin, "toughness_" + slot.getId()),
                        toughness,
                        AttributeModifier.Operation.ADD_NUMBER,
                        slotGroup
                ));
            }
        }

        // Stamp PDC metadata
        var pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_DESIGN_ID, PersistentDataType.STRING, design.getId());
        pdc.set(KEY_EDITION, PersistentDataType.INTEGER, editionNumber);
        pdc.set(KEY_DESIGNER_UUID, PersistentDataType.STRING, design.getDesignerUuid().toString());
        item.setItemMeta(meta);

        // Apply native 26.3+ Equippable component pointing to our Nexo equipment asset
        String ns = plugin.getNexoPackExporter().getNamespace();
        Equippable equippable = Equippable.equippable(slot.getEquipmentSlot())
                .assetId(Key.key(ns, design.getId()))
                .build();
        item.setData(DataComponentTypes.EQUIPPABLE, equippable);

        return item;
    }

    public ItemStack createEaselItem() {
        ItemStack item = new ItemStack(Material.ITEM_FRAME);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("CitySwag Design Easel", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));
        meta.lore(List.of(
                Component.text("Place on a wall to open your", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("ArtMap-style clothing studio.", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.empty(),
                Component.text("Right-click placed easel to design!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(KEY_EASEL_ITEM, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createStudioTool(Material material, String toolId, String title, NamedTextColor color, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));
        List<Component> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(KEY_STUDIO_TOOL, PersistentDataType.STRING, toolId);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isGarment(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_DESIGN_ID, PersistentDataType.STRING);
    }

    public String getDesignId(ItemStack item) {
        if (!isGarment(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_DESIGN_ID, PersistentDataType.STRING);
    }

    public boolean isEaselItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_EASEL_ITEM, PersistentDataType.BYTE);
    }

    public String getStudioToolId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_STUDIO_TOOL, PersistentDataType.STRING);
    }
}
