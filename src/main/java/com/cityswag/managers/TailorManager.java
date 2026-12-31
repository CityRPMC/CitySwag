package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.api.EffectBridge;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.MarriageMasterHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.jewelry.Gemstone;
import com.cityswag.menus.PocketsGui;
import com.cityswag.tailoring.DyePalette;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.tailoring.Infusion;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Core crafting, equipment, pockets, bags, jewelry, gemstone perks, wedding ring aura,
 * 4-piece / 5-piece Brand Set Wildcard bonus, Condition wear, Steam Repair, and Anti-Tamper manager.
 */
public class TailorManager extends Manager implements Listener {

    public record SetBonusSnapshot(
            double multiplier,
            int clothingMatches,
            int accessoryMatches,
            String brand,
            String collection
    ) {
        public static final SetBonusSnapshot NONE = new SetBonusSnapshot(1.0, 0, 0, null, null);

        public boolean active() {
            return multiplier > 1.0001;
        }

        public int bonusPercent() {
            return (int) Math.round((multiplier - 1.0) * 100.0);
        }
    }

    private static final List<Garment> PICKPOCKETABLE_JEWELRY_SLOTS = List.of(
            Garment.NECK, Garment.FACE, Garment.WRIST, Garment.PIN
    );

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
    @Getter
    private Map<String, Gemstone> gemstones = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<Material, Integer>> dyeRecipeCache = new ConcurrentHashMap<>();
    private final Map<UUID, TailorSession> tailorSessions = new ConcurrentHashMap<>();
    private final Map<UUID, Double> thermalReductionByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Double> outfitCareByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Double> glareShieldByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, EffectBridge.ActiveFit> activeFitsByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastWearTickMs = new ConcurrentHashMap<>();
    private final Set<String> activeOpenPocketUuids = ConcurrentHashMap.newKeySet();
    private final Set<UUID> adjustingBlindness = ConcurrentHashMap.newKeySet();

    private NamespacedKey modArmor;
    private NamespacedKey modSpeed;
    private NamespacedKey modFall;
    private NamespacedKey modBurn;
    private NamespacedKey modWater;
    private NamespacedKey modOxygen;
    private NamespacedKey modLuck;
    private BukkitTask corpSyncTask;
    private BukkitTask weddingComfortTask;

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
        this.modLuck = new NamespacedKey(plugin, "swag_luck");

        reloadConfigs();
        Bukkit.getPluginManager().registerEvents(this, plugin);

        initCityCorpPermissions();
        this.corpSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::syncCityCorpPermissions, 100L, 100L);
        this.weddingComfortTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickWeddingRingComfort, 300L, 300L);

        for (Player online : Bukkit.getOnlinePlayers()) {
            recalculatePlayerAttributes(online);
            if (CitySwag.getRiderRenderer() != null) {
                CitySwag.getRiderRenderer().refreshOwner(online);
            }
        }
    }

    public void reloadConfigs() {
        this.infusions = Infusion.loadAll();
        this.gemstones = Gemstone.loadAll();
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
        if (weddingComfortTask != null) {
            weddingComfortTask.cancel();
            weddingComfortTask = null;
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
        outfitCareByPlayer.clear();
        glareShieldByPlayer.clear();
        activeFitsByPlayer.clear();
        adjustingBlindness.clear();
    }

    public EffectBridge.ActiveFit getActiveFit(UUID playerId) {
        if (playerId == null) return EffectBridge.ActiveFit.EMPTY;
        return activeFitsByPlayer.getOrDefault(playerId, EffectBridge.ActiveFit.EMPTY);
    }

    // ---- Authorization & Master Pattern Checks ----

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

    // ---- Recipe Assembly (Clothing, Custom Jewelry & Wearable Bags) ----

    public int slotFabricCount(Garment slot) {
        if (slot.isBag()) {
            return Configuration.getJewelry() != null
                    ? Math.max(1, Configuration.getJewelry().getInt("bags.fabric-count", 5)) : 5;
        }
        return Math.max(1, Configuration.getTailoring().getInt("slot-scaling." + slot.name() + ".fabric", 4));
    }

    public int slotThreadCount(Garment slot) {
        if (slot.isBag()) {
            return Configuration.getJewelry() != null
                    ? Math.max(1, Configuration.getJewelry().getInt("bags.thread-count", 3)) : 3;
        }
        return Math.max(1, Configuration.getTailoring().getInt("slot-scaling." + slot.name() + ".thread", 2));
    }

    public int slotDyeCount(Garment slot) {
        if (slot.isBag()) {
            return Configuration.getJewelry() != null
                    ? Math.max(1, Configuration.getJewelry().getInt("bags.dye-count", 4)) : 4;
        }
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

    public List<NexoHook.IngredientSpec> metalTierIngredients(QualityTier tier) {
        if (Configuration.getJewelry() == null) {
            return List.of(new NexoHook.IngredientSpec(Material.GOLD_INGOT, null, 3));
        }
        List<String> raw = Configuration.getJewelry().getStringList("metal-tiers." + tier.name() + ".ingredients");
        List<NexoHook.IngredientSpec> parsed = NexoHook.parseList(raw);
        if (parsed.isEmpty()) {
            return List.of(new NexoHook.IngredientSpec(Material.GOLD_INGOT, null, 3));
        }
        return parsed;
    }

    public double sessionCraftFee(TailorSession session) {
        Garment slot = session.getDesign().getType();
        if (slot.isJewelry() && Configuration.getJewelry() != null) {
            return Math.max(0.0, Configuration.getJewelry().getDouble(
                    "metal-tiers." + session.getTier().name() + ".fee", 0.0));
        }
        return session.getTier().fee();
    }

    public List<NexoHook.IngredientSpec> computeTailorIngredients(TailorSession session) {
        Design design = session.getDesign();
        Garment slot = design.getType();
        QualityTier tier = session.getTier();
        List<NexoHook.IngredientSpec> raw = new ArrayList<>();

        if (slot.isJewelry()) {
            raw.addAll(metalTierIngredients(tier));
            String gemId = session.getSelectedGemstoneId();
            if (gemId != null) {
                Gemstone gem = gemstones.get(gemId.toLowerCase(Locale.ROOT));
                if (gem != null && gem.supports(slot)) {
                    raw.addAll(gem.getIngredients());
                }
            }
            if (session.isWeddingRingMode() && Configuration.getJewelry() != null) {
                raw.addAll(NexoHook.parseList(
                        Configuration.getJewelry().getStringList("wedding-rings.extra-ingredients")));
            }
            return NexoHook.mergeSpecs(raw);
        }

        // Clothing OR Wearable Bag
        raw.add(selectedFabricSpec(design, tier, session.getFabricOptionIndex()));

        String threadRaw = Configuration.getTailoring().getString("thread-item", "STRING");
        NexoHook.IngredientSpec threadSpec = NexoHook.IngredientSpec.parse(threadRaw, slotThreadCount(slot));
        if (threadSpec != null) {
            raw.add(threadSpec.withAmount(slotThreadCount(slot)));
        }

        for (Map.Entry<Material, Integer> e : getProportionalDyes(design).entrySet()) {
            raw.add(new NexoHook.IngredientSpec(e.getKey(), null, e.getValue()));
        }

        if (slot.isBag() && Configuration.getJewelry() != null) {
            raw.addAll(NexoHook.parseList(
                    Configuration.getJewelry().getStringList("bags.clasp-by-tier." + tier.name())));
        }

        raw.addAll(tier.extraIngredients());

        if (slot.isClothing()) {
            for (String infId : session.getSelectedInfusions()) {
                Infusion inf = infusions.get(infId);
                if (inf != null && inf.supports(slot)) {
                    raw.addAll(inf.getIngredients());
                }
            }
        }
        return NexoHook.mergeSpecs(raw);
    }

    public List<Infusion> getCompatibleInfusions(Garment slot) {
        if (slot == null || !slot.isClothing()) return List.of();
        List<Infusion> list = new ArrayList<>();
        for (Infusion inf : infusions.values()) {
            if (inf.supports(slot)) list.add(inf);
        }
        return list;
    }

    public List<Gemstone> getCompatibleGemstones(Garment slot) {
        if (slot == null || !slot.isJewelry()) return List.of();
        List<Gemstone> list = new ArrayList<>();
        for (Gemstone gem : gemstones.values()) {
            if (gem.supports(slot)) list.add(gem);
        }
        return list;
    }

    public int getMaxInfusionsPerGarment() {
        return Math.clamp(Configuration.getInfusions().getInt("max-infusions-per-garment", 2), 1, 4);
    }

    // ---- 1-Click Crafting (Clothes, Jewelry, Matched Wedding Ring Pairs & Wearable Bags) ----

    public boolean tailorGarment(Player player, TailorSession session) {
        Design design = session.getDesign();
        if (design.isRemoved()) return false;
        boolean weddingMode = session.isWeddingRingMode();
        int copiesToMint = weddingMode ? 2 : 1;

        if (design.isSoldOut()
                || (design.isLimitedEdition() && design.getMintedCount() + copiesToMint > design.getMaxEditions())) {
            Text.send(player, "sold-out", "%name%", design.getName());
            return false;
        }

        int emptySlots = countEmptyStorageSlots(player.getInventory());
        if (emptySlots < copiesToMint) {
            Text.send(player, "inventory-full");
            return false;
        }

        if (weddingMode) {
            boolean requireMM = Configuration.getJewelry() == null
                    || Configuration.getJewelry().getBoolean("wedding-rings.require-marriage-master-when-installed", true);
            if (requireMM && MarriageMasterHook.isAvailable()
                    && !MarriageMasterHook.areMarried(session.getWeddingPartnerAUuid(), session.getWeddingPartnerBUuid())) {
                Text.send(player, "wedding-not-married");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                return false;
            }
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

        double fee = sessionCraftFee(session);
        if (fee > 0 && !chargePlayerOrCorp(player, design, directAuth, fee)) {
            return false;
        }

        if (!NexoHook.consume(player, required)) {
            return false;
        }

        if (!directAuth && patternSlot >= 0) {
            ItemStack[] storage = player.getInventory().getStorageContents();
            ItemStack pat = storage[patternSlot];
            int rem = GarmentItem.consumePatternUse(pat, design);
            if (rem <= 0) {
                storage[patternSlot] = null;
            }
            player.getInventory().setStorageContents(storage);
        }

        List<String> validInfusions = design.getType().isClothing()
                ? session.getSelectedInfusions().stream()
                    .filter(id -> infusions.containsKey(id) && infusions.get(id).supports(design.getType()))
                    .limit(getMaxInfusionsPerGarment())
                    .toList()
                : List.of();

        String validGem = null;
        if (design.getType().isJewelry() && session.getSelectedGemstoneId() != null) {
            Gemstone g = gemstones.get(session.getSelectedGemstoneId().toLowerCase(Locale.ROOT));
            if (g != null && g.supports(design.getType())) {
                validGem = g.getId();
            }
        }
        String engraving = design.getType().isJewelry() && session.hasEngraving()
                ? session.getEngravingText().trim() : null;
        String coupleLabel = weddingMode
                ? (session.getWeddingPartnerAName() + " & " + session.getWeddingPartnerBName())
                : null;

        int firstEdition = 0;
        for (int c = 0; c < copiesToMint; c++) {
            CitySwag.getDatabaseManager().incrementMintedCount(design);
            int editionNumber = design.getMintedCount();
            if (c == 0) firstEdition = editionNumber;

            ItemStack crafted = GarmentItem.createGarment(
                    design, player.getName(), player.getUniqueId(),
                    editionNumber, session.getTier(), validInfusions, infusions,
                    validGem, engraving,
                    weddingMode ? session.getWeddingPartnerAUuid() : null,
                    weddingMode ? session.getWeddingPartnerBUuid() : null,
                    coupleLabel
            );
            player.getInventory().addItem(crafted);
        }

        if (!design.isSyncedToNexo() && CitySwag.getTempPackServer() != null) {
            CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(player);
        }

        String tierLabel = design.getType().isJewelry()
                ? GarmentItem.metalTierLabel(session.getTier())
                : session.getTier().displayName();
        String edLabel = weddingMode
                ? "Matched Pair"
                : (design.isLimitedEdition()
                    ? ("#" + firstEdition + "/" + design.getMaxEditions())
                    : ("#" + firstEdition));
        player.playSound(player.getLocation(),
                design.getType().isJewelry() ? Sound.BLOCK_AMETHYST_BLOCK_CHIME : Sound.UI_LOOM_TAKE_RESULT,
                0.85f, 1.15f);
        Text.send(player, "tailored",
                "%name%", design.getName(),
                "%tier%", tierLabel,
                "%edition%", edLabel);
        return true;
    }

    private static int countEmptyStorageSlots(PlayerInventory inv) {
        int empty = 0;
        for (ItemStack st : inv.getStorageContents()) {
            if (st == null || st.getType().isAir()) empty++;
        }
        return empty;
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
        if (!GarmentItem.isGarment(targetGarment) || !GarmentItem.isClothingItem(targetGarment) || infusion == null) {
            return false;
        }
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
        return GarmentItem.getSlotType(stack);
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

    // ---- Phase 6: Equipping, Unequipping & 3D Visibility Toggling for Jewelry & Bags ----

    public boolean equipAccessoryFromStorage(Player player, int storageSlot) {
        if (isRestrictedByPolice(player)) {
            Text.send(player, "pockets-cuffed");
            return false;
        }
        ItemStack[] storage = player.getInventory().getStorageContents();
        if (storageSlot < 0 || storageSlot >= storage.length) return false;
        ItemStack clicked = storage[storageSlot];
        if (!GarmentItem.isAccessoryItem(clicked)) return false;

        Garment slot = GarmentItem.getSlotType(clicked);
        if (slot == null || !slot.isAccessory()) return false;

        closeOpenPocketsIfAny(player);
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        ItemStack existing = loadout.get(slot);

        if (slot == Garment.BACK && hasNonEmptyPockets(existing)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "bag-unequip-blocked");
            return false;
        }

        ItemStack oneToEquip = clicked.clone();
        oneToEquip.setAmount(1);

        if (clicked.getAmount() > 1) {
            if (existing != null && player.getInventory().firstEmpty() == -1) {
                Text.send(player, "inventory-full");
                return false;
            }
            clicked.setAmount(clicked.getAmount() - 1);
            storage[storageSlot] = clicked;
            player.getInventory().setStorageContents(storage);
            if (existing != null) {
                player.getInventory().addItem(existing);
            }
        } else {
            storage[storageSlot] = existing;
            player.getInventory().setStorageContents(storage);
        }

        loadout.set(slot, oneToEquip);
        CitySwag.getDatabaseManager().saveAccessoryLoadout(loadout);

        Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(oneToEquip));
        if (d != null && !d.isSyncedToNexo() && CitySwag.getTempPackServer() != null) {
            CitySwag.getTempPackServer().ensurePlayerHasUnsyncedPack(player);
        }

        recalculatePlayerAttributes(player);
        if (CitySwag.getRiderRenderer() != null) {
            CitySwag.getRiderRenderer().refreshOwner(player);
        }
        player.playSound(player.getLocation(),
                slot.isBag() ? Sound.ITEM_ARMOR_EQUIP_LEATHER : Sound.ITEM_ARMOR_EQUIP_GOLD, 0.85f, 1.2f);
        return true;
    }

    public boolean unequipAccessoryToPlayer(Player player, Garment slot) {
        if (slot == null || !slot.isAccessory()) return false;
        if (isRestrictedByPolice(player)) {
            Text.send(player, "pockets-cuffed");
            return false;
        }
        closeOpenPocketsIfAny(player);
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        ItemStack existing = loadout.get(slot);
        if (existing == null) return false;

        if (slot == Garment.BACK && hasNonEmptyPockets(existing)) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "bag-unequip-blocked");
            return false;
        }
        if (player.getInventory().firstEmpty() == -1) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "inventory-full");
            return false;
        }

        loadout.set(slot, null);
        CitySwag.getDatabaseManager().saveAccessoryLoadout(loadout);
        player.getInventory().addItem(existing);

        recalculatePlayerAttributes(player);
        if (CitySwag.getRiderRenderer() != null) {
            CitySwag.getRiderRenderer().refreshOwner(player);
        }
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 0.95f);
        return true;
    }

    public boolean toggleAccessory3dVisible(Player player, Garment slot) {
        if (slot == null || !slot.supports3dRider) return false;
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        int maxVis = CitySwag.getRiderRenderer() != null ? CitySwag.getRiderRenderer().getMaxVisiblePerPlayer() : 3;
        boolean nowVis = loadout.toggleVisible3d(slot, maxVis);
        CitySwag.getDatabaseManager().saveAccessoryLoadout(loadout);
        if (CitySwag.getRiderRenderer() != null) {
            CitySwag.getRiderRenderer().refreshOwner(player);
        }
        return nowVis;
    }

    public ItemStack snatchRandomEquippedJewelry(Player victim) {
        if (victim == null) return null;
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().peekAccessoryLoadout(victim.getUniqueId());
        if (loadout == null || loadout.isEmpty()) return null;

        List<Garment> candidates = new ArrayList<>();
        for (Garment slot : PICKPOCKETABLE_JEWELRY_SLOTS) {
            ItemStack item = loadout.get(slot);
            if (GarmentItem.isGarment(item) && !GarmentItem.isWeddingRing(item)) {
                candidates.add(slot);
            }
        }
        if (candidates.isEmpty()) return null;

        Garment chosen = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        ItemStack stolen = loadout.get(chosen);
        loadout.set(chosen, null);
        CitySwag.getDatabaseManager().saveAccessoryLoadout(loadout);
        recalculatePlayerAttributes(victim);
        if (CitySwag.getRiderRenderer() != null) {
            CitySwag.getRiderRenderer().refreshOwner(victim);
        }
        return stolen;
    }

    // ---- Brand Set Wildcard & +10% / +15% Collection Bonus ----

    public static SetBonusSnapshot evaluateSetBonus(
            List<ItemStack> activeClothing,
            List<ItemStack> activeAccessories,
            boolean wildcardEnabled,
            int requiredPieces,
            double fourPieceMult,
            double fivePieceMult
    ) {
        record KeyPair(String brandKey, String collKey, String displayBrand, String displayColl) {}
        Map<String, KeyPair> labels = new LinkedHashMap<>();
        Map<String, Integer> clothCounts = new LinkedHashMap<>();
        Map<String, Integer> accCounts = new LinkedHashMap<>();

        if (activeClothing != null) {
            for (ItemStack c : activeClothing) {
                if (!GarmentItem.isGarment(c) || GarmentItem.getConditionPercent(c) <= 0) continue;
                String b = GarmentItem.getBrandName(c);
                String col = GarmentItem.getCollection(c);
                String k = b.toLowerCase(Locale.ROOT) + "\0" + col.toLowerCase(Locale.ROOT);
                labels.putIfAbsent(k, new KeyPair(b.toLowerCase(Locale.ROOT), col.toLowerCase(Locale.ROOT), b, col));
                clothCounts.merge(k, 1, Integer::sum);
            }
        }
        if (activeAccessories != null) {
            for (ItemStack a : activeAccessories) {
                if (!GarmentItem.isGarment(a) || GarmentItem.getConditionPercent(a) <= 0) continue;
                String b = GarmentItem.getBrandName(a);
                String col = GarmentItem.getCollection(a);
                String k = b.toLowerCase(Locale.ROOT) + "\0" + col.toLowerCase(Locale.ROOT);
                labels.putIfAbsent(k, new KeyPair(b.toLowerCase(Locale.ROOT), col.toLowerCase(Locale.ROOT), b, col));
                accCounts.merge(k, 1, Integer::sum);
            }
        }

        SetBonusSnapshot best = SetBonusSnapshot.NONE;
        for (Map.Entry<String, KeyPair> e : labels.entrySet()) {
            String k = e.getKey();
            int cCnt = clothCounts.getOrDefault(k, 0);
            int aCnt = accCounts.getOrDefault(k, 0);
            double mult = 1.0;
            if (cCnt >= requiredPieces && aCnt >= 1) {
                mult = fivePieceMult;
            } else if (cCnt >= requiredPieces) {
                mult = fourPieceMult;
            } else if (wildcardEnabled && cCnt >= Math.max(1, requiredPieces - 1) && (cCnt + aCnt) >= requiredPieces) {
                // At least 3 matching clothes + 1 matching jewelry wildcard = 4-piece +10% bonus
                mult = fourPieceMult;
            }
            if (mult > best.multiplier()) {
                best = new SetBonusSnapshot(mult, cCnt, aCnt, e.getValue().displayBrand(), e.getValue().displayColl());
            }
        }
        return best;
    }

    public SetBonusSnapshot getSetBonusSnapshot(Player player) {
        if (player == null || !Configuration.getInfusions().getBoolean("collection-synergy.enabled", true)) {
            return SetBonusSnapshot.NONE;
        }
        int req = Configuration.getInfusions().getInt("collection-synergy.required-pieces", 4);
        double fourMult = Configuration.getInfusions().getDouble("collection-synergy.bonus-multiplier", 1.10);
        boolean wildcard = Configuration.getJewelry() == null
                || Configuration.getJewelry().getBoolean("brand-set-bonus.jewelry-acts-as-wildcard", true);
        double fiveMult = Configuration.getJewelry() != null
                ? Configuration.getJewelry().getDouble("brand-set-bonus.five-piece-multiplier", 1.15) : 1.15;

        List<ItemStack> clothes = Arrays.asList(player.getInventory().getArmorContents());
        AccessoryLoadout loadout = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        List<ItemStack> accs = new ArrayList<>();
        if (loadout != null) {
            for (Garment s : AccessoryLoadout.SLOTS) {
                ItemStack it = loadout.get(s);
                if (it != null) accs.add(it);
            }
        }
        return evaluateSetBonus(clothes, accs, wildcard, req, fourMult, fiveMult);
    }

    public boolean hasCollectionSynergy(Player player) {
        return getSetBonusSnapshot(player).active();
    }

    // ---- Worn Infusion & Gemstone Attributes ----

    public void recalculatePlayerAttributes(Player player) {
        if (player == null || !player.isOnline()) return;

        SetBonusSnapshot setBonus = getSetBonusSnapshot(player);
        double synergyMult = setBonus.multiplier();

        double bonusArmor = 0.0;
        double hatArmor = 0.0;
        double bonusSpeed = 0.0;
        double fallRed = 0.0;
        double thermalRed = 0.0;
        double hydroEff = 0.0;
        double maskRed = 0.0;

        double bonusLuck = 0.0;
        double outfitCare = 0.0;
        double steadyHands = 0.0;
        double watchPrecision = 0.0;
        double glareShield = 0.0;

        PlayerInventory inv = player.getInventory();
        ItemStack chest = inv.getChestplate();
        boolean hasChestGarment = GarmentItem.isGarment(chest);
        ItemStack[] armor = inv.getArmorContents();

        for (int slotIdx = 0; slotIdx < armor.length; slotIdx++) {
            ItemStack piece = armor[slotIdx];
            if (!GarmentItem.isGarment(piece)) continue;
            double condMult = GarmentItem.getConditionMultiplier(piece);
            if (condMult <= 0.0) continue;

            boolean isHelmetSlot = (slotIdx == 3);
            QualityTier tier = GarmentItem.getQualityTier(piece);
            for (String infId : GarmentItem.getInfusionIds(piece)) {
                Infusion inf = infusions.get(infId);
                if (inf == null || inf.getType() == Infusion.EffectType.POCKETS) continue;
                double val = inf.effectValue(tier) * condMult * synergyMult;
                switch (inf.getType()) {
                    case ARMOR -> {
                        bonusArmor += val;
                        if (isHelmetSlot) hatArmor += val;
                    }
                    case SPEED -> bonusSpeed += val;
                    case FALL_REDUCTION -> fallRed += val;
                    case THERMAL_REDUCTION -> thermalRed += val;
                    case HYDRO -> hydroEff += val;
                    case MASK_FILTER -> maskRed += val;
                    default -> {}
                }
            }
        }

        AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        if (acc != null) {
            for (Garment slot : AccessoryLoadout.SLOTS) {
                ItemStack piece = acc.get(slot);
                if (!GarmentItem.isJewelryItem(piece)) continue;
                String gemId = GarmentItem.getGemstoneId(piece);
                if (gemId == null) continue;
                Gemstone gem = gemstones.get(gemId);
                if (gem == null) continue;
                QualityTier tier = GarmentItem.getQualityTier(piece);
                double val = gem.effectValue(tier) * synergyMult;
                switch (gem.getType()) {
                    case LUCK -> bonusLuck += val;
                    case OUTFIT_CARE -> outfitCare += val;
                    case STEADY_HANDS -> steadyHands += val;
                    case WATCH_PRECISION -> watchPrecision += val;
                    case GLARE_SHIELD -> glareShield += val;
                }
            }
        }

        fallRed = Math.min(0.75, fallRed);
        thermalRed = Math.min(0.75, thermalRed);
        hydroEff = Math.min(1.0, hydroEff);
        maskRed = Math.min(0.80, maskRed);
        outfitCare = Math.min(0.75, outfitCare);
        steadyHands = Math.min(0.35, steadyHands);
        watchPrecision = Math.min(0.25, watchPrecision);
        glareShield = Math.min(0.65, glareShield);

        if (thermalRed > 0.0) thermalReductionByPlayer.put(player.getUniqueId(), thermalRed);
        else thermalReductionByPlayer.remove(player.getUniqueId());

        if (outfitCare > 0.0) outfitCareByPlayer.put(player.getUniqueId(), outfitCare);
        else outfitCareByPlayer.remove(player.getUniqueId());

        if (glareShield > 0.0) glareShieldByPlayer.put(player.getUniqueId(), glareShield);
        else glareShieldByPlayer.remove(player.getUniqueId());

        EffectBridge.ActiveFit fit = new EffectBridge.ActiveFit(
                Math.min(0.30, bonusArmor * 0.04),
                Math.min(0.30, bonusArmor * 0.03 + fallRed * 0.25),
                Math.min(0.20, hatArmor * 0.08),
                maskRed >= 0.40,
                Math.min(0.65, fallRed * 1.15),
                Math.min(0.60, bonusArmor * 0.12),
                maskRed,
                hasChestGarment,
                steadyHands,
                watchPrecision,
                glareShield
        );
        activeFitsByPlayer.put(player.getUniqueId(), fit);

        applyModifier(player, Attribute.ARMOR, modArmor, bonusArmor, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.MOVEMENT_SPEED, modSpeed, bonusSpeed, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        applyModifier(player, Attribute.FALL_DAMAGE_MULTIPLIER, modFall, -fallRed, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.BURNING_TIME, modBurn, -thermalRed, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.WATER_MOVEMENT_EFFICIENCY, modWater, hydroEff, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.OXYGEN_BONUS, modOxygen, hydroEff * 3.0, AttributeModifier.Operation.ADD_NUMBER);
        applyModifier(player, Attribute.LUCK, modLuck, bonusLuck, AttributeModifier.Operation.ADD_NUMBER);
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
        outfitCareByPlayer.remove(player.getUniqueId());
        glareShieldByPlayer.remove(player.getUniqueId());
        activeFitsByPlayer.remove(player.getUniqueId());
        removeMod(player, Attribute.ARMOR, modArmor);
        removeMod(player, Attribute.MOVEMENT_SPEED, modSpeed);
        removeMod(player, Attribute.FALL_DAMAGE_MULTIPLIER, modFall);
        removeMod(player, Attribute.BURNING_TIME, modBurn);
        removeMod(player, Attribute.WATER_MOVEMENT_EFFICIENCY, modWater);
        removeMod(player, Attribute.OXYGEN_BONUS, modOxygen);
        removeMod(player, Attribute.LUCK, modLuck);
    }

    private static void removeMod(Player player, Attribute attr, NamespacedKey key) {
        if (key == null) return;
        AttributeInstance inst = player.getAttribute(attr);
        if (inst != null && inst.getModifier(key) != null) {
            inst.removeModifier(key);
        }
    }

    // ---- Matched Wedding Ring Aura (Partner Comfort & Zero Wear within 20m) ----

    public boolean isSpouseNearbyWithMatchedRing(Player player) {
        if (player == null || !player.isOnline()) return false;
        AccessoryLoadout myAcc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        if (myAcc == null) return false;
        ItemStack myRing = myAcc.get(Garment.FINGER);
        UUID spouseUuid = GarmentItem.getWeddingSpouseFor(myRing, player.getUniqueId());
        if (spouseUuid == null) return false;

        Player spouse = Bukkit.getPlayer(spouseUuid);
        if (spouse == null || !spouse.isOnline() || !spouse.getWorld().equals(player.getWorld())) return false;

        double radius = Configuration.getJewelry() != null
                ? Configuration.getJewelry().getDouble("wedding-rings.partner-radius", 20.0) : 20.0;
        if (spouse.getLocation().distanceSquared(player.getLocation()) > radius * radius) return false;

        AccessoryLoadout spouseAcc = CitySwag.getDatabaseManager().peekAccessoryLoadout(spouseUuid);
        if (spouseAcc == null) return false;
        ItemStack spouseRing = spouseAcc.get(Garment.FINGER);
        return player.getUniqueId().equals(GarmentItem.getWeddingSpouseFor(spouseRing, spouseUuid));
    }

    private void tickWeddingRingComfort() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!isSpouseNearbyWithMatchedRing(player)) continue;
            if (CitySwag.getClosetManager() != null && CitySwag.getClosetManager().isInCombatCooldown(player)) continue;

            ItemStack[] armor = player.getInventory().getArmorContents();
            boolean restoredAny = false;
            for (ItemStack piece : armor) {
                if (!GarmentItem.isGarment(piece)) continue;
                int hits = GarmentItem.getConditionHits(piece);
                if (hits <= 0) continue;
                int beforePct = GarmentItem.getConditionPercent(piece);
                var meta = piece.getItemMeta();
                meta.getPersistentDataContainer().set(
                        new NamespacedKey(plugin, "condition_hits"),
                        org.bukkit.persistence.PersistentDataType.INTEGER,
                        Math.max(0, hits - 1)
                );
                piece.setItemMeta(meta);
                if (GarmentItem.getConditionPercent(piece) != beforePct) {
                    GarmentItem.refreshLore(piece, infusions);
                }
                restoredAny = true;
            }
            if (restoredAny) {
                player.getInventory().setArmorContents(armor);
            }
        }
    }

    public static String formatWorldClock(World world) {
        long ticks = world != null ? world.getTime() : 0L;
        int totalMinutes = (int) (((ticks + 6000L) % 24000L) * 60L / 1000L);
        int h24 = (totalMinutes / 60) % 24;
        int min = totalMinutes % 60;
        String ampm = h24 >= 12 ? "PM" : "AM";
        int h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        return String.format("%d:%02d %s", h12, min, ampm);
    }

    // ---- Worn Cargo Pockets & Wearable Bags (/swag pockets & /swag bag) ----

    public boolean hasNonEmptyPockets(ItemStack stack) {
        if (!GarmentItem.isGarment(stack)) return false;
        String gUuid = GarmentItem.getGarmentUuid(stack);
        if (gUuid == null || gUuid.isBlank()) return false;
        return activeOpenPocketUuids.contains(gUuid)
                || CitySwag.getDatabaseManager().getPocketItemCount(gUuid) > 0;
    }

    public void closeOpenPocketsIfAny(Player player) {
        if (player == null) return;
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof PocketsGui pGui) {
            flushAndReleasePockets(player, pGui);
            player.closeInventory();
        }
    }

    public boolean isRestrictedByPolice(Player player) {
        if (player.hasMetadata("friskConceal") || player.hasMetadata("friskInventoryLocked")) {
            return true;
        }
        Plugin police = Bukkit.getPluginManager().getPlugin("CityPolice");
        if (police != null && police.isEnabled()) {
            try {
                Object cuffed = police.getClass().getMethod("isCuffed", Player.class).invoke(police, player);
                if (Boolean.TRUE.equals(cuffed)) return true;
                Object frisking = police.getClass().getMethod("isFrisking", Player.class).invoke(police, player);
                if (Boolean.TRUE.equals(frisking)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public void openWornPockets(Player player) {
        if (isRestrictedByPolice(player)) {
            Text.send(player, "pockets-cuffed");
            return;
        }
        ItemStack shirt = player.getInventory().getChestplate();
        ItemStack pants = player.getInventory().getLeggings();
        AccessoryLoadout acc = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        ItemStack bag = acc.get(Garment.BACK);

        int shirtCap = GarmentItem.getPocketCapacity(shirt, infusions);
        int pantsCap = GarmentItem.getPocketCapacity(pants, infusions);
        int bagCap = GarmentItem.isBagItem(bag) ? GarmentItem.getPocketCapacity(bag, infusions) : 0;

        if (shirtCap <= 0 && pantsCap <= 0 && bagCap <= 0) {
            Text.send(player, "no-cargo-pockets");
            return;
        }

        String shirtUuid = shirtCap > 0 ? GarmentItem.ensureGarmentUuid(shirt) : null;
        String pantsUuid = pantsCap > 0 ? GarmentItem.ensureGarmentUuid(pants) : null;
        String bagUuid = null;
        if (bagCap > 0) {
            bagUuid = GarmentItem.ensureGarmentUuid(bag);
            acc.set(Garment.BACK, bag);
            CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
        }

        Set<String> candidateUuids = new HashSet<>();
        for (String u : Arrays.asList(shirtUuid, pantsUuid, bagUuid)) {
            if (u == null) continue;
            if (!candidateUuids.add(u) || activeOpenPocketUuids.contains(u)) {
                Text.send(player, "pockets-busy");
                return;
            }
        }

        activeOpenPocketUuids.addAll(candidateUuids);

        ItemStack[] shirtItems = shirtUuid != null
                ? CitySwag.getDatabaseManager().loadPocketItems(shirtUuid, shirtCap) : null;
        ItemStack[] pantsItems = pantsUuid != null
                ? CitySwag.getDatabaseManager().loadPocketItems(pantsUuid, pantsCap) : null;
        ItemStack[] bagItems = bagUuid != null
                ? CitySwag.getDatabaseManager().loadPocketItems(bagUuid, bagCap) : null;

        String title = Configuration.getGuis().getString("pockets.title", "<dark_gray>Pockets & Bag");
        PocketsGui gui = new PocketsGui(
                player, title,
                shirtUuid, shirtUuid != null ? GarmentItem.getDesignName(shirt) : "", shirtCap,
                shirtUuid != null && GarmentItem.getConditionPercent(shirt) <= 0, shirtItems,
                pantsUuid, pantsUuid != null ? GarmentItem.getDesignName(pants) : "", pantsCap,
                pantsUuid != null && GarmentItem.getConditionPercent(pants) <= 0, pantsItems,
                bagUuid, bagUuid != null ? GarmentItem.getDesignName(bag) : "", bagCap,
                bagUuid != null && GarmentItem.getConditionPercent(bag) <= 0, bagItems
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
            if (pGui.getBagUuid() != null && pGui.getBagCapacity() > 0) {
                ItemStack[] extracted = pGui.extractItemsFor(pGui.getBagUuid(), pGui.getBagCapacity());
                CitySwag.getDatabaseManager().savePocketItems(pGui.getBagUuid(), extracted);
                AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
                if (acc != null) {
                    ItemStack wornBag = acc.get(Garment.BACK);
                    if (GarmentItem.isBagItem(wornBag)
                            && pGui.getBagUuid().equals(GarmentItem.getGarmentUuid(wornBag))) {
                        GarmentItem.refreshLore(wornBag, infusions);
                        acc.set(Garment.BACK, wornBag);
                        CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
                    }
                }
            }
        } finally {
            activeOpenPocketUuids.removeAll(pGui.openGarmentUuids());
        }
    }

    public List<ItemStack> extractMatchingFromWornPockets(Player player, Predicate<ItemStack> filter) {
        closeOpenPocketsIfAny(player);
        List<ItemStack> extracted = new ArrayList<>();
        PlayerInventory inv = player.getInventory();
        extractFromSingleGarment(inv.getChestplate(), filter, extracted);
        extractFromSingleGarment(inv.getLeggings(), filter, extracted);

        AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        if (acc != null) {
            ItemStack bag = acc.get(Garment.BACK);
            if (GarmentItem.isBagItem(bag)) {
                int before = extracted.size();
                extractFromSingleGarment(bag, filter, extracted);
                if (extracted.size() != before) {
                    acc.set(Garment.BACK, bag);
                    CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
                }
            }
        }
        return extracted;
    }

    private void extractFromSingleGarment(ItemStack garment, Predicate<ItemStack> filter, List<ItemStack> out) {
        if (!GarmentItem.isGarment(garment)) return;
        String gUuid = GarmentItem.getGarmentUuid(garment);
        if (gUuid == null || gUuid.isBlank()) return;
        int cap = Math.max(18, GarmentItem.getPocketCapacity(garment, infusions));
        ItemStack[] stored = CitySwag.getDatabaseManager().loadPocketItems(gUuid, cap);
        boolean changed = false;
        for (int i = 0; i < stored.length; i++) {
            ItemStack item = stored[i];
            if (item != null && !item.getType().isAir() && filter.test(item)) {
                out.add(item.clone());
                stored[i] = null;
                changed = true;
            }
        }
        if (changed) {
            int remaining = CitySwag.getDatabaseManager().savePocketItems(gUuid, stored);
            if (remaining <= 0) {
                GarmentItem.clearEmptyPocketState(garment, infusions);
            } else {
                GarmentItem.refreshLore(garment, infusions);
            }
        }
    }

    public List<ItemStack> returnItemsToWornPockets(Player player, List<ItemStack> items) {
        closeOpenPocketsIfAny(player);
        List<ItemStack> remaining = new ArrayList<>();
        for (ItemStack it : items) {
            if (it != null && !it.getType().isAir()) {
                remaining.add(it.clone());
            }
        }
        if (remaining.isEmpty()) return List.of();

        PlayerInventory inv = player.getInventory();
        remaining = putIntoSingleGarment(inv.getChestplate(), remaining);
        if (!remaining.isEmpty()) {
            remaining = putIntoSingleGarment(inv.getLeggings(), remaining);
        }
        if (!remaining.isEmpty()) {
            AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
            if (acc != null) {
                ItemStack bag = acc.get(Garment.BACK);
                if (GarmentItem.isBagItem(bag)) {
                    remaining = putIntoSingleGarment(bag, remaining);
                    acc.set(Garment.BACK, bag);
                    CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
                }
            }
        }
        return remaining;
    }

    private List<ItemStack> putIntoSingleGarment(ItemStack garment, List<ItemStack> incoming) {
        if (!GarmentItem.isGarment(garment) || GarmentItem.getConditionPercent(garment) <= 0) {
            return incoming;
        }
        int cap = GarmentItem.getPocketCapacity(garment, infusions);
        if (cap <= 0) return incoming;

        String gUuid = GarmentItem.ensureGarmentUuid(garment);
        ItemStack[] slots = CitySwag.getDatabaseManager().loadPocketItems(gUuid, cap);
        List<ItemStack> leftovers = new ArrayList<>();
        boolean changed = false;

        for (ItemStack stack : incoming) {
            if (stack == null || stack.getType().isAir()) continue;
            if (isBlockedForPockets(stack)) {
                leftovers.add(stack);
                continue;
            }
            int rem = stack.getAmount();
            int maxStack = stack.getMaxStackSize();
            for (int i = 0; i < cap && rem > 0; i++) {
                ItemStack cur = slots[i];
                if (cur != null && cur.isSimilar(stack) && cur.getAmount() < maxStack) {
                    int add = Math.min(rem, maxStack - cur.getAmount());
                    cur.setAmount(cur.getAmount() + add);
                    rem -= add;
                    changed = true;
                }
            }
            for (int i = 0; i < cap && rem > 0; i++) {
                if (slots[i] == null || slots[i].getType().isAir()) {
                    ItemStack copy = stack.clone();
                    int put = Math.min(rem, maxStack);
                    copy.setAmount(put);
                    slots[i] = copy;
                    rem -= put;
                    changed = true;
                }
            }
            if (rem > 0) {
                ItemStack over = stack.clone();
                over.setAmount(rem);
                leftovers.add(over);
            }
        }

        if (changed) {
            CitySwag.getDatabaseManager().savePocketItems(gUuid, slots);
            GarmentItem.refreshLore(garment, infusions);
        }
        return leftovers;
    }

    public List<ItemStack> spillAllPocketItems(ItemStack garment, Set<String> alreadySpilled) {
        if (!GarmentItem.isGarment(garment)) return List.of();
        String gUuid = GarmentItem.getGarmentUuid(garment);
        if (gUuid == null || gUuid.isBlank()) return List.of();
        if (alreadySpilled != null && !alreadySpilled.add(gUuid)) {
            GarmentItem.clearEmptyPocketState(garment, infusions);
            return List.of();
        }
        int cap = Math.max(18, GarmentItem.getPocketCapacity(garment, infusions));
        ItemStack[] stored = CitySwag.getDatabaseManager().loadPocketItems(gUuid, cap);
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack it : stored) {
            if (it != null && !it.getType().isAir()) {
                drops.add(it);
            }
        }
        CitySwag.getDatabaseManager().savePocketItems(gUuid, new ItemStack[0]);
        GarmentItem.clearEmptyPocketState(garment, infusions);
        return drops;
    }

    // ---- Unequip Lock (Non-Empty Cargo Pockets) & Death Drop Spill (keepInventory: false) ----

    private static EquipmentSlot resolveEquippableTargetSlot(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        try {
            Equippable eq = stack.getData(DataComponentTypes.EQUIPPABLE);
            if (eq != null) {
                return eq.slot();
            }
        } catch (Throwable ignored) {}
        String name = stack.getType().name();
        if (name.endsWith("_CHESTPLATE") || stack.getType() == Material.ELYTRA) return EquipmentSlot.CHEST;
        if (name.endsWith("_LEGGINGS")) return EquipmentSlot.LEGS;
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onArmorSlotUnequipClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        boolean isArmorSlot = event.getSlotType() == InventoryType.SlotType.ARMOR
                || (event.getClickedInventory() instanceof PlayerInventory
                    && (event.getSlot() == 37 || event.getSlot() == 38));
        if (!isArmorSlot) return;

        ItemStack current = event.getCurrentItem();
        if (hasNonEmptyPockets(current)) {
            event.setCancelled(true);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "pocket-unequip-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onArmorSlotUnequipDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        for (int rawSlot : event.getRawSlots()) {
            if (event.getView().getSlotType(rawSlot) == InventoryType.SlotType.ARMOR) {
                ItemStack existing = event.getView().getItem(rawSlot);
                if (hasNonEmptyPockets(existing)) {
                    event.setCancelled(true);
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    Text.send(player, "pocket-unequip-blocked");
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorHotSwapInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = event.getItem();
        EquipmentSlot targetSlot = resolveEquippableTargetSlot(hand);
        if (targetSlot != EquipmentSlot.CHEST && targetSlot != EquipmentSlot.LEGS) return;

        Player player = event.getPlayer();
        ItemStack worn = targetSlot == EquipmentSlot.CHEST
                ? player.getInventory().getChestplate()
                : player.getInventory().getLeggings();
        if (hasNonEmptyPockets(worn)) {
            event.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
            event.setCancelled(true);
            player.updateInventory();
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            Text.send(player, "pocket-unequip-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDispenserArmorSwap(BlockDispenseArmorEvent event) {
        if (!(event.getTargetEntity() instanceof Player player)) return;
        EquipmentSlot targetSlot = resolveEquippableTargetSlot(event.getItem());
        if (targetSlot == EquipmentSlot.CHEST && hasNonEmptyPockets(player.getInventory().getChestplate())) {
            event.setCancelled(true);
        } else if (targetSlot == EquipmentSlot.LEGS && hasNonEmptyPockets(player.getInventory().getLeggings())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeathSpillPockets(PlayerDeathEvent event) {
        Player player = event.getEntity();
        closeOpenPocketsIfAny(player);
        if (event.getKeepInventory()) {
            return;
        }
        Set<String> spilledUuids = new HashSet<>();
        List<ItemStack> extraDrops = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) {
            if (GarmentItem.isGarment(drop)) {
                extraDrops.addAll(spillAllPocketItems(drop, spilledUuids));
            }
        }
        ItemStack wornChest = player.getInventory().getChestplate();
        if (GarmentItem.isGarment(wornChest)) {
            extraDrops.addAll(spillAllPocketItems(wornChest, spilledUuids));
        }
        ItemStack wornLegs = player.getInventory().getLeggings();
        if (GarmentItem.isGarment(wornLegs)) {
            extraDrops.addAll(spillAllPocketItems(wornLegs, spilledUuids));
        }

        // Drop equipped Jewelry & Wearable Bags (spilling Bag contents), EXCEPT Matched Wedding Rings
        AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        if (acc != null && !acc.isEmpty()) {
            boolean accChanged = false;
            for (Garment slot : AccessoryLoadout.SLOTS) {
                ItemStack equipped = acc.get(slot);
                if (equipped == null) continue;
                if (slot == Garment.FINGER && GarmentItem.isWeddingRing(equipped)) {
                    continue; // Matched Wedding Rings stay protected on death!
                }
                if (slot == Garment.BACK) {
                    extraDrops.addAll(spillAllPocketItems(equipped, spilledUuids));
                }
                extraDrops.add(equipped);
                acc.set(slot, null);
                accChanged = true;
            }
            if (accChanged) {
                CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
            }
        }

        if (!extraDrops.isEmpty()) {
            event.getDrops().addAll(extraDrops);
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

            for (int slot : targetSlots) {
                if (remaining <= 0) break;
                ItemStack cur = top.getItem(slot);
                if (cur != null && cur.isSimilar(clicked) && cur.getAmount() < maxStack) {
                    int add = Math.min(remaining, maxStack - cur.getAmount());
                    cur.setAmount(cur.getAmount() + add);
                    remaining -= add;
                }
            }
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

    // ---- Tinted Lenses (Glare Shield), Thermal, Projectile & Non-Destructive Condition Drain ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlindnessEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED
                && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) {
            return;
        }
        PotionEffect incoming = event.getNewEffect();
        if (incoming == null || incoming.isInfinite()) return;
        PotionEffectType type = incoming.getType();
        if (!type.equals(PotionEffectType.BLINDNESS) && !type.equals(PotionEffectType.DARKNESS)) return;

        Double reduction = glareShieldByPlayer.get(player.getUniqueId());
        if (reduction == null || reduction <= 0.0 || !adjustingBlindness.add(player.getUniqueId())) return;
        try {
            int scaledDuration = Math.max(10, (int) Math.round(incoming.getDuration() * (1.0 - reduction)));
            if (scaledDuration < incoming.getDuration()) {
                event.setCancelled(true);
                player.addPotionEffect(new PotionEffect(
                        type, scaledDuration, incoming.getAmplifier(),
                        incoming.isAmbient(), incoming.hasParticles(), incoming.hasIcon()
                ));
            }
        } finally {
            adjustingBlindness.remove(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onThermalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!THERMAL_DAMAGE_CAUSES.contains(event.getCause())) return;
        Double reduction = thermalReductionByPlayer.get(player.getUniqueId());
        if (reduction != null && reduction > 0.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * (1.0 - reduction)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileAndBlastDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (Bukkit.getPluginManager().isPluginEnabled("CityArmory")
                || Bukkit.getPluginManager().isPluginEnabled("CityGuns")) {
            return;
        }
        EffectBridge.ActiveFit fit = activeFitsByPlayer.get(player.getUniqueId());
        if (fit == null) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.PROJECTILE && fit.projectileBonus() > 0.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * (1.0 - fit.projectileBonus())));
        } else if ((cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) && fit.impactBonus() > 0.0) {
            event.setDamage(Math.max(0.0, event.getDamage() * (1.0 - fit.impactBonus())));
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

        // Matched Wedding Ring aura grants zero clothing wear while within 20m of your spouse
        if (isSpouseNearbyWithMatchedRing(player)) {
            return;
        }

        // Diamond Setting reduces clothing Condition wear probability
        Double careReduction = outfitCareByPlayer.get(player.getUniqueId());
        if (careReduction != null && careReduction > 0.0
                && ThreadLocalRandom.current().nextDouble() < careReduction) {
            return;
        }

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
        Bukkit.getScheduler().runTask(plugin, () -> {
            recalculatePlayerAttributes(player);
            if (CitySwag.getRiderRenderer() != null && event.getSlotType() == PlayerArmorChangeEvent.SlotType.CHEST) {
                CitySwag.getRiderRenderer().refreshOwner(player);
            }
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            recalculatePlayerAttributes(player);
            if (CitySwag.getRiderRenderer() != null) {
                CitySwag.getRiderRenderer().refreshOwner(player);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (player.getOpenInventory().getTopInventory().getHolder() instanceof PocketsGui pGui) {
            flushAndReleasePockets(player, pGui);
        }
        tailorSessions.remove(player.getUniqueId());
        lastWearTickMs.remove(player.getUniqueId());
        adjustingBlindness.remove(player.getUniqueId());
        stripPlayerAttributes(player);
    }

    // ---- Anti-Tamper Listeners ----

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
