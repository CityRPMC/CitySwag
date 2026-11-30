package com.cityswag.item;

import com.cityswag.CitySwagPlugin;
import com.cityswag.hook.NexoHook;
import com.cityswag.model.*;
import com.cityswag.recipe.DyeRecipeCalculator;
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
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * Constructs and updates physical garments, finite Master Patterns, Colorfast Pigments,
 * Design Easels, and studio tools.
 */
public class ClothingItemFactory {
    private final CitySwagPlugin plugin;

    public final NamespacedKey KEY_DESIGN_ID;
    public final NamespacedKey KEY_GARMENT_UUID;
    public final NamespacedKey KEY_EDITION;
    public final NamespacedKey KEY_DESIGNER_UUID;
    public final NamespacedKey KEY_QUALITY;
    public final NamespacedKey KEY_CONDITION;
    public final NamespacedKey KEY_INFUSIONS;
    public final NamespacedKey KEY_BATCH_ID;
    public final NamespacedKey KEY_REPLICA;

    public final NamespacedKey KEY_MASTER_DESIGN_ID;
    public final NamespacedKey KEY_MASTER_USES;

    public final NamespacedKey KEY_COLORFAST_DYE;
    public final NamespacedKey KEY_EASEL_ITEM;
    public final NamespacedKey KEY_EASEL_GROUP;
    public final NamespacedKey KEY_STUDIO_TOOL;

    public record GarmentMetadata(
            String designId,
            String garmentUuid,
            String brand,
            String collection,
            int quality,
            int condition,
            List<String> infusionIds
    ) {}

    public ClothingItemFactory(CitySwagPlugin plugin) {
        this.plugin = plugin;
        this.KEY_DESIGN_ID = new NamespacedKey(plugin, "design_id");
        this.KEY_GARMENT_UUID = new NamespacedKey(plugin, "garment_uuid");
        this.KEY_EDITION = new NamespacedKey(plugin, "edition");
        this.KEY_DESIGNER_UUID = new NamespacedKey(plugin, "designer_uuid");
        this.KEY_QUALITY = new NamespacedKey(plugin, "quality");
        this.KEY_CONDITION = new NamespacedKey(plugin, "condition");
        this.KEY_INFUSIONS = new NamespacedKey(plugin, "infusions");
        this.KEY_BATCH_ID = new NamespacedKey(plugin, "batch_id");
        this.KEY_REPLICA = new NamespacedKey(plugin, "factory_replica");

        this.KEY_MASTER_DESIGN_ID = new NamespacedKey(plugin, "master_design_id");
        this.KEY_MASTER_USES = new NamespacedKey(plugin, "master_uses");

        this.KEY_COLORFAST_DYE = new NamespacedKey(plugin, "colorfast_dye");
        this.KEY_EASEL_ITEM = new NamespacedKey(plugin, "easel_item");
        this.KEY_EASEL_GROUP = new NamespacedKey(plugin, "easel_group");
        this.KEY_STUDIO_TOOL = new NamespacedKey(plugin, "studio_tool");
    }

    public ItemStack createGarmentItem(
            ClothingDesign design,
            int editionNumber,
            int quality,
            int condition,
            List<String> infusionIds,
            String batchId,
            boolean factoryReplica
    ) {
        GarmentSlot slot = design.getSlot();
        ItemStack item = new ItemStack(slot.getLeatherMaterial());
        int clampedQuality = Math.max(0, Math.min(100, quality));
        int clampedCondition = Math.max(0, Math.min(100, condition));
        List<String> cleanInfusions = infusionIds == null ? List.of() : List.copyOf(infusionIds);
        String garmentUuid = UUID.randomUUID().toString();
        String shortBatch = (batchId == null || batchId.isBlank())
                ? garmentUuid.substring(0, 8)
                : batchId;

        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        int rgb = design.getPrimaryColorRgb() & 0xFFFFFF;
        meta.setColor(Color.fromRGB(rgb));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE);

        meta.displayName(Component.text(design.getName(), TextColor.color(rgb))
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));

        applyArmorAttributes(meta, slot, clampedCondition);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_DESIGN_ID, PersistentDataType.STRING, design.getId());
        pdc.set(KEY_GARMENT_UUID, PersistentDataType.STRING, garmentUuid);
        pdc.set(KEY_EDITION, PersistentDataType.INTEGER, editionNumber);
        pdc.set(KEY_DESIGNER_UUID, PersistentDataType.STRING, design.getDesignerUuid().toString());
        pdc.set(KEY_QUALITY, PersistentDataType.INTEGER, clampedQuality);
        pdc.set(KEY_CONDITION, PersistentDataType.INTEGER, clampedCondition);
        pdc.set(KEY_INFUSIONS, PersistentDataType.STRING, String.join(",", cleanInfusions));
        pdc.set(KEY_BATCH_ID, PersistentDataType.STRING, shortBatch);
        pdc.set(KEY_REPLICA, PersistentDataType.BYTE, (byte) (factoryReplica ? 1 : 0));

        meta.lore(buildGarmentLore(design, editionNumber, clampedQuality, clampedCondition, cleanInfusions, shortBatch, factoryReplica));
        item.setItemMeta(meta);

        String ns = plugin.getNexoPackExporter().getNamespace();
        Equippable equippable = Equippable.equippable(slot.getEquipmentSlot())
                .assetId(Key.key(ns, design.getId()))
                .build();
        item.setData(DataComponentTypes.EQUIPPABLE, equippable);

        return item;
    }

    /**
     * Creates a non-tradeable preview leather armor piece bound to a temporary Test Fit asset ID
     * for displaying the exact final equippable armor on a studio ArmorStand.
     */
    public ItemStack createTestFitArmorPiece(GarmentSlot slot, String customAssetId, int rgb) {
        ItemStack item = new ItemStack(slot.getLeatherMaterial());
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(rgb & 0xFFFFFF));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE);
        item.setItemMeta(meta);

        String ns = plugin.getNexoPackExporter().getNamespace();
        Equippable equippable = Equippable.equippable(slot.getEquipmentSlot())
                .assetId(Key.key(ns, customAssetId))
                .build();
        item.setData(DataComponentTypes.EQUIPPABLE, equippable);
        return item;
    }

    public void updateGarmentCondition(ItemStack item, int newCondition) {
        if (!isGarment(item)) return;
        int clamped = Math.max(0, Math.min(100, newCondition));
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();

        Integer oldCond = pdc.get(KEY_CONDITION, PersistentDataType.INTEGER);
        if (oldCond != null && oldCond == clamped) return;

        pdc.set(KEY_CONDITION, PersistentDataType.INTEGER, clamped);
        String designId = pdc.get(KEY_DESIGN_ID, PersistentDataType.STRING);
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design != null) {
            int edition = pdc.getOrDefault(KEY_EDITION, PersistentDataType.INTEGER, 1);
            int quality = pdc.getOrDefault(KEY_QUALITY, PersistentDataType.INTEGER, 65);
            String rawInf = pdc.getOrDefault(KEY_INFUSIONS, PersistentDataType.STRING, "");
            List<String> infs = rawInf.isBlank() ? List.of() : Arrays.asList(rawInf.split(","));
            String batch = pdc.getOrDefault(KEY_BATCH_ID, PersistentDataType.STRING, "atelier");
            boolean replica = pdc.getOrDefault(KEY_REPLICA, PersistentDataType.BYTE, (byte) 0) == 1;

            applyArmorAttributes(meta, design.getSlot(), clamped);
            meta.lore(buildGarmentLore(design, edition, quality, clamped, infs, batch, replica));
        }
        item.setItemMeta(meta);
    }

    private void applyArmorAttributes(ItemMeta meta, GarmentSlot slot, int condition) {
        meta.removeAttributeModifier(Attribute.ARMOR);
        meta.removeAttributeModifier(Attribute.ARMOR_TOUGHNESS);
        if (!plugin.getConfig().getBoolean("tailoring.custom-attributes.enabled", false)) return;

        double condScale = conditionMultiplier(condition);
        if (condScale <= 0.0) return;

        double armorVal = switch (slot) {
            case HELMET -> plugin.getConfig().getDouble("tailoring.custom-attributes.helmet-armor", 2.0);
            case CHESTPLATE -> plugin.getConfig().getDouble("tailoring.custom-attributes.chestplate-armor", 5.0);
            case LEGGINGS -> plugin.getConfig().getDouble("tailoring.custom-attributes.leggings-armor", 4.0);
            case BOOTS -> plugin.getConfig().getDouble("tailoring.custom-attributes.boots-armor", 2.0);
        } * condScale;

        double toughness = plugin.getConfig().getDouble("tailoring.custom-attributes.toughness", 0.0) * condScale;
        EquipmentSlotGroup group = switch (slot) {
            case HELMET -> EquipmentSlotGroup.HEAD;
            case CHESTPLATE -> EquipmentSlotGroup.CHEST;
            case LEGGINGS -> EquipmentSlotGroup.LEGS;
            case BOOTS -> EquipmentSlotGroup.FEET;
        };

        meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(
                new NamespacedKey(plugin, "armor_" + slot.getId()),
                armorVal,
                AttributeModifier.Operation.ADD_NUMBER,
                group
        ));
        if (toughness > 0) {
            meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(
                    new NamespacedKey(plugin, "toughness_" + slot.getId()),
                    toughness,
                    AttributeModifier.Operation.ADD_NUMBER,
                    group
            ));
        }
    }

    public double conditionMultiplier(int condition) {
        int worn = plugin.getConfig().getInt("condition.worn-threshold", 50);
        int tattered = plugin.getConfig().getInt("condition.tattered-threshold", 15);
        if (condition >= worn) return 1.0;
        if (condition < tattered) return 0.0;
        return 0.50;
    }

    private List<Component> buildGarmentLore(
            ClothingDesign design,
            int edition,
            int quality,
            int condition,
            List<String> infusionIds,
            String batchId,
            boolean replica
    ) {
        List<Component> lore = new ArrayList<>();
        lore.add(ni(Component.text(design.getBrand(), NamedTextColor.GOLD)
                .append(Component.text(" · " + design.getCollection(), NamedTextColor.GRAY))));
        lore.add(ni(Component.text("Designer: ", NamedTextColor.DARK_GRAY)
                .append(Component.text(design.getDesignerName(), NamedTextColor.WHITE))));

        if (design.isLimitedEdition()) {
            lore.add(ni(Component.text("Limited Edition: ", NamedTextColor.LIGHT_PURPLE)
                    .append(Component.text("#" + edition + " / " + design.getMaxEditions(), NamedTextColor.WHITE))));
        } else {
            String origin = replica ? "Factory Run #" + edition : "Hand-Tailored #" + edition;
            lore.add(ni(Component.text(origin, NamedTextColor.GRAY)));
        }

        QualityTier tier = QualityTier.fromScore(quality);
        lore.add(ni(Component.text("Quality: ", NamedTextColor.GRAY)
                .append(Component.text(tier.label() + " (" + quality + "%)", tier.color()))));

        int wornThresh = plugin.getConfig().getInt("condition.worn-threshold", 50);
        int tatteredThresh = plugin.getConfig().getInt("condition.tattered-threshold", 15);
        String condLabel = condition >= wornThresh ? "Crisp" : (condition >= tatteredThresh ? "Worn" : "Tattered");
        NamedTextColor condColor = condition >= wornThresh ? NamedTextColor.GREEN
                : (condition >= tatteredThresh ? NamedTextColor.YELLOW : NamedTextColor.RED);
        lore.add(ni(Component.text("Condition: ", NamedTextColor.GRAY)
                .append(Component.text(condLabel + " (" + condition + "%)", condColor))));

        List<InfusionDefinition> defs = plugin.getInfusionRegistry().resolveList(infusionIds);
        if (!defs.isEmpty()) {
            lore.add(Component.empty());
            double condScale = conditionMultiplier(condition);
            for (InfusionDefinition def : defs) {
                double basePotency = def.potencyForQuality(quality);
                double effective = def.effect() == InfusionEffect.DEEP_POCKETS ? basePotency : basePotency * condScale;
                NamedTextColor infColor = (effective > 0.0) ? NamedTextColor.AQUA : NamedTextColor.DARK_GRAY;
                lore.add(ni(Component.text(def.formatLine(effective), infColor)));
            }
            if (condScale < 1.0) {
                lore.add(ni(Component.text("Steam at a Loom to restore full effect.", NamedTextColor.YELLOW)));
            }
        }

        if (!design.isSyncedToNexo()) {
            lore.add(Component.empty());
            lore.add(ni(Component.text("Texture queued for next pack sync", NamedTextColor.YELLOW)));
        }

        lore.add(ni(Component.text("Batch: " + batchId, NamedTextColor.DARK_GRAY)));
        return lore;
    }

    // ---- Finite Master Patterns ----

    public ItemStack createMasterPattern(ClothingDesign design, int quality, int uses, List<String> infusionIds) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        int clampedQuality = Math.max(1, Math.min(100, quality));
        int clampedUses = Math.max(1, uses);
        List<String> cleanInf = infusionIds == null ? List.of() : List.copyOf(infusionIds);

        meta.displayName(ni(Component.text("Master Pattern: " + design.getName(), NamedTextColor.GOLD)
                .decoration(TextDecoration.BOLD, true)));

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(KEY_MASTER_DESIGN_ID, PersistentDataType.STRING, design.getId());
        pdc.set(KEY_MASTER_USES, PersistentDataType.INTEGER, clampedUses);
        pdc.set(KEY_QUALITY, PersistentDataType.INTEGER, clampedQuality);
        pdc.set(KEY_INFUSIONS, PersistentDataType.STRING, String.join(",", cleanInf));

        meta.lore(buildMasterLore(design, clampedQuality, clampedUses, cleanInf));
        item.setItemMeta(meta);
        return item;
    }

    /**
     * Decrements 1 charge from a Master Pattern. Returns null if uses hit 0.
     */
    public ItemStack consumeOneMasterUse(ItemStack master) {
        if (!isMasterPattern(master)) return null;
        ItemStack copy = master.asOne();
        ItemMeta meta = copy.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int remaining = pdc.getOrDefault(KEY_MASTER_USES, PersistentDataType.INTEGER, 1) - 1;
        if (remaining <= 0) {
            return null;
        }
        pdc.set(KEY_MASTER_USES, PersistentDataType.INTEGER, remaining);
        String designId = pdc.get(KEY_MASTER_DESIGN_ID, PersistentDataType.STRING);
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design != null) {
            int quality = pdc.getOrDefault(KEY_QUALITY, PersistentDataType.INTEGER, 75);
            String rawInf = pdc.getOrDefault(KEY_INFUSIONS, PersistentDataType.STRING, "");
            List<String> infs = rawInf.isBlank() ? List.of() : Arrays.asList(rawInf.split(","));
            meta.lore(buildMasterLore(design, quality, remaining, infs));
        }
        copy.setItemMeta(meta);
        return copy;
    }

    private List<Component> buildMasterLore(ClothingDesign design, int quality, int uses, List<String> infusionIds) {
        List<Component> lore = new ArrayList<>();
        QualityTier tier = QualityTier.fromScore(quality);
        lore.add(ni(Component.text(design.getBrand() + " · " + design.getSlot().getDisplayName(), NamedTextColor.GRAY)));
        lore.add(ni(Component.text("Quality Ceiling: ", NamedTextColor.GRAY)
                .append(Component.text(tier.label() + " (" + quality + "%)", tier.color()))));
        lore.add(ni(Component.text("Remaining Runs: ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(uses), NamedTextColor.YELLOW))));

        int totalDyes = plugin.getConfig().getInt("recipes.dye-count." + design.getSlot().getId(), 8);
        double thresh = plugin.getConfig().getDouble("recipes.accent-guarantee-threshold", 0.05);
        Map<Material, Integer> dyes = DyeRecipeCalculator.calculate(design.getPixels(), totalDyes, thresh);

        lore.add(Component.empty());
        lore.add(ni(Component.text("Per-Batch Inputs:", NamedTextColor.WHITE)));
        lore.add(ni(Component.text(" · 1x " + NexoHook.formatMaterial(design.getSlot().getLeatherMaterial()), NamedTextColor.GRAY)));
        int strCost = plugin.getConfig().getInt("recipes.thread-string-cost", 4);
        if (strCost > 0) {
            lore.add(ni(Component.text(" · " + strCost + "x String", NamedTextColor.GRAY)));
        }
        for (Map.Entry<Material, Integer> e : dyes.entrySet()) {
            lore.add(ni(Component.text(" · " + e.getValue() + "x " + NexoHook.formatMaterial(e.getKey()), NamedTextColor.GRAY)));
        }
        for (InfusionDefinition def : plugin.getInfusionRegistry().resolveList(infusionIds)) {
            lore.add(ni(Component.text(" · " + def.amount() + "x " + plugin.getInfusionRegistry().ingredientLabel(def)
                    + " (" + def.name() + ")", NamedTextColor.AQUA)));
        }
        lore.add(Component.empty());
        lore.add(ni(Component.text("Place in a Factory Line input barrel.", NamedTextColor.DARK_GRAY)));
        return lore;
    }

    // ---- Colorfast Pigments ----

    public ItemStack createColorfastPigment(Material vanillaDye, int amount) {
        ItemStack item = new ItemStack(vanillaDye, Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();
        int rgb = DyeRecipeCalculator.rgbForDye(vanillaDye);
        int q = plugin.getConfig().getInt("recipes.colorfast-pigment-quality", 95);
        meta.displayName(ni(Component.text("Colorfast " + NexoHook.formatMaterial(vanillaDye), TextColor.color(rgb))
                .decoration(TextDecoration.BOLD, true)));
        meta.lore(List.of(
                ni(Component.text("Material Grade: " + q + "%", NamedTextColor.AQUA)),
                ni(Component.text("Replaces standard dye during tailoring or factory runs.", NamedTextColor.GRAY))
        ));
        meta.getPersistentDataContainer().set(KEY_COLORFAST_DYE, PersistentDataType.STRING, vanillaDye.name());
        item.setItemMeta(meta);
        return item;
    }

    // ---- Easels & Studio Tools ----

    public ItemStack createEaselItem() {
        ItemStack item = new ItemStack(Material.ARMOR_STAND);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(ni(Component.text("Design Easel", NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true)));
        meta.lore(List.of(
                ni(Component.text("Right-click the ground to set up a standing", NamedTextColor.GRAY)),
                ni(Component.text("2-panel studio easel with live mannequin preview.", NamedTextColor.GRAY)),
                ni(Component.text("Right-click the easel to sit and paint.", NamedTextColor.YELLOW))
        ));
        meta.getPersistentDataContainer().set(KEY_EASEL_ITEM, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack createStudioTool(Material material, String toolId, String title, NamedTextColor color, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(ni(Component.text(title, color).decoration(TextDecoration.BOLD, true)));
        List<Component> lore = new ArrayList<>(loreLines.length);
        for (String line : loreLines) {
            lore.add(ni(Component.text(line, NamedTextColor.GRAY)));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(KEY_STUDIO_TOOL, PersistentDataType.STRING, toolId);
        item.setItemMeta(meta);
        return item;
    }

    // ---- Fast Inspectors ----

    public boolean isGarment(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_DESIGN_ID, PersistentDataType.STRING);
    }

    public boolean isMasterPattern(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_MASTER_DESIGN_ID, PersistentDataType.STRING);
    }

    public Material getColorfastPigmentDye(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String name = item.getItemMeta().getPersistentDataContainer().get(KEY_COLORFAST_DYE, PersistentDataType.STRING);
        return name == null ? null : Material.matchMaterial(name);
    }

    public boolean isEaselItem(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(KEY_EASEL_ITEM, PersistentDataType.BYTE);
    }

    public boolean isAnyCitySwagSpecial(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(KEY_DESIGN_ID, PersistentDataType.STRING)
                || pdc.has(KEY_MASTER_DESIGN_ID, PersistentDataType.STRING)
                || pdc.has(KEY_COLORFAST_DYE, PersistentDataType.STRING)
                || pdc.has(KEY_EASEL_ITEM, PersistentDataType.BYTE)
                || pdc.has(KEY_STUDIO_TOOL, PersistentDataType.STRING);
    }

    public String getDesignId(ItemStack item) {
        if (!isGarment(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_DESIGN_ID, PersistentDataType.STRING);
    }

    public String getMasterDesignId(ItemStack item) {
        if (!isMasterPattern(item)) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_MASTER_DESIGN_ID, PersistentDataType.STRING);
    }

    public int getMasterQuality(ItemStack item) {
        if (!isMasterPattern(item)) return 0;
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(KEY_QUALITY, PersistentDataType.INTEGER, 65);
    }

    public List<String> getMasterInfusions(ItemStack item) {
        if (!isMasterPattern(item)) return List.of();
        String raw = item.getItemMeta().getPersistentDataContainer().getOrDefault(KEY_INFUSIONS, PersistentDataType.STRING, "");
        return raw.isBlank() ? List.of() : Arrays.asList(raw.split(","));
    }

    public String getStudioToolId(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(KEY_STUDIO_TOOL, PersistentDataType.STRING);
    }

    public GarmentMetadata readGarmentMetadata(ItemStack item) {
        if (!isGarment(item)) return null;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String designId = pdc.get(KEY_DESIGN_ID, PersistentDataType.STRING);
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design == null || design.isRevoked()) return null;

        String garmentUuid = pdc.getOrDefault(KEY_GARMENT_UUID, PersistentDataType.STRING, designId);
        int quality = pdc.getOrDefault(KEY_QUALITY, PersistentDataType.INTEGER, 65);
        int condition = pdc.getOrDefault(KEY_CONDITION, PersistentDataType.INTEGER, 100);
        String rawInf = pdc.getOrDefault(KEY_INFUSIONS, PersistentDataType.STRING, "");
        List<String> infs = rawInf.isBlank() ? List.of() : Arrays.asList(rawInf.split(","));

        return new GarmentMetadata(
                designId,
                garmentUuid,
                design.getBrand(),
                design.getCollection(),
                quality,
                condition,
                infs
        );
    }

    private static Component ni(Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }
}
