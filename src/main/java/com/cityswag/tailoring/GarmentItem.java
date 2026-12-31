package com.cityswag.tailoring;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.ResourcePack;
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

import java.util.*;

/**
 * Factory and PDC metadata inspector/updater for physical CitySwag garments and 16-use Master Patterns.
 */
public final class GarmentItem {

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

    public static String getDesignId(ItemStack stack) {
        if (!isGarment(stack)) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key("design_id"), PersistentDataType.STRING);
    }

    public static String getGarmentUuid(ItemStack stack) {
        if (!isGarment(stack)) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(key("garment_uuid"), PersistentDataType.STRING);
    }

    /** Ensures legacy Phase 2 garments get a unique garment_uuid if needed (e.g. when retrofitting Cargo Pockets). */
    public static String ensureGarmentUuid(ItemStack stack) {
        String existing = getGarmentUuid(stack);
        if (existing != null && !existing.isBlank()) return existing;
        String created = UUID.randomUUID().toString();
        ItemMeta meta = stack.getItemMeta();
        meta.getPersistentDataContainer().set(key("garment_uuid"), PersistentDataType.STRING, created);
        stack.setItemMeta(meta);
        return created;
    }

    /**
     * Resets cached pocket count to 0 and strips {@code garment_uuid} on Unlimited garments so emptied
     * clothes dropped on death become stackable again.
     */
    public static void clearEmptyPocketState(ItemStack stack, Map<String, Infusion> registry) {
        if (!isGarment(stack)) return;
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer data = meta.getPersistentDataContainer();
        data.set(key("pocket_used"), PersistentDataType.INTEGER, 0);
        int maxEditions = data.getOrDefault(key("max_editions"), PersistentDataType.INTEGER, 0);
        int edition = data.getOrDefault(key("edition"), PersistentDataType.INTEGER, 0);
        if (maxEditions <= 0 && edition <= 0) {
            data.remove(key("garment_uuid"));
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

    public static int getConditionHits(ItemStack stack) {
        if (!isGarment(stack)) return 0;
        Integer hits = stack.getItemMeta().getPersistentDataContainer().get(key("condition_hits"), PersistentDataType.INTEGER);
        return hits != null ? Math.max(0, hits) : 0;
    }

    /** Returns Condition as an integer percentage from 0 to 100. */
    public static int getConditionPercent(ItemStack stack) {
        if (!isGarment(stack)) return 100;
        QualityTier tier = getQualityTier(stack);
        int maxHits = tier.maxConditionHits();
        int hits = getConditionHits(stack);
        if (hits <= 0) return 100;
        if (hits >= maxHits) return 0;
        int pct = (int) Math.round(100.0 * (maxHits - hits) / maxHits);
        // Never round a partially damaged item (< maxHits) down to 0%, or >0 hits up to 100%
        return Math.clamp(pct, 1, 99);
    }

    /**
     * Perk effectiveness multiplier based on Condition:
     * - 50%..100%: 1.0 (Full effect)
     * - 1%..49%:   0.5 (Creased / half effect)
     * - 0%:        0.0 (Frayed / paused until Steam Repaired)
     */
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

    public static int getPocketCapacity(ItemStack stack, Map<String, Infusion> registry) {
        if (!isGarment(stack)) return 0;
        QualityTier tier = getQualityTier(stack);
        for (String id : getInfusionIds(stack)) {
            Infusion inf = registry.get(id);
            if (inf != null && inf.getType() == Infusion.EffectType.POCKETS) {
                return inf.pocketSlots(tier);
            }
        }
        return 0;
    }

    /** Creates a freshly tailored physical garment with dominant-color dyed leather icon + EQUIPPABLE + Unbreakable. */
    public static ItemStack createGarment(
            Design design,
            String tailorName,
            UUID tailorUuid,
            int editionNumber,
            QualityTier tier,
            List<String> infusionIds,
            Map<String, Infusion> infusionRegistry
    ) {
        ItemStack item = new ItemStack(design.getType().leatherMaterial);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(design.getDominantRgb() & 0xFFFFFF));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE);

        int quality = tier.qualityScore();
        List<String> cleanInfusions = infusionIds == null ? List.of() : infusionIds.stream()
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty() && infusionRegistry.containsKey(s))
                .distinct()
                .toList();

        PersistentDataContainer data = meta.getPersistentDataContainer();
        // Unlimited designs omit unique per-copy IDs/timestamps at craft time so brand-new copies
        // match via ItemStack.isSimilar() inside CityCorp ChestShops; Cargo Pockets stamp garment_uuid
        // lazily on first /swag pockets open. Limited Editions get unique serials immediately.
        if (design.isLimitedEdition()) {
            setStr(data, "garment_uuid", UUID.randomUUID().toString());
            setStr(data, "copier_uuid", tailorUuid != null ? tailorUuid.toString() : "");
            setStr(data, "copier_name", tailorName != null ? tailorName : "");
            data.set(key("edition"), PersistentDataType.INTEGER, Math.max(1, editionNumber));
            data.set(key("copied_at"), PersistentDataType.LONG, System.currentTimeMillis());
        } else {
            data.set(key("edition"), PersistentDataType.INTEGER, 0);
        }
        setStr(data, "design_id", design.getId());
        setStr(data, "design_name", design.getName());
        setStr(data, "brand_name", design.getBrandName());
        setStr(data, "collection", design.getCollection());
        setStr(data, "designer_uuid", design.getDesignerUuid().toString());
        setStr(data, "designer_name", design.getDesignerName());
        setStr(data, "quality_tier", tier.name());
        setStr(data, "infusions", String.join(",", cleanInfusions));
        data.set(key("corp_id"), PersistentDataType.LONG, design.getCorpId());
        data.set(key("max_editions"), PersistentDataType.INTEGER, design.getMaxEditions());
        data.set(key("quality"), PersistentDataType.INTEGER, quality);
        data.set(key("condition_hits"), PersistentDataType.INTEGER, 0);
        data.set(key("pocket_used"), PersistentDataType.INTEGER, 0);
        data.set(key("designed_at"), PersistentDataType.LONG, design.getCreatedAt());
        item.setItemMeta(meta);

        item.setData(DataComponentTypes.ITEM_NAME, Component.text(design.getName()));
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(design.getType().equipmentSlot)
                .assetId(Key.key(ResourcePack.NAMESPACE, design.getId()))
                .build());

        refreshLore(item, infusionRegistry);
        return item;
    }

    /** Rebuilds the garment's lore from its current PDC tags (Quality, Condition, Infusions, Pocket usage). */
    public static void refreshLore(ItemStack item, Map<String, Infusion> infusionRegistry) {
        if (!isGarment(item)) return;
        ItemMeta meta = item.getItemMeta();
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE);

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

        Design liveDesign = CitySwag.getDatabaseManager().getDesign(designId);
        String typeTitle = liveDesign != null ? liveDesign.getType().title() : slotTitleFromMaterial(item.getType());

        QualityTier tier = getQualityTier(item);
        int quality = getQualityScore(item);
        int condPct = getConditionPercent(item);

        String garmentUuid = data.get(key("garment_uuid"), PersistentDataType.STRING);
        int pocketUsed = garmentUuid != null
                ? CitySwag.getDatabaseManager().getPocketItemCount(garmentUuid)
                : data.getOrDefault(key("pocket_used"), PersistentDataType.INTEGER, 0);
        data.set(key("pocket_used"), PersistentDataType.INTEGER, pocketUsed);

        String editionStr = maxEditions > 0
                ? ("#" + Math.max(1, edition) + "/" + maxEditions)
                : (edition > 0 ? ("#" + edition) : "Unlimited");
        String dateStr = CitySwag.getDesignManager().formatDate(designedAt);

        List<String> template = Configuration.getConfig().getStringList("lang.item-lore");
        List<Component> built = new ArrayList<>();

        List<String> infIds = getInfusionIds(item);
        boolean insertedInfusions = false;

        for (String line : template) {
            if (line.contains("%designer%") && !insertedInfusions && !infIds.isEmpty()) {
                built.add(Component.empty());
                for (String infId : infIds) {
                    Infusion inf = infusionRegistry.get(infId);
                    if (inf != null) {
                        built.add(Text.mini(inf.badgeLine(tier, pocketUsed)));
                    }
                }
                built.add(Component.empty());
                insertedInfusions = true;
            }
            String out = line
                    .replace("%name%", Text.escape(name))
                    .replace("%brand%", Text.escape(brand))
                    .replace("%collection%", Text.escape(collection))
                    .replace("%edition%", Text.escape(editionStr))
                    .replace("%tier_badge%", tier.badge(quality))
                    .replace("%condition_badge%", formatConditionBadge(condPct))
                    .replace("%designer%", Text.escape(designer))
                    .replace("%uuid%", Text.escape(designerUuid))
                    .replace("%type%", Text.escape(typeTitle))
                    .replace("%date%", Text.escape(dateStr))
                    .replace("%id%", Text.escape(designId))
                    .replace("%copier%", Text.escape(copier));
            built.add(Text.mini(out));
        }

        if (!insertedInfusions && !infIds.isEmpty()) {
            built.add(Component.empty());
            for (String infId : infIds) {
                Infusion inf = infusionRegistry.get(infId);
                if (inf != null) {
                    built.add(Text.mini(inf.badgeLine(tier, pocketUsed)));
                }
            }
        }

        meta.lore(built);
        item.setItemMeta(meta);
    }

    public static void addInfusion(ItemStack item, String infusionId, Map<String, Infusion> registry) {
        if (!isGarment(item)) return;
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

    /** Records {@code deltaHits} of wear and refreshes lore only when visible Condition % changes. Returns new %. */
    public static int applyConditionWear(ItemStack item, int deltaHits, Map<String, Infusion> registry) {
        if (!isGarment(item) || deltaHits <= 0) return 100;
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

    /** Decrements 1 use from {@code patternStack}. Returns remaining uses (0 means exhausted & should be removed). */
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
            default -> "Garment";
        };
    }

    private static void setStr(PersistentDataContainer data, String k, String value) {
        data.set(key(k), PersistentDataType.STRING, value == null ? "" : value);
    }
}
