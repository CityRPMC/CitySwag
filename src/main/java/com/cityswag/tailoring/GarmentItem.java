package com.cityswag.tailoring;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.ResourcePack;
import com.cityswag.hooks.MarriageMasterHook;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.text.DecimalFormat;
import java.util.*;

/**
 * Factory and PDC metadata inspector/updater for physical CitySwag garments,
 * Phase 7 custom 6-material jewelry (8 -> 1,728 milestones), cosmetic pins,
 * wearable bags, and 16-use Master Patterns.
 */
public final class GarmentItem {

    private static final DecimalFormat ONE_DEC = new DecimalFormat("0.#");

    private GarmentItem() {}

    private static NamespacedKey key(String name) {
        return new NamespacedKey(CitySwag.getInstance(), name);
    }

    public static boolean isGarment(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(key("design_id"), PersistentDataType.STRING);
    }

    public static boolean isMasterPattern(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        return stack.getItemMeta().getPersistentDataContainer().has(key("pattern_design_id"), PersistentDataType.STRING);
    }

    public static Garment getSlotType(ItemStack stack) {
        if (!isGarment(stack)) return null;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        String rawSlot = pdc.get(key("garment_slot"), PersistentDataType.STRING);
        if (rawSlot != null && !rawSlot.isBlank()) {
            Garment g = Garment.fromId(rawSlot);
            if (g != null) return g;
        }
        String designId = pdc.get(key("design_id"), PersistentDataType.STRING);
        if (CitySwag.getInstance() != null && CitySwag.getDatabaseManager() != null) {
            Design d = CitySwag.getDatabaseManager().getDesign(designId);
            if (d != null) return d.getType();
        }
        if (designId != null) {
            int us = designId.indexOf('_');
            if (us > 0) {
                Garment fromPrefix = Garment.fromId(designId.substring(0, us));
                if (fromPrefix != null) return fromPrefix;
            }
        }
        return switch (stack.getType()) {
            case LEATHER_HELMET -> Garment.HAT;
            case LEATHER_CHESTPLATE -> Garment.SHIRT;
            case LEATHER_LEGGINGS -> Garment.PANTS;
            case LEATHER_BOOTS -> Garment.BOOTS;
            case LEATHER -> Garment.BACK;
            case IRON_NUGGET -> Garment.PIN;
            default -> Garment.NECK;
        };
    }

    public static boolean isClothingItem(ItemStack stack) {
        Garment slot = getSlotType(stack);
        return slot != null && slot.isClothing();
    }

    public static boolean isJewelryItem(ItemStack stack) {
        Garment slot = getSlotType(stack);
        return slot != null && slot.isJewelry();
    }

    /** True for the 4 stat-bearing jewelry slots (FACE, NECK, WRIST, FINGER — excludes cosmetic PIN). */
    public static boolean isStatJewelryItem(ItemStack stack) {
        Garment slot = getSlotType(stack);
        return slot == Garment.FACE || slot == Garment.NECK || slot == Garment.WRIST || slot == Garment.FINGER;
    }

    public static boolean isBagItem(ItemStack stack) {
        Garment slot = getSlotType(stack);
        return slot != null && slot.isBag();
    }

    public static boolean isAccessoryItem(ItemStack stack) {
        Garment slot = getSlotType(stack);
        return slot != null && slot.isAccessory();
    }

    public static String getDesignId(ItemStack stack) {
        if (!isGarment(stack)) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key("design_id"), PersistentDataType.STRING);
    }

    public static String getGarmentUuid(ItemStack stack) {
        if (!isGarment(stack)) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key("garment_uuid"), PersistentDataType.STRING);
    }

    public static String ensureGarmentUuid(ItemStack stack) {
        String existing = getGarmentUuid(stack);
        ItemMeta meta = stack.getItemMeta();
        boolean dirty = false;
        if (meta.hasMaxStackSize() && meta.getMaxStackSize() > 1) {
            meta.setMaxStackSize(1);
            dirty = true;
        } else if (!meta.hasMaxStackSize() && stack.getMaxStackSize() > 1) {
            meta.setMaxStackSize(1);
            dirty = true;
        }
        if (existing == null || existing.isBlank()) {
            existing = UUID.randomUUID().toString();
            meta.getPersistentDataContainer().set(key("garment_uuid"), PersistentDataType.STRING, existing);
            dirty = true;
        }
        if (dirty) {
            stack.setItemMeta(meta);
        }
        return existing;
    }

    public static void clearEmptyPocketState(ItemStack stack, Map<String, Infusion> registry) {
        if (!isGarment(stack)) return;
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(key("pocket_used"), PersistentDataType.INTEGER, 0);
        int maxEditions = data.getOrDefault(key("max_editions"), PersistentDataType.INTEGER, 0);
        int edition = data.getOrDefault(key("edition"), PersistentDataType.INTEGER, 0);
        String engraving = data.get(key("engraving"), PersistentDataType.STRING);
        boolean wedding = data.has(key("wedding_partner_a"), PersistentDataType.STRING);
        int invested = data.getOrDefault(key("jewelry_invested"), PersistentDataType.INTEGER, 0);
        if (maxEditions <= 0 && edition <= 0 && (engraving == null || engraving.isBlank())
                && !wedding && invested <= 32) {
            data.remove(key("garment_uuid"));
            if (isBagItem(stack)) {
                meta.setMaxStackSize(16);
            }
        }
        stack.setItemMeta(meta);
        refreshLore(stack, registry);
    }

    public static String getBrandName(ItemStack stack) {
        if (!isGarment(stack)) return "Independent";
        String b = stack.getItemMeta().getPersistentDataContainer().get(key("brand_name"), PersistentDataType.STRING);
        return (b == null || b.isBlank()) ? "Independent" : b;
    }

    public static String getCollection(ItemStack stack) {
        if (!isGarment(stack)) return "Core";
        String c = stack.getItemMeta().getPersistentDataContainer().get(key("collection"), PersistentDataType.STRING);
        return (c == null || c.isBlank()) ? "Core" : c;
    }

    public static String getDesignName(ItemStack stack) {
        if (!isGarment(stack)) return "Garment";
        String n = stack.getItemMeta().getPersistentDataContainer().get(key("design_name"), PersistentDataType.STRING);
        return (n == null || n.isBlank()) ? "Garment" : n;
    }

    public static int getQualityScore(ItemStack stack) {
        if (!isGarment(stack)) return QualityTier.STANDARD.qualityScore();
        Integer q = stack.getItemMeta().getPersistentDataContainer().get(key("quality"), PersistentDataType.INTEGER);
        return q != null ? q : QualityTier.STANDARD.qualityScore();
    }

    public static QualityTier getQualityTier(ItemStack stack) {
        if (!isGarment(stack)) return QualityTier.STANDARD;
        String raw = stack.getItemMeta().getPersistentDataContainer().get(key("quality_tier"), PersistentDataType.STRING);
        if (raw != null) return QualityTier.fromId(raw);
        return QualityTier.fromScore(getQualityScore(stack));
    }

    public static JewelryMaterial getJewelryMaterial(ItemStack stack) {
        if (!isStatJewelryItem(stack)) return null;
        String raw = stack.getItemMeta().getPersistentDataContainer().get(key("jewelry_material"), PersistentDataType.STRING);
        return raw == null || raw.isBlank() ? null : JewelryMaterial.fromId(raw);
    }

    /**
     * Exact number of material blocks/ingots actually consumed into this jewelry piece.
     * Returns 0 for admin test copies, cosmetic pins, or legacy pre-Phase-7 items (anti-dupe guarantee).
     */
    public static int getJewelryInvestedUnits(ItemStack stack) {
        if (!isStatJewelryItem(stack)) return 0;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        if (!pdc.has(key("jewelry_material"), PersistentDataType.STRING)) return 0;
        Integer inv = pdc.get(key("jewelry_invested"), PersistentDataType.INTEGER);
        return inv == null ? 0 : Math.max(0, inv);
    }

    public static String getEngraving(ItemStack stack) {
        if (!isGarment(stack)) return null;
        String e = stack.getItemMeta().getPersistentDataContainer().get(key("engraving"), PersistentDataType.STRING);
        return (e == null || e.isBlank()) ? null : e;
    }

    public static boolean isWeddingRing(ItemStack stack) {
        if (!isGarment(stack)) return false;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        String a = pdc.get(key("wedding_partner_a"), PersistentDataType.STRING);
        String b = pdc.get(key("wedding_partner_b"), PersistentDataType.STRING);
        return a != null && !a.isBlank() && b != null && !b.isBlank();
    }

    public static UUID[] getWeddingPartnerUuids(ItemStack stack) {
        if (!isWeddingRing(stack)) return null;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        try {
            UUID a = UUID.fromString(pdc.get(key("wedding_partner_a"), PersistentDataType.STRING));
            UUID b = UUID.fromString(pdc.get(key("wedding_partner_b"), PersistentDataType.STRING));
            return new UUID[]{a, b};
        } catch (Exception ignored) {
            return null;
        }
    }

    public static UUID getWeddingSpouseFor(ItemStack stack, UUID wearerUuid) {
        if (wearerUuid == null) return null;
        UUID[] pair = getWeddingPartnerUuids(stack);
        if (pair == null) return null;
        if (wearerUuid.equals(pair[0])) return pair[1];
        if (wearerUuid.equals(pair[1])) return pair[0];
        return null;
    }

    /** True only if {@code stack} is a wedding ring AND both stamped partners are STILL married right now. */
    public static boolean isWeddingMarriageStillActive(ItemStack stack) {
        UUID[] pair = getWeddingPartnerUuids(stack);
        if (pair == null) return false;
        boolean requireMM = Configuration.getJewelry() == null
                || Configuration.getJewelry().getBoolean("wedding-rings.require-marriage-master-when-installed", true);
        if (!requireMM || !MarriageMasterHook.isAvailable()) {
            return true;
        }
        return MarriageMasterHook.areMarried(pair[0], pair[1]);
    }

    public static int getConditionHits(ItemStack stack) {
        if (!isGarment(stack) || isJewelryItem(stack)) return 0;
        Integer hits = stack.getItemMeta().getPersistentDataContainer().get(key("condition_hits"), PersistentDataType.INTEGER);
        return hits != null ? Math.max(0, hits) : 0;
    }

    public static int getConditionPercent(ItemStack stack) {
        if (!isGarment(stack) || isJewelryItem(stack)) return 100;
        QualityTier tier = getQualityTier(stack);
        int maxHits = tier.maxConditionHits();
        int hits = getConditionHits(stack);
        if (hits <= 0) return 100;
        if (hits >= maxHits) return 0;
        int pct = (int) Math.round(100.0 * (maxHits - hits) / maxHits);
        return Math.clamp(pct, 1, 99);
    }

    public static double getConditionMultiplier(ItemStack stack) {
        int pct = getConditionPercent(stack);
        if (pct >= 50) return 1.0;
        if (pct > 0) return 0.5;
        return 0.0;
    }

    public static String formatConditionBadge(int pct) {
        if (pct >= 50) return "<green>" + pct + "%";
        if (pct > 0) return "<yellow>" + pct + "% (Worn)";
        return "<red>0% (Worn Out)";
    }

    public static List<String> getInfusionIds(ItemStack stack) {
        if (!isGarment(stack)) return List.of();
        String csv = stack.getItemMeta().getPersistentDataContainer().get(key("infusions"), PersistentDataType.STRING);
        if (csv == null || csv.isBlank()) return List.of();
        List<String> ids = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty() && !ids.contains(trimmed)) ids.add(trimmed);
        }
        return ids;
    }

    public static int getBagCapacityForTier(QualityTier tier) {
        QualityTier t = tier == null ? QualityTier.STANDARD : tier;
        int def = switch (t) {
            case STANDARD -> 6;
            case REFINED -> 9;
            case PRIME -> 18;
        };
        if (Configuration.getJewelry() == null) return def;
        return Math.clamp(Configuration.getJewelry().getInt("bags.slots-by-tier." + t.name(), def), 1, 18);
    }

    public static int getPocketCapacity(ItemStack stack, Map<String, Infusion> registry) {
        if (!isGarment(stack)) return 0;
        QualityTier tier = getQualityTier(stack);
        if (isBagItem(stack)) {
            return getBagCapacityForTier(tier);
        }
        if (registry == null) return 0;
        for (String id : getInfusionIds(stack)) {
            Infusion inf = registry.get(id);
            if (inf != null && inf.getType() == Infusion.EffectType.POCKETS) {
                return inf.pocketSlots(tier);
            }
        }
        return 0;
    }

    /** Creates an item with default material settings (used for clothes, bags, pins, or admin copies). */
    public static ItemStack createGarment(
            Design design,
            String tailorName,
            UUID tailorUuid,
            int editionNumber,
            QualityTier tier,
            List<String> infusionIds,
            Map<String, Infusion> infusionRegistry
    ) {
        int defaultUnits = (design.getType().isJewelry() && design.getType() != Garment.PIN)
                ? switch (tier) { case STANDARD -> 8; case REFINED -> 16; case PRIME -> 32; }
                : 0;
        JewelryMaterial defaultMat = (design.getType().isJewelry() && design.getType() != Garment.PIN)
                ? JewelryMaterial.GOLD : null;
        return createGarment(design, tailorName, tailorUuid, editionNumber, tier,
                infusionIds, infusionRegistry, defaultMat, defaultUnits, null, null, null, null);
    }

    /** Creates an admin test copy (`jewelry_invested = 0` so free admin copies can never be melted for blocks). */
    public static ItemStack createAdminCopy(
            Design design,
            String recipientName,
            UUID recipientUuid,
            int editionNumber,
            Map<String, Infusion> infusionRegistry
    ) {
        JewelryMaterial mat = (design.getType().isJewelry() && design.getType() != Garment.PIN)
                ? JewelryMaterial.GOLD : null;
        return createGarment(design, recipientName, recipientUuid, editionNumber, QualityTier.STANDARD,
                List.of(), infusionRegistry, mat, 0, null, null, null, null);
    }

    /**
     * Full factory for Clothing, 6-Material Jewelry (8 -> 1,728), Cosmetic Pins, and Wearable Bags.
     */
    public static ItemStack createGarment(
            Design design,
            String tailorName,
            UUID tailorUuid,
            int editionNumber,
            QualityTier tier,
            List<String> infusionIds,
            Map<String, Infusion> infusionRegistry,
            JewelryMaterial jewelryMaterial,
            int investedUnits,
            String engravingText,
            UUID weddingPartnerA,
            UUID weddingPartnerB,
            String weddingCoupleNames
    ) {
        Garment slot = design.getType();
        boolean isStatJewelry = (slot == Garment.FACE || slot == Garment.NECK
                || slot == Garment.WRIST || slot == Garment.FINGER);

        QualityTier effectiveTier = isStatJewelry && investedUnits >= 8
                ? JewelryMaterial.qualityTierForUnits(investedUnits)
                : (tier == null ? QualityTier.STANDARD : tier);

        Material baseMat;
        if (slot.isClothing()) {
            baseMat = slot.leatherMaterial;
        } else if (slot.isBag()) {
            baseMat = Material.LEATHER;
        } else if (slot == Garment.PIN) {
            baseMat = Material.IRON_NUGGET;
        } else {
            baseMat = (jewelryMaterial == JewelryMaterial.NETHERITE) ? Material.IRON_NUGGET : Material.GOLD_NUGGET;
        }

        ItemStack item = new ItemStack(baseMat);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof LeatherArmorMeta lm) {
            lm.setColor(Color.fromRGB(design.getDominantRgb() & 0xFFFFFF));
        }
        if (jewelryMaterial == JewelryMaterial.NETHERITE) {
            meta.setFireResistant(true);
        }
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

        boolean hasEngraving = engravingText != null && !engravingText.isBlank();
        boolean isWedding = slot == Garment.FINGER && weddingPartnerA != null && weddingPartnerB != null;
        boolean highCarat = isStatJewelry && investedUnits > 32;
        boolean adminZeroValue = isStatJewelry && investedUnits <= 0;
        boolean uniqueCopy = design.isLimitedEdition() || hasEngraving || isWedding || highCarat || adminZeroValue;

        if (slot.isAccessory()) {
            meta.setMaxStackSize(uniqueCopy ? 1 : 16);
        }

        int quality = effectiveTier.qualityScore();
        List<String> cleanInfusions = (slot.isClothing() && infusionIds != null && infusionRegistry != null)
                ? infusionIds.stream()
                    .map(s -> s.trim().toLowerCase(Locale.ROOT))
                    .filter(s -> !s.isEmpty() && infusionRegistry.containsKey(s))
                    .distinct()
                    .toList()
                : List.of();

        PersistentDataContainer data = meta.getPersistentDataContainer();
        if (uniqueCopy) {
            setStr(data, "garment_uuid", UUID.randomUUID().toString());
            setStr(data, "copier_uuid", tailorUuid != null ? tailorUuid.toString() : "");
            setStr(data, "copier_name", tailorName != null ? tailorName : "");
            data.set(key("edition"), PersistentDataType.INTEGER,
                    design.isLimitedEdition() ? Math.max(1, editionNumber) : 0);
            data.set(key("copied_at"), PersistentDataType.LONG, System.currentTimeMillis());
        } else {
            data.set(key("edition"), PersistentDataType.INTEGER, 0);
        }

        setStr(data, "design_id", design.getId());
        setStr(data, "garment_slot", slot.name());
        setStr(data, "design_name", design.getName());
        setStr(data, "brand_name", design.getBrandName());
        setStr(data, "collection", design.getCollection());
        setStr(data, "designer_uuid", design.getDesignerUuid().toString());
        setStr(data, "designer_name", design.getDesignerName());
        setStr(data, "quality_tier", effectiveTier.name());
        setStr(data, "infusions", String.join(",", cleanInfusions));

        if (isStatJewelry && jewelryMaterial != null) {
            setStr(data, "jewelry_material", jewelryMaterial.name());
            data.set(key("jewelry_invested"), PersistentDataType.INTEGER, Math.max(0, investedUnits));
        }
        if (hasEngraving) {
            setStr(data, "engraving", engravingText.trim());
        }
        if (isWedding) {
            setStr(data, "wedding_partner_a", weddingPartnerA.toString());
            setStr(data, "wedding_partner_b", weddingPartnerB.toString());
            setStr(data, "wedding_couple", weddingCoupleNames != null ? weddingCoupleNames : "Married Pair");
        }
        data.set(key("corp_id"), PersistentDataType.LONG, design.getCorpId());
        data.set(key("max_editions"), PersistentDataType.INTEGER, design.getMaxEditions());
        data.set(key("quality"), PersistentDataType.INTEGER, quality);
        data.set(key("condition_hits"), PersistentDataType.INTEGER, 0);
        data.set(key("pocket_used"), PersistentDataType.INTEGER, 0);
        data.set(key("designed_at"), PersistentDataType.LONG, design.getCreatedAt());
        item.setItemMeta(meta);

        item.setData(DataComponentTypes.ITEM_NAME, Component.text(design.getName()));
        if (slot.isClothing()) {
            item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(slot.equipmentSlot)
                    .assetId(Key.key(ResourcePack.NAMESPACE, design.getId()))
                    .build());
        } else {
            item.setData(DataComponentTypes.ITEM_MODEL, Key.key(ResourcePack.NAMESPACE, design.getId()));
        }

        refreshLore(item, infusionRegistry);
        return item;
    }

    /** Upgrades a single stat-bearing jewelry piece to {@code newInvestedUnits} (stamping unique UUID & maxStack=1). */
    public static void upgradeJewelryInvestedUnits(
            ItemStack item,
            int newInvestedUnits,
            Map<String, Infusion> infusionRegistry
    ) {
        if (!isStatJewelryItem(item)) return;
        ensureGarmentUuid(item);
        QualityTier nextTier = JewelryMaterial.qualityTierForUnits(newInvestedUnits);
        ItemMeta meta = item.getItemMeta();
        meta.setMaxStackSize(1);
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(key("jewelry_invested"), PersistentDataType.INTEGER, Math.max(0, newInvestedUnits));
        setStr(data, "quality_tier", nextTier.name());
        data.set(key("quality"), PersistentDataType.INTEGER, nextTier.qualityScore());
        item.setItemMeta(meta);
        refreshLore(item, infusionRegistry);
    }

    public static void refreshLore(ItemStack item, Map<String, Infusion> infusionRegistry) {
        if (!isGarment(item)) return;
        ItemMeta meta = item.getItemMeta();
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);

        PersistentDataContainer data = meta.getPersistentDataContainer();
        String designId = data.getOrDefault(key("design_id"), PersistentDataType.STRING, "unknown");
        String name = data.getOrDefault(key("design_name"), PersistentDataType.STRING, "Garment");
        String brand = data.getOrDefault(key("brand_name"), PersistentDataType.STRING, "Independent");
        String collection = data.getOrDefault(key("collection"), PersistentDataType.STRING, "Core");
        String designer = data.getOrDefault(key("designer_name"), PersistentDataType.STRING, "Unknown");
        String designerUuid = data.getOrDefault(key("designer_uuid"), PersistentDataType.STRING, "");
        String copier = data.getOrDefault(key("copier_name"), PersistentDataType.STRING, designer);
        int edition = data.getOrDefault(key("edition"), PersistentDataType.INTEGER, 1);
        int maxEditions = data.getOrDefault(key("max_editions"), PersistentDataType.INTEGER, 0);
        long designedAt = data.getOrDefault(key("designed_at"), PersistentDataType.LONG, System.currentTimeMillis());

        Garment slot = getSlotType(item);
        String typeTitle = slot != null ? slot.title() : slotTitleFromMaterial(item.getType());

        QualityTier tier = getQualityTier(item);
        int quality = getQualityScore(item);
        int condPct = getConditionPercent(item);

        JewelryMaterial jMat = getJewelryMaterial(item);
        int invested = getJewelryInvestedUnits(item);

        String tierDisplay;
        if (slot == Garment.PIN) {
            tierDisplay = "<white>Cosmetic Pin";
        } else if (slot != null && slot.isJewelry() && jMat != null) {
            String msLabel = invested >= 8 ? JewelryMaterial.milestoneTitleForUnits(invested) : "Sample";
            tierDisplay = jMat.getColorTag() + jMat.getDisplayName() + " <dark_gray>- <white>" + msLabel;
        } else {
            tierDisplay = tier.badge(quality);
        }

        String garmentUuid = data.get(key("garment_uuid"), PersistentDataType.STRING);
        int pocketUsed = (garmentUuid != null && CitySwag.getInstance() != null && CitySwag.getDatabaseManager() != null)
                ? CitySwag.getDatabaseManager().getPocketItemCount(garmentUuid)
                : data.getOrDefault(key("pocket_used"), PersistentDataType.INTEGER, 0);
        data.set(key("pocket_used"), PersistentDataType.INTEGER, pocketUsed);

        String editionStr = maxEditions > 0
                ? ("#" + Math.max(1, edition) + "/" + maxEditions)
                : (edition > 0 ? ("#" + edition) : "Unlimited");
        String dateStr = (CitySwag.getInstance() != null && CitySwag.getDesignManager() != null)
                ? CitySwag.getDesignManager().formatDate(designedAt)
                : "";

        List<String> extraFeatureLines = new ArrayList<>();
        if (slot != null && slot.isClothing()) {
            List<String> infIds = getInfusionIds(item);
            if (infusionRegistry != null) {
                for (String infId : infIds) {
                    Infusion inf = infusionRegistry.get(infId);
                    if (inf != null) {
                        extraFeatureLines.add(inf.badgeLine(tier, pocketUsed));
                    }
                }
            }
        } else if (slot != null && slot.isBag()) {
            int cap = getBagCapacityForTier(tier);
            extraFeatureLines.add("<aqua>- Bag Storage <gray>(" + pocketUsed + "/" + cap + " slots)");
            extraFeatureLines.add("<dark_gray>  Equip in /swag jewelry");
        } else if (slot == Garment.PIN) {
            extraFeatureLines.add("<gray>- Cosmetic Pin <dark_gray>(0 weight)");
            String eng = getEngraving(item);
            if (eng != null) {
                extraFeatureLines.add("<yellow>\"<white>" + Text.escape(eng) + "<yellow>\"");
            }
            extraFeatureLines.add("<dark_gray>Equip in /swag jewelry");
        } else if (slot != null && slot.isJewelry()) {
            if (jMat != null && invested >= 8) {
                extraFeatureLines.addAll(jMat.describePerksAtUnits(invested, slot));
                double effWeight = invested * jMat.density();
                int meltBack = JewelryMaterial.computeMeltRefund(invested);
                extraFeatureLines.add("<gray>Invested: <white>" + invested + "x " + jMat.getUnitLabel()
                        + " <dark_gray>(Weight " + ONE_DEC.format(effWeight) + ")");
                extraFeatureLines.add("<dark_gray>Melt return (85%): " + meltBack + "x " + jMat.getUnitLabel());
            }
            if (isWeddingRing(item)) {
                String couple = data.getOrDefault(key("wedding_couple"), PersistentDataType.STRING, "Married Pair");
                if (isWeddingMarriageStillActive(item)) {
                    extraFeatureLines.add("<gold>- Wedding Band <gray>(" + Text.escape(couple) + ")");
                    extraFeatureLines.add("<gray>  Set as Primary in /swag jewelry for death protection");
                } else {
                    extraFeatureLines.add("<gray>- Former Wedding Band <dark_gray>(" + Text.escape(couple) + ")");
                    extraFeatureLines.add("<dark_gray>  Marriage ended (wedding protection inactive)");
                }
            }
            String eng = getEngraving(item);
            if (eng != null) {
                extraFeatureLines.add("<yellow>\"<white>" + Text.escape(eng) + "<yellow>\"");
            }
            extraFeatureLines.add("<dark_gray>Equip in /swag jewelry");
        }

        List<String> template = Configuration.getConfig() != null
                ? Configuration.getConfig().getStringList("lang.item-lore")
                : List.of(
                    "<gold>%brand% <dark_gray>/ <aqua>%collection%",
                    "<gray>Edition <white>%edition% <dark_gray>| %tier_badge%",
                    "<gray>Condition: %condition_badge%",
                    "<gray>By <white>%designer%",
                    "<dark_gray>%type% | %date%"
                );

        List<Component> built = new ArrayList<>();
        boolean insertedExtras = false;

        for (String line : template) {
            if (slot != null && slot.isJewelry() && line.contains("%condition_badge%")) {
                continue;
            }
            if (line.contains("%designer%") && !insertedExtras && !extraFeatureLines.isEmpty()) {
                built.add(Component.empty());
                for (String fl : extraFeatureLines) {
                    built.add(Text.mini(fl));
                }
                built.add(Component.empty());
                insertedExtras = true;
            }
            String out = line
                    .replace("%name%", Text.escape(name))
                    .replace("%brand%", Text.escape(brand))
                    .replace("%collection%", Text.escape(collection))
                    .replace("%edition%", Text.escape(editionStr))
                    .replace("%tier_badge%", tierDisplay)
                    .replace("%condition_badge%", formatConditionBadge(condPct))
                    .replace("%designer%", Text.escape(designer))
                    .replace("%uuid%", Text.escape(designerUuid))
                    .replace("%type%", Text.escape(typeTitle))
                    .replace("%date%", Text.escape(dateStr))
                    .replace("%id%", Text.escape(designId))
                    .replace("%copier%", Text.escape(copier));
            built.add(Text.mini(out));
        }

        if (!insertedExtras && !extraFeatureLines.isEmpty()) {
            built.add(Component.empty());
            for (String fl : extraFeatureLines) {
                built.add(Text.mini(fl));
            }
        }

        meta.lore(built);
        item.setItemMeta(meta);
    }

    public static void addInfusion(ItemStack item, String infusionId, Map<String, Infusion> registry) {
        if (!isGarment(item) || !isClothingItem(item)) return;
        Infusion inf = registry.get(infusionId);
        if (inf == null) return;
        if (inf.getType() == Infusion.EffectType.POCKETS) {
            ensureGarmentUuid(item);
        }
        List<String> current = new ArrayList<>(getInfusionIds(item));
        if (!current.contains(inf.getId())) {
            current.add(inf.getId());
        }
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key("infusions"), PersistentDataType.STRING, String.join(",", current));
        item.setItemMeta(meta);
        refreshLore(item, registry);
    }

    public static int applyConditionWear(ItemStack item, int deltaHits, Map<String, Infusion> registry) {
        if (!isGarment(item) || isJewelryItem(item) || deltaHits <= 0) return 100;
        int beforePct = getConditionPercent(item);
        if (beforePct <= 0) return 0;

        int maxHits = getQualityTier(item).maxConditionHits();
        int nextHits = Math.min(maxHits, getConditionHits(item) + deltaHits);

        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key("condition_hits"), PersistentDataType.INTEGER, nextHits);
        item.setItemMeta(meta);

        int afterPct = getConditionPercent(item);
        if (afterPct != beforePct) {
            refreshLore(item, registry);
        }
        return afterPct;
    }

    public static void resetCondition(ItemStack item, Map<String, Infusion> registry) {
        if (!isGarment(item)) return;
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key("condition_hits"), PersistentDataType.INTEGER, 0);
        item.setItemMeta(meta);
        refreshLore(item, registry);
    }

    // ---- 16-Use Master Patterns (Unlimited Designs Only) ----

    public static ItemStack createMasterPattern(Design design, Player printer, int maxUses) {
        String matName = Configuration.getTailoring().getString("master-pattern.material", "FLOW_BANNER_PATTERN");
        Material mat = Material.matchMaterial(matName.toUpperCase(Locale.ROOT));
        if (mat == null) mat = Material.PAPER;

        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.setMaxStackSize(1);
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP, ItemFlag.HIDE_ATTRIBUTES);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        setStr(pdc, "pattern_uuid", UUID.randomUUID().toString());
        setStr(pdc, "pattern_design_id", design.getId());
        setStr(pdc, "pattern_design_name", design.getName());
        setStr(pdc, "pattern_brand", design.getBrandName());
        setStr(pdc, "pattern_printer", printer.getName());
        pdc.set(key("pattern_uses"), PersistentDataType.INTEGER, maxUses);
        pdc.set(key("pattern_max_uses"), PersistentDataType.INTEGER, maxUses);
        stack.setItemMeta(meta);

        refreshPatternMeta(stack, design);
        return stack;
    }

    public static String getPatternDesignId(ItemStack stack) {
        if (!isMasterPattern(stack)) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key("pattern_design_id"), PersistentDataType.STRING);
    }

    public static int getPatternUses(ItemStack stack) {
        if (!isMasterPattern(stack)) return 0;
        return stack.getItemMeta().getPersistentDataContainer().getOrDefault(key("pattern_uses"), PersistentDataType.INTEGER, 0);
    }

    public static int consumePatternUse(ItemStack patternStack, Design design) {
        if (!isMasterPattern(patternStack)) return 0;
        ItemMeta meta = patternStack.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int cur = pdc.getOrDefault(key("pattern_uses"), PersistentDataType.INTEGER, 0);
        int next = Math.max(0, cur - 1);
        pdc.set(key("pattern_uses"), PersistentDataType.INTEGER, next);
        patternStack.setItemMeta(meta);
        if (next > 0) {
            refreshPatternMeta(patternStack, design);
        }
        return next;
    }

    private static void refreshPatternMeta(ItemStack stack, Design design) {
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String name = design != null ? design.getName()
                : pdc.getOrDefault(key("pattern_design_name"), PersistentDataType.STRING, "Garment");
        String brand = design != null ? design.getBrandName()
                : pdc.getOrDefault(key("pattern_brand"), PersistentDataType.STRING, "Independent");
        String slot = design != null ? design.getType().title() : "Garment";
        String id = pdc.getOrDefault(key("pattern_design_id"), PersistentDataType.STRING, "unknown");
        int uses = pdc.getOrDefault(key("pattern_uses"), PersistentDataType.INTEGER, 16);
        int max = pdc.getOrDefault(key("pattern_max_uses"), PersistentDataType.INTEGER, 16);

        meta.displayName(Text.mini("<gold>Pattern: <white>" + Text.escape(name)));
        meta.lore(List.of(
                Text.mini("<gray>Brand: <gold>" + Text.escape(brand) + " <dark_gray>(" + slot + ")"),
                Text.mini("<gray>Uses left: <aqua>" + uses + "/" + max),
                Component.empty(),
                Text.mini("<gray>Craft at a Loom or place inside"),
                Text.mini("<gray>a Factory Input Barrel."),
                Text.mini("<dark_gray>ID: " + Text.escape(id))
        ));
        stack.setItemMeta(meta);
    }

    private static String slotTitleFromMaterial(Material mat) {
        return switch (mat) {
            case LEATHER_HELMET -> "Hat";
            case LEATHER_CHESTPLATE -> "Shirt";
            case LEATHER_LEGGINGS -> "Pants";
            case LEATHER_BOOTS -> "Boots";
            case LEATHER -> "Bag";
            case IRON_NUGGET -> "Pin";
            default -> "Jewelry";
        };
    }

    private static void setStr(PersistentDataContainer data, String k, String value) {
        data.set(key(k), PersistentDataType.STRING, value == null ? "" : value);
    }
}
