package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.menus.PocketsGui;
import com.cityswag.tailoring.DyePalette;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.tailoring.Infusion;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Phase 3 manager handling 1-click supply-chain tailoring, Master Patterns, CityCorp role permission sync,
 * textile infusions & Loom retrofitting, 4-piece Collection Synergy, garment-UUID Cargo Pockets,
 * non-destructive Condition drain, Steam Repair, and Anti-Tamper protections.
 */
public class TailorManager extends Manager implements Listener {

    private static final Set<EntityDamageEvent.DamageCause> WEAR_DAMAGE_CAUSES = EnumSet.of(
            EntityDamageEvent.DamageCause.ENTITY_ATTACK,
            EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK,
            EntityDamageEvent.DamageCause.PROJECTILE,
            EntityDamageEvent.DamageCause.BLOCK_EXPLOSION,
            EntityDamageEvent.DamageCause.ENTITY_EXPLOSION,
            EntityDamageEvent.DamageCause.FALL,
            EntityDamageEvent.DamageCause.FIRE,
            EntityDamageEvent.DamageCause.LAVA,
            EntityDamageEvent.DamageCause.CONTACT,
            EntityDamageEvent.DamageCause.LIGHTNING,
            EntityDamageEvent.DamageCause.SONIC_BOOM,
            EntityDamageEvent.DamageCause.THORNS,
            EntityDamageEvent.DamageCause.FALLING_BLOCK,
            EntityDamageEvent.DamageCause.FLY_INTO_WALL
    );

    private static final Set<EntityDamageEvent.DamageCause> THERMAL_DAMAGE_CAUSES = EnumSet.of(
            EntityDamageEvent.DamageCause.FIRE,
            EntityDamageEvent.DamageCause.FIRE_TICK,
            EntityDamageEvent.DamageCause.LAVA,
            EntityDamageEvent.DamageCause.HOT_FLOOR,
            EntityDamageEvent.DamageCause.CAMPFIRE,
            EntityDamageEvent.DamageCause.FREEZE
    );

    @Getter
    private Map<String, Infusion> infusions = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Material, Integer>> dyeRecipeCache = new ConcurrentHashMap<>();
    private final Map<UUID, TailorSession> tailorSessions = new ConcurrentHashMap<>();
    private final Map<UUID, Double> thermalReductionByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastWearTickMs = new ConcurrentHashMap<>();
    private final Set<String> activeOpenPocketUuids = ConcurrentHashMap.newKeySet();

    private NamespacedKey modArmor;
    private NamespacedKey modSpeed;
    private NamespacedKey modFall;
    private NamespacedKey modBurn;
    private NamespacedKey modWater;
    private NamespacedKey modOxygen;
    private BukkitTask corpSyncTask;

    public TailorManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        this.modArmor = new NamespacedKey(plugin, "swag_armor");
        this.modSpeed = new NamespacedKey(plugin, "swag_speed");
        this.modFall = new NamespacedKey(plugin, "swag_fall");
        this.modBurn = new NamespacedKey(plugin, "swag_burn");
        this.modWater = new NamespacedKey(plugin, "swag_water");
        this.modOxygen = new NamespacedKey(plugin, "swag_oxygen");

        reloadConfigs();
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Register TAILOR_GARMENTS and PRINT_PATTERNS in CityCorp, restore saved role grants, and keep synced
        initCityCorpPermissions();
        this.corpSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::syncCityCorpPermissions, 100L, 100L);

        for (Player online : Bukkit.getOnlinePlayers()) {
            recalculatePlayerAttributes(online);
        }
    }

    public void reloadConfigs() {
        this.infusions = Infusion.loadAll();
        this.dyeRecipeCache.clear();
        for (Player online : Bukkit.getOnlinePlayers()) {
            recalculatePlayerAttributes(online);
        }
    }

    private void initCityCorpPermissions() {
        if (!CityCorpHook.isAvailable()) return;
        if (CityCorpHook.registerRolePermissions()) {
            CityCorpHook.restoreSavedPermissions(CitySwag.getDatabaseManager().getSavedCorpGrants());
        }
    }

    private void syncCityCorpPermissions() {
        if (!CityCorpHook.isAvailable()) return;
        CityCorpHook.registerRolePermissions();
        CitySwag.getDatabaseManager().syncCorpRoleGrants(CityCorpHook.snapshotActivePermissions());
    }

    @Override
    public void close() {
        if (corpSyncTask != null) {
            corpSyncTask.cancel();
            corpSyncTask = null;
        }
        syncCityCorpPermissions();

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof PocketsGui pGui) {
                flushAndReleasePockets(player, pGui);
                player.closeInventory();
            }
            stripPlayerAttributes(player);
        }
        activeOpenPocketUuids.clear();
        tailorSessions.clear();
        thermalReductionByPlayer.clear();
    }

    // ---- Authorization & Master Pattern Checks ----

    /** True if {@code player} has direct brand/designer authority to tailor {@code design} without a Master Pattern. */
    public boolean canTailorDirectly(Player player, Design design) {
        if (design == null || design.isRemoved()) return false;
        if (!design.isCorporate()) {
            return design.getDesignerUuid().equals(player.getUniqueId());
        }
        syncCityCorpPermissions();
        if (CityCorpHook.isAvailable()) {
            return CityCorpHook.hasRolePermission(design.getCorpId(), player.getUniqueId(),
                    CityCorpHook.PERM_TAILOR_GARMENTS);
        }
        return design.getDesignerUuid().equals(player.getUniqueId());
    }

    /** Returns storage slot index (0..35) of a valid Master Pattern for {@code design}, or -1 if none held. */
    public int findHeldPatternSlot(Player player, Design design) {
        if (design == null || design.isRemoved() || design.isLimitedEdition()) return -1;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (!GarmentItem.isMasterPattern(stack)) continue;
            if (design.getId().equals(GarmentItem.getPatternDesignId(stack))
                    && GarmentItem.getPatternUses(stack) > 0) {
                return i;
            }
        }
        return -1;
    }

    public boolean canTailor(Player player, Design design) {
        return canTailorDirectly(player, design) || findHeldPatternSlot(player, design) >= 0;
    }

    public boolean canPrintPattern(Player player, Design design) {
        if (design == null || design.isRemoved() || design.isLimitedEdition()) return false;
        if (!design.isCorporate()) {
            return design.getDesignerUuid().equals(player.getUniqueId());
        }
        syncCityCorpPermissions();
        if (CityCorpHook.isAvailable()) {
            return CityCorpHook.hasRolePermission(design.getCorpId(), player.getUniqueId(),
                    CityCorpHook.PERM_PRINT_PATTERNS);
        }
        return design.getDesignerUuid().equals(player.getUniqueId());
    }

    /** Lists all active designs {@code player} can tailor (via creator/CityCorp role OR a held Master Pattern). */
    public List<Design> listTailorableDesigns(Player player) {
        syncCityCorpPermissions();
        Set<String> heldPatternDesigns = new HashSet<>();
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (GarmentItem.isMasterPattern(stack) && GarmentItem.getPatternUses(stack) > 0) {
                String dId = GarmentItem.getPatternDesignId(stack);
                if (dId != null) heldPatternDesigns.add(dId);
            }
        }

        List<Design> list = new ArrayList<>();
        for (Design d : CitySwag.getDatabaseManager().getDesigns()) {
            if (d.isRemoved()) continue;
            boolean allowed;
            if (!d.isCorporate()) {
                allowed = d.getDesignerUuid().equals(player.getUniqueId());
            } else if (CityCorpHook.isAvailable()) {
                allowed = CityCorpHook.hasRolePermission(d.getCorpId(), player.getUniqueId(),
                        CityCorpHook.PERM_TAILOR_GARMENTS);
            } else {
                allowed = d.getDesignerUuid().equals(player.getUniqueId());
            }
            if (!allowed && !d.isLimitedEdition() && heldPatternDesigns.contains(d.getId())) {
                allowed = true;
            }
            if (allowed) list.add(d);
        }
        return list;
    }

    public TailorSession getOrCreateSession(Player player, Design design) {
        TailorSession cur = tailorSessions.get(player.getUniqueId());
        if (cur == null || !cur.getDesign().getId().equals(design.getId())) {
            cur = new TailorSession(design);
            tailorSessions.put(player.getUniqueId(), cur);
        }
        return cur;
    }

    // ---- Recipe Assembly (Slot Scaling + CIE L*a*b* Dyes + Fabric Tier + Infusions) ----

    public int slotFabricCount(Garment slot) {
        return Math.max(1, Configuration.getTailoring().getInt("slot-scaling." + slot.name() + ".fabric", 4));
    }

    public int slotThreadCount(Garment slot) {
        return Math.max(1, Configuration.getTailoring().getInt("slot-scaling." + slot.name() + ".thread", 2));
    }

    public int slotDyeCount(Garment slot) {
        return Math.max(1, Configuration.getTailoring().getInt("slot-scaling." + slot.name() + ".dyes", 6));
    }

    public LinkedHashMap<Material, Integer> getProportionalDyes(Design design) {
        return dyeRecipeCache.computeIfAbsent(design.getId(), id -> {
            int[] pixels = CitySwag.getDesignManager().readDesignPixels(design);
            int totalDyes = slotDyeCount(design.getType());
            double accent = Configuration.getTailoring().getDouble("dye-accent-threshold", 0.05);
            return DyePalette.computeRecipe(design.getType(), pixels, totalDyes, accent);
        });
    }

    public NexoHook.IngredientSpec selectedFabricSpec(Design design, QualityTier tier, int optionIndex) {
        int fabricAmt = slotFabricCount(design.getType());
        List<NexoHook.IngredientSpec> opts = tier.fabricOptions(fabricAmt);
        int idx = Math.floorMod(optionIndex, opts.size());
        return opts.get(idx);
    }

    public List<NexoHook.IngredientSpec> computeTailorIngredients(TailorSession session) {
        Design design = session.getDesign();
        QualityTier tier = session.getTier();
        List<NexoHook.IngredientSpec> raw = new ArrayList<>();

        // 1. Base Fabric for selected QualityTier
        raw.add(selectedFabricSpec(design, tier, session.getFabricOptionIndex()));

        // 2. Slot-scaled Thread
        String threadRaw = Configuration.getTailoring().getString("thread-item", "STRING");
        NexoHook.IngredientSpec threadSpec = NexoHook.IngredientSpec.parse(threadRaw, slotThreadCount(design.getType()));
        if (threadSpec != null) {
            raw.add(threadSpec.withAmount(slotThreadCount(design.getType())));
        }

        // 3. Perceptual CIE L*a*b* Proportional Dyes
        for (Map.Entry<Material, Integer> e : getProportionalDyes(design).entrySet()) {
            raw.add(new NexoHook.IngredientSpec(e.getKey(), null, e.getValue()));
        }

        // 4. Tier Extra Boosters (e.g. Honeycomb + Glow Ink Pigment for Prime)
        raw.addAll(tier.extraIngredients());

        // 5. Optional Selected Infusions (up to max-infusions-per-garment)
        for (String infId : session.getSelectedInfusions()) {
            Infusion inf = infusions.get(infId);
            if (inf != null && inf.supports(design.getType())) {
                raw.addAll(inf.getIngredients());
            }
        }
        return NexoHook.mergeSpecs(raw);
    }

    public List<Infusion> getCompatibleInfusions(Garment slot) {
        List<Infusion> list = new ArrayList<>();
        for (Infusion inf : infusions.values()) {
            if (inf.supports(slot)) list.add(inf);
        }
        return list;
    }

    public int getMaxInfusionsPerGarment() {
        return Math.clamp(Configuration.getInfusions().getInt("max-infusions-per-garment", 2), 1, 4);
    }

    // ---- 1-Click Tailoring, Master Pattern Printing, Retrofitting & Steam Repair ----

    public boolean tailorGarment(Player player, TailorSession session) {
        Design design = session.getDesign();
        if (design.isRemoved()) return false;
        if (design.isSoldOut()) {
            Text.send(player, "sold-out", "%name%", design.getName());
            return false;
        }
        if (player.getInventory().firstEmpty() == -1) {
            Text.send(player, "inventory-full");
            return false;
        }

        boolean directAuth = canTailorDirectly(player, design);
        int patternSlot = directAuth ? -1 : findHeldPatternSlot(player, design);
        if (!directAuth && patternSlot < 0) {
            if (design.isCorporate()) {
                Text.send(player, "corp-no-tailor-perm", "%brand%", design.getBrandName());
            } else {
                Text.send(player, "no-permission");
            }
            return false;
        }

        List<NexoHook.IngredientSpec> required = computeTailorIngredients(session);
        List<String> missing = NexoHook.findMissing(player, required);
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }

        double fee = session.getTier().fee();
        if (fee > 0 && !chargePlayerOrCorp(player, design, directAuth, fee)) {
            return false;
        }

        if (!NexoHook.consume(player, required)) {
            return false;
        }

        // Consume 1 Master Pattern run if player tailored via held Master Pattern
        if (!directAuth && patternSlot >= 0) {
            ItemStack[] storage = player.getInventory().getStorageContents();
            ItemStack pat = storage[patternSlot];
            int rem = GarmentItem.consumePatternUse(pat, design);
            if (rem <= 0) {
                storage[patternSlot] = null;
            }
            player.getInventory().setStorageContents(storage);
        }

        CitySwag.getDatabaseManager().incrementMintedCount(design);
        int editionNumber = design.getMintedCount();

        List<String> validInfusions = session.getSelectedInfusions().stream()
                .filter(id -> infusions.containsKey(id) && infusions.get(id).supports(design.getType()))
                .limit(getMaxInfusionsPerGarment())
                .toList();

        ItemStack garment = GarmentItem.createGarment(
                design, player.getName(), player.getUniqueId(),
                editionNumber, session.getTier(), validInfusions, infusions
        );
        player.getInventory().addItem(garment);

        // Ensure tailor sees unsynced texture immediately if not yet compiled into Nexo pack.zip
        if (!design.isSyncedToNexo() && CitySwag.getTempPackServer() != null) {
            CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(player);
        }

        String edLabel = design.isLimitedEdition()
                ? ("#" + editionNumber + "/" + design.getMaxEditions())
                : ("#" + editionNumber);
        player.playSound(player.getLocation(), Sound.UI_LOOM_TAKE_RESULT, 0.85f, 1.15f);
        Text.send(player, "tailored",
                "%name%", design.getName(),
                "%tier%", session.getTier().displayName(),
                "%edition%", edLabel);
        return true;
    }

    public boolean printMasterPattern(Player player, Design design) {
        if (design == null || design.isRemoved()) return false;
        if (design.isLimitedEdition()) {
            Text.send(player, "pattern-limited-blocked");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }
        if (!canPrintPattern(player, design)) {
            if (design.isCorporate()) {
                Text.send(player, "corp-no-pattern-perm", "%brand%", design.getBrandName());
            } else {
                Text.send(player, "no-permission");
            }
            return false;
        }
        if (player.getInventory().firstEmpty() == -1) {
            Text.send(player, "inventory-full");
            return false;
        }

        List<NexoHook.IngredientSpec> required = NexoHook.parseList(
                Configuration.getTailoring().getStringList("master-pattern.ingredients"));
        List<String> missing = NexoHook.findMissing(player, required);
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }

        double fee = Configuration.getTailoring().getDouble("master-pattern.fee", 0.0);
        if (fee > 0 && !chargePlayerOrCorp(player, design, true, fee)) {
            return false;
        }
        if (!NexoHook.consume(player, required)) return false;

        int uses = Math.max(1, Configuration.getTailoring().getInt("master-pattern.uses", 16));
        ItemStack pattern = GarmentItem.createMasterPattern(design, player, uses);
        player.getInventory().addItem(pattern);
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.9f, 1.2f);
        Text.send(player, "pattern-printed",
                "%uses%", String.valueOf(uses),
                "%name%", design.getName());
        return true;
    }

    public boolean retrofitInfusion(Player player, ItemStack targetGarment, Infusion infusion) {
        if (!GarmentItem.isGarment(targetGarment) || infusion == null) return false;
        List<String> current = GarmentItem.getInfusionIds(targetGarment);
        int maxInf = getMaxInfusionsPerGarment();
        if (current.size() >= maxInf) {
            Text.send(player, "infusion-slots-full");
            return false;
        }
        if (current.contains(infusion.getId())) return false;

        Garment slot = resolveGarmentSlot(targetGarment);
        if (!infusion.supports(slot)) return false;

        List<String> missing = NexoHook.findMissing(player, infusion.getIngredients());
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }
        if (!NexoHook.consume(player, infusion.getIngredients())) return false;

        GarmentItem.addInfusion(targetGarment, infusion.getId(), infusions);
        recalculatePlayerAttributes(player);
        player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.75f, 1.25f);
        Text.send(player, "infusion-added",
                "%infusion%", infusion.getName(),
                "%name%", GarmentItem.getDesignName(targetGarment));
        return true;
    }

    public boolean steamRepair(Player player, ItemStack targetGarment) {
        if (!GarmentItem.isGarment(targetGarment)) return false;
        if (GarmentItem.getConditionHits(targetGarment) <= 0) {
            Text.send(player, "already-crisp");
            return false;
        }

        List<NexoHook.IngredientSpec> required = NexoHook.parseList(
                Configuration.getTailoring().getStringList("steam-repair.ingredients"));
        List<String> missing = NexoHook.findMissing(player, required);
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }

        double fee = Configuration.getTailoring().getDouble("steam-repair.fee", 0.0);
        if (fee > 0 && VaultHook.isAvailable() && !VaultHook.withdraw(player, fee)) {
            Text.send(player, "insufficient-funds", "%fee%", VaultHook.format(fee));
            return false;
        }
        if (!NexoHook.consume(player, required)) return false;

        GarmentItem.resetCondition(targetGarment, infusions);
        recalculatePlayerAttributes(player);
        player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.65f, 1.35f);
        Text.send(player, "steamed", "%name%", GarmentItem.getDesignName(targetGarment));
        return true;
    }

    public Garment resolveGarmentSlot(ItemStack stack) {
        String designId = GarmentItem.getDesignId(stack);
        Design d = CitySwag.getDatabaseManager().getDesign(designId);
        if (d != null) return d.getType();
        return switch (stack.getType()) {
            case LEATHER_HELMET -> Garment.HAT;
            case LEATHER_CHESTPLATE -> Garment.SHIRT;
            case LEATHER_LEGGINGS -> Garment.PANTS;
            default -> Garment.BOOTS;
        };
    }

    private boolean chargePlayerOrCorp(Player player, Design design, boolean directAuth, double fee) {
        if (fee <= 0) return true;
        if (directAuth && design.isCorporate() && CityCorpHook.isAvailable()) {
            if (!CityCorpHook.withdrawCorporation(design.getCorpId(), player, fee)) {
                Text.send(player, "insufficient-corp-funds",
                        "%fee%", VaultHook.format(fee),
                        "%brand%", design.getBrandName());
                return false;
            }
            return true;
        }
        if (VaultHook.isAvailable() && !VaultHook.withdraw(player, fee)) {
            Text.send(player, "insufficient-funds", "%fee%", VaultHook.format(fee));
            return false;
        }
        return true;
    }

    // ---- Worn Infusion Attributes & 4-Piece Collection Synergy ----

    public boolean hasCollectionSynergy(Player player) {
        if (!Configuration.getInfusions().getBoolean("collection-synergy.enabled", true)) return false;
        int req = Configuration.getInfusions().getInt("collection-synergy.required-pieces", 4);
        ItemStack[] armor = player.getInventory().getArmorContents();
        String refBrand = null;
        String refColl = null;
        int matched = 0;

        for (ItemStack piece : armor) {
            if (!GarmentItem.isGarment(piece) || GarmentItem.getConditionPercent(piece) <= 0) continue;
            String b = GarmentItem.getBrandName(piece);
            String c = GarmentItem.getCollection(piece);
            if (refBrand == null) {
                refBrand = b;
                refColl = c;
                matched = 1;
            } else if (refBrand.equalsIgnoreCase(b) && refColl.equalsIgnoreCase(c)) {
                matched++;
            }
        }
        return matched >= req;
    }

    public void recalculatePlayerAttributes(Player player) {
        if (player == null || !player.isOnline()) return;

        double synergyMult = hasCollectionSynergy(player)
                ? Configuration.getInfusions().getDouble("collection-synergy.bonus-multiplier", 1.10)
                : 1.0;

        double bonusArmor = 0.0;
        double bonusSpeed = 0.0;
        double fallRed = 0.0;
        double thermalRed = 0.0;
        double hydroEff = 0.0;

        for (ItemStack piece : player.getInventory().getArmorContents()) {
            if (!GarmentItem.isGarment(piece)) continue;
            double condMult = GarmentItem.getConditionMultiplier(piece);
            if (condMult <= 0.0) continue;

            QualityTier tier = GarmentItem.getQualityTier(piece);
            for (String infId : GarmentItem.getInfusionIds(piece)) {
                Infusion inf = infusions.get(infId);
                if (inf == null || inf.getType() == Infusion.EffectType.POCKETS) continue;
                double val = inf.effectValue(tier) * condMult * synergyMult;
                switch (inf.getType()) {
                    case ARMOR -> bonusArmor += val;
                    case SPEED -> bonusSpeed += val;
                    case FALL_REDUCTION -> fallRed += val;
                    case THERMAL_REDUCTION -> thermalRed += val;
                    case HYDRO -> hydroEff += val;
                    default -> {}
                }
            }
        }

        fallRed = Math.min(0.75, fallRed);
        thermalRed = Math.min(0.75, thermalRed);
        hydroEff = Math.min(1.0, hydroEff);

        if (thermalRed > 0.0) {
            thermalReductionByPlayer.put(player.getUniqueId(), thermalRed);
        } else {
            thermalReductionByPlayer.remove(player.getUniqueId());
        }

        applyModifier(player, Attribute.ARMOR, modArmor, bonusArmor, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.MOVEMENT_SPEED, modSpeed, bonusSpeed, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        applyModifier(player, Attribute.FALL_DAMAGE_MULTIPLIER, modFall, -fallRed, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.BURNING_TIME, modBurn, -thermalRed, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.WATER_MOVEMENT_EFFICIENCY, modWater, hydroEff, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.OXYGEN_BONUS, modOxygen, hydroEff * 3.0, AttributeModifier.Operation.ADD_NUMBER);
    }

    private void applyModifier(Player player, Attribute attribute, NamespacedKey key,
                               double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier existing = inst.getModifier(key);
        if (Math.abs(amount) < 1e-6) {
            if (existing != null) inst.removeModifier(key);
            return;
        }
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1e-6) {
            return;
        }
        if (existing != null) {
            inst.removeModifier(key);
        }
        inst.addTransientModifier(new AttributeModifier(key, amount, op));
    }

    private void stripPlayerAttributes(Player player) {
        thermalReductionByPlayer.remove(player.getUniqueId());
        removeMod(player, Attribute.ARMOR, modArmor);
        removeMod(player, Attribute.MOVEMENT_SPEED, modSpeed);
        removeMod(player, Attribute.FALL_DAMAGE_MULTIPLIER, modFall);
        removeMod(player, Attribute.BURNING_TIME, modBurn);
        removeMod(player, Attribute.WATER_MOVEMENT_EFFICIENCY, modWater);
        removeMod(player, Attribute.OXYGEN_BONUS, modOxygen);
    }

    private static void removeMod(Player player, Attribute attr, NamespacedKey key) {
        if (key == null) return;
        AttributeInstance inst = player.getAttribute(attr);
        if (inst != null && inst.getModifier(key) != null) {
            inst.removeModifier(key);
        }
    }

    // ---- Worn Cargo Pockets (/swag pockets) ----

    public void openWornPockets(Player player) {
        ItemStack shirt = player.getInventory().getChestplate();
        ItemStack pants = player.getInventory().getLeggings();

        int shirtCap = GarmentItem.getPocketCapacity(shirt, infusions);
        int pantsCap = GarmentItem.getPocketCapacity(pants, infusions);

        if (shirtCap <= 0 && pantsCap <= 0) {
            Text.send(player, "no-cargo-pockets");
            return;
        }

        String shirtUuid = shirtCap > 0 ? GarmentItem.ensureGarmentUuid(shirt) : null;
        String pantsUuid = pantsCap > 0 ? GarmentItem.ensureGarmentUuid(pants) : null;

        // Guard against simultaneous dual-open of the exact same garment UUID
        if ((shirtUuid != null && activeOpenPocketUuids.contains(shirtUuid))
                || (pantsUuid != null && activeOpenPocketUuids.contains(pantsUuid))) {
            Text.send(player, "pockets-busy");
            return;
        }
        if (shirtUuid != null && shirtUuid.equals(pantsUuid)) {
            Text.send(player, "pockets-busy");
            return;
        }

        if (shirtUuid != null) activeOpenPocketUuids.add(shirtUuid);
        if (pantsUuid != null) activeOpenPocketUuids.add(pantsUuid);

        ItemStack[] shirtItems = shirtUuid != null
                ? CitySwag.getDatabaseManager().loadPocketItems(shirtUuid, shirtCap) : null;
        ItemStack[] pantsItems = pantsUuid != null
                ? CitySwag.getDatabaseManager().loadPocketItems(pantsUuid, pantsCap) : null;

        String title = Configuration.getGuis().getString("pockets.title", "<dark_gray>Worn Cargo Pockets");
        PocketsGui gui = new PocketsGui(
                player, title,
                shirtUuid, shirtUuid != null ? GarmentItem.getDesignName(shirt) : "", shirtCap,
                shirtUuid != null && GarmentItem.getConditionPercent(shirt) <= 0, shirtItems,
                pantsUuid, pantsUuid != null ? GarmentItem.getDesignName(pants) : "", pantsCap,
                pantsUuid != null && GarmentItem.getConditionPercent(pants) <= 0, pantsItems
        );
        player.playSound(player.getLocation(), Sound.ITEM_BUNDLE_DROP_CONTENTS, 0.7f, 1.15f);
        player.openInventory(gui.getInventory());
    }

    public static boolean isBlockedForPockets(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return false;
        if (GarmentItem.isGarment(stack) || GarmentItem.isMasterPattern(stack)) return true;

        Material m = stack.getType();
        if (Tag.SHULKER_BOXES.isTagged(m) || m.name().endsWith("SHULKER_BOX") || m.name().endsWith("BUNDLE")) {
            return true;
        }

        String nexoId = NexoHook.getNexoId(stack);
        if (nexoId != null) {
            String lower = nexoId.toLowerCase(Locale.ROOT);
            if (lower.contains("backpack") || lower.contains("pouch") || lower.contains("satchel")) {
                return true;
            }
        }
        return false;
    }

    private void flushAndReleasePockets(Player player, PocketsGui pGui) {
        try {
            if (pGui.getShirtUuid() != null && pGui.getShirtCapacity() > 0) {
                ItemStack[] extracted = pGui.extractItemsFor(pGui.getShirtUuid(), pGui.getShirtCapacity());
                CitySwag.getDatabaseManager().savePocketItems(pGui.getShirtUuid(), extracted);
                ItemStack wornShirt = player.getInventory().getChestplate();
                if (GarmentItem.isGarment(wornShirt)
                        && pGui.getShirtUuid().equals(GarmentItem.getGarmentUuid(wornShirt))) {
                    GarmentItem.refreshLore(wornShirt, infusions);
                }
            }
            if (pGui.getPantsUuid() != null && pGui.getPantsCapacity() > 0) {
                ItemStack[] extracted = pGui.extractItemsFor(pGui.getPantsUuid(), pGui.getPantsCapacity());
                CitySwag.getDatabaseManager().savePocketItems(pGui.getPantsUuid(), extracted);
                ItemStack wornPants = player.getInventory().getLeggings();
                if (GarmentItem.isGarment(wornPants)
                        && pGui.getPantsUuid().equals(GarmentItem.getGarmentUuid(wornPants))) {
                    GarmentItem.refreshLore(wornPants, infusions);
                }
            }
        } finally {
            activeOpenPocketUuids.removeAll(pGui.openGarmentUuids());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPocketClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PocketsGui pGui)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Inventory top = event.getView().getTopInventory();
        int raw = event.getRawSlot();

        if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR && isBlockedForPockets(event.getCursor())) {
            event.setCancelled(true);
            return;
        }

        if (raw >= 0 && raw < top.getSize()) {
            if (pGui.isCloseButton(raw)) {
                event.setCancelled(true);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
                player.closeInventory();
                return;
            }
            if (!pGui.isPocketSlot(raw)) {
                event.setCancelled(true);
                return;
            }

            // Determine incoming stack being placed into this pocket slot
            ItemStack incoming = switch (event.getClick()) {
                case NUMBER_KEY -> event.getHotbarButton() >= 0
                        ? player.getInventory().getItem(event.getHotbarButton()) : null;
                case SWAP_OFFHAND -> player.getInventory().getItemInOffHand();
                default -> event.getCursor();
            };

            if (incoming != null && !incoming.getType().isAir()) {
                if (isBlockedForPockets(incoming)) {
                    event.setCancelled(true);
                    Text.send(player, "pocket-item-blocked");
                    return;
                }
                if (pGui.isFrayedSlot(raw)) {
                    event.setCancelled(true);
                    Text.send(player, "pocket-garment-frayed");
                }
            }
            return;
        }

        // Bottom player inventory shift-click -> route strictly into unlocked, non-frayed pocket slots
        if (raw >= top.getSize() && event.isShiftClick()) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            if (isBlockedForPockets(clicked)) {
                Text.send(player, "pocket-item-blocked");
                return;
            }

            List<Integer> targetSlots = pGui.nonFrayedPocketSlots();
            if (targetSlots.isEmpty()) {
                Text.send(player, "pocket-garment-frayed");
                return;
            }

            int remaining = clicked.getAmount();
            int maxStack = clicked.getMaxStackSize();

            // First merge into partial matching stacks
            for (int slot : targetSlots) {
                if (remaining <= 0) break;
                ItemStack cur = top.getItem(slot);
                if (cur != null && cur.isSimilar(clicked) && cur.getAmount() < maxStack) {
                    int add = Math.min(remaining, maxStack - cur.getAmount());
                    cur.setAmount(cur.getAmount() + add);
                    remaining -= add;
                }
            }
            // Then fill empty pocket slots
            for (int slot : targetSlots) {
                if (remaining <= 0) break;
                ItemStack cur = top.getItem(slot);
                if (cur == null || cur.getType().isAir()) {
                    ItemStack copy = clicked.clone();
                    int put = Math.min(remaining, maxStack);
                    copy.setAmount(put);
                    top.setItem(slot, copy);
                    remaining -= put;
                }
            }

            if (remaining <= 0) {
                event.setCurrentItem(null);
            } else {
                clicked.setAmount(remaining);
                event.setCurrentItem(clicked);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPocketDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PocketsGui pGui)) return;
        int topSize = event.getView().getTopInventory().getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                if (!pGui.isPocketSlot(rawSlot) || pGui.isFrayedSlot(rawSlot)
                        || isBlockedForPockets(event.getOldCursor())) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onPocketClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof PocketsGui pGui)) return;
        if (event.getPlayer() instanceof Player player) {
            flushAndReleasePockets(player, pGui);
        } else {
            activeOpenPocketUuids.removeAll(pGui.openGarmentUuids());
        }
    }

    // ---- Thermal Damage Reduction, Non-Destructive Condition Drain & Armor Change ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onThermalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!THERMAL_DAMAGE_CAUSES.contains(event.getCause())) return;
        Double reduction = thermalReductionByPlayer.get(player.getUniqueId());
        if (reduction != null && reduction > 0.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * (1.0 - reduction)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCombatConditionWear(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!WEAR_DAMAGE_CAUSES.contains(event.getCause()) || event.getFinalDamage() < 0.5) return;

        long now = System.currentTimeMillis();
        long prev = lastWearTickMs.getOrDefault(player.getUniqueId(), 0L);
        if (now - prev < 500L) return;
        lastWearTickMs.put(player.getUniqueId(), now);

        ItemStack[] armor = player.getInventory().getArmorContents();
        boolean dirtyArmor = false;
        boolean bandCrossed = false;

        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (!GarmentItem.isGarment(piece)) continue;
            int beforePct = GarmentItem.getConditionPercent(piece);
            if (beforePct <= 0) continue;

            double beforeMult = GarmentItem.getConditionMultiplier(piece);
            int afterPct = GarmentItem.applyConditionWear(piece, 1, infusions);
            double afterMult = GarmentItem.getConditionMultiplier(piece);
            dirtyArmor = true;

            if (Double.compare(beforeMult, afterMult) != 0) {
                bandCrossed = true;
            }
            if (afterPct == 0 && beforePct > 0) {
                Text.send(player, "garment-frayed", "%name%", GarmentItem.getDesignName(piece));
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.55f, 0.85f);
            }
        }

        if (dirtyArmor) {
            player.getInventory().setArmorContents(armor);
        }
        if (bandCrossed) {
            recalculatePlayerAttributes(player);
        }
    }

    @EventHandler
    public void onArmorChange(PlayerArmorChangeEvent event) {
        Player player = event.getPlayer();
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof PocketsGui
                && (event.getSlotType() == PlayerArmorChangeEvent.SlotType.CHEST
                    || event.getSlotType() == PlayerArmorChangeEvent.SlotType.LEGS)) {
            player.closeInventory();
        }
        Bukkit.getScheduler().runTask(plugin, () -> recalculatePlayerAttributes(player));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> recalculatePlayerAttributes(event.getPlayer()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof PocketsGui pGui) {
            flushAndReleasePockets(player, pGui);
        }
        tailorSessions.remove(player.getUniqueId());
        lastWearTickMs.remove(player.getUniqueId());
        stripPlayerAttributes(player);
    }

    // ---- Anti-Tamper Listeners (Cauldrons, Vanilla Dye Crafting, Anvils, Grindstones, Banner Loom) ----

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCauldronWash(CauldronLevelChangeEvent event) {
        if (event.getReason() != CauldronLevelChangeEvent.ChangeReason.ARMOR_WASH) return;
        if (event.getEntity() instanceof Player player) {
            ItemStack main = player.getInventory().getItemInMainHand();
            ItemStack off = player.getInventory().getItemInOffHand();
            if (GarmentItem.isGarment(main) || GarmentItem.isGarment(off)) {
                event.setCancelled(true);
                Text.send(player, "anti-tamper-cauldron");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCauldronInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        if (event.getClickedBlock().getType() != Material.WATER_CAULDRON) return;
        ItemStack hand = event.getItem();
        if (GarmentItem.isGarment(hand)) {
            event.setCancelled(true);
            Text.send(event.getPlayer(), "anti-tamper-cauldron");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCraftTamper(PrepareItemCraftEvent event) {
        for (ItemStack item : event.getInventory().getMatrix()) {
            if (GarmentItem.isGarment(item) || GarmentItem.isMasterPattern(item)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAnvilTamper(PrepareAnvilEvent event) {
        for (ItemStack item : event.getInventory().getContents()) {
            if (GarmentItem.isGarment(item) || GarmentItem.isMasterPattern(item)) {
                event.setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onGrindstoneTamper(PrepareGrindstoneEvent event) {
        for (ItemStack item : event.getInventory().getContents()) {
            if (GarmentItem.isGarment(item) || GarmentItem.isMasterPattern(item)) {
                event.setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVanillaLoomPatternBlock(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() != InventoryType.LOOM) return;
        if (GarmentItem.isMasterPattern(event.getCurrentItem())
                || GarmentItem.isMasterPattern(event.getCursor())) {
            event.setCancelled(true);
        }
    }
}
