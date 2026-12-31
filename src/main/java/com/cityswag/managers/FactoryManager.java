package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.MinetorioPowerHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.hooks.ProtectionHook;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.tailoring.Infusion;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Phase 4 manager handling horizontal [Input Barrel] - [Loom] - [Output Barrel] automated garment
 * factories, chunk-safe 1-second production ticks, Minetorio Advanced Spare Parts setup & maintenance,
 * and multiblock protection.
 */
public class FactoryManager extends Manager implements Listener {

    private final Map<FactoryLine.BlockKey, FactoryLine> byBlock = new ConcurrentHashMap<>();
    private BukkitTask tickTask;

    public FactoryManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        byBlock.clear();
        for (FactoryLine line : CitySwag.getDatabaseManager().getFactories()) {
            index(line);
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickFactories, 20L, 20L);
    }

    @Override
    public void close() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (FactoryLine line : new HashSet<>(byBlock.values())) {
            CitySwag.getDatabaseManager().saveFactory(line);
        }
        byBlock.clear();
    }

    private void index(FactoryLine line) {
        for (FactoryLine.BlockKey key : line.allBlockKeys()) {
            byBlock.put(key, line);
        }
    }

    private void unindex(FactoryLine line) {
        for (FactoryLine.BlockKey key : line.allBlockKeys()) {
            byBlock.remove(key, line);
        }
    }

    public FactoryLine getFactoryAt(Block block) {
        return block == null ? null : byBlock.get(FactoryLine.BlockKey.of(block));
    }

    /**
     * Checks whether {@code loom} is an unregistered Loom flanked by two free horizontal Barrels
     * (either NORTH+SOUTH or EAST+WEST). Returns the default Input Barrel face, or null if invalid.
     */
    public BlockFace detectUnregisteredLayout(Block loom) {
        if (loom == null || loom.getType() != Material.LOOM || getFactoryAt(loom) != null) {
            return null;
        }
        if (validFreeBarrelPair(loom, BlockFace.NORTH, BlockFace.SOUTH)) {
            return BlockFace.NORTH;
        }
        if (validFreeBarrelPair(loom, BlockFace.WEST, BlockFace.EAST)) {
            return BlockFace.WEST;
        }
        return null;
    }

    private boolean validFreeBarrelPair(Block loom, BlockFace a, BlockFace b) {
        Block ba = loom.getRelative(a);
        Block bb = loom.getRelative(b);
        return ba.getType() == Material.BARREL
                && bb.getType() == Material.BARREL
                && getFactoryAt(ba) == null
                && getFactoryAt(bb) == null
                && !CityCorpHook.isShopBlock(ba.getLocation())
                && !CityCorpHook.isShopBlock(bb.getLocation());
    }

    public boolean canAccess(Player player, FactoryLine line) {
        if (player == null || line == null) return false;
        if (player.hasPermission("cityswag.command.staff")) return true;
        if (!line.isCorporate()) {
            return line.getOwnerUuid().equals(player.getUniqueId());
        }
        if (CityCorpHook.isAvailable()) {
            return CityCorpHook.hasRolePermission(line.getCorpId(), player.getUniqueId(),
                    CityCorpHook.PERM_MANAGE_FACTORIES);
        }
        return line.getOwnerUuid().equals(player.getUniqueId());
    }

    public int countBySoloPlayer(UUID ownerUuid) {
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (FactoryLine f : byBlock.values()) {
            if (!seen.add(f.getId())) continue;
            if (!f.isCorporate() && f.getOwnerUuid().equals(ownerUuid)) count++;
        }
        return count;
    }

    public int countByCorp(long corpId) {
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (FactoryLine f : byBlock.values()) {
            if (!seen.add(f.getId())) continue;
            if (f.getCorpId() == corpId) count++;
        }
        return count;
    }

    public List<FactoryLine> listAccessibleFactories(Player player) {
        Set<String> seen = new HashSet<>();
        List<FactoryLine> list = new ArrayList<>();
        for (FactoryLine f : byBlock.values()) {
            if (!seen.add(f.getId())) continue;
            if (canAccess(player, f)) list.add(f);
        }
        list.sort(Comparator.comparingLong(FactoryLine::getCreatedAt).reversed());
        return list;
    }

    public List<NexoHook.IngredientSpec> getSetupIngredients() {
        return NexoHook.parseList(Configuration.getFactories().getStringList("setup-ingredients"));
    }

    public List<NexoHook.IngredientSpec> getMaintenanceIngredients() {
        return NexoHook.parseList(Configuration.getFactories().getStringList("maintenance.ingredients"));
    }

    public int getMaintenanceInterval() {
        return Math.max(1, Configuration.getFactories().getInt("maintenance.interval-items", 32));
    }

    public int getCycleSeconds(QualityTier tier) {
        int def = switch (tier) {
            case STANDARD -> 20;
            case REFINED -> 30;
            case PRIME -> 45;
        };
        return Math.max(2, Configuration.getFactories().getInt("cycle-seconds." + tier.name(), def));
    }

    public int getCycleSeconds(QualityTier tier, UUID ownerUuid) {
        int base = getCycleSeconds(tier);
        if (ownerUuid == null || CitySwag.getTailorManager() == null) return base;
        double copperSpeed = CitySwag.getTailorManager().getActiveFit(ownerUuid).watchPrecisionBonus();
        if (copperSpeed <= 0.0) return base;
        return Math.max(2, (int) Math.round(base * (1.0 - copperSpeed)));
    }

    public int getMinetorioPowerCost(UUID ownerUuid) {
        if (Configuration.getJewelry() == null
                || !Configuration.getJewelry().getBoolean("minetorio-factory-power.enabled", true)) {
            return 0;
        }
        int baseCost = Math.max(1, Configuration.getJewelry().getInt("minetorio-factory-power.power-per-item", 50));
        if (ownerUuid != null && CitySwag.getTailorManager() != null) {
            double copperEff = CitySwag.getTailorManager().getActiveFit(ownerUuid).watchPrecisionBonus();
            if (copperEff > 0.0) {
                baseCost = Math.max(5, (int) Math.round(baseCost * (1.0 - copperEff)));
            }
        }
        return baseCost;
    }

    /** Registers a new 3-block horizontal factory, consuming configured setup parts (2x Advanced Spare Parts). */
    public FactoryLine registerFactory(Player player, Block loom, long corpId) {
        BlockFace inputFace = detectUnregisteredLayout(loom);
        if (inputFace == null) {
            Text.send(player, "factory-invalid-layout");
            return null;
        }

        Block inBarrel = loom.getRelative(inputFace);
        Block outBarrel = loom.getRelative(inputFace.getOppositeFace());
        if (!ProtectionHook.canManageBlock(player, loom)
                || !ProtectionHook.canManageBlock(player, inBarrel)
                || !ProtectionHook.canManageBlock(player, outBarrel)) {
            Text.send(player, "factory-no-build");
            return null;
        }

        boolean bypass = player.hasPermission("cityswag.bypass.limits");
        String brandName = "Personal";
        if (corpId > 0) {
            CityCorpHook.CorpSummary corp = CityCorpHook.getCorporation(corpId, player.getUniqueId());
            if (corp == null || !CityCorpHook.hasRolePermission(corpId, player.getUniqueId(),
                    CityCorpHook.PERM_MANAGE_FACTORIES)) {
                Text.send(player, "corp-no-factory-perm");
                return null;
            }
            brandName = corp.name();
            int maxCorp = Configuration.getFactories().getInt("limits.max-per-corp", 6);
            if (!bypass && maxCorp > 0 && countByCorp(corpId) >= maxCorp) {
                Text.send(player, "factory-limit-reached", "%max%", String.valueOf(maxCorp));
                return null;
            }
        } else {
            int maxSolo = Configuration.getFactories().getInt("limits.max-per-player", 2);
            if (!bypass && maxSolo > 0 && countBySoloPlayer(player.getUniqueId()) >= maxSolo) {
                Text.send(player, "factory-limit-reached", "%max%", String.valueOf(maxSolo));
                return null;
            }
        }

        List<NexoHook.IngredientSpec> setupCost = getSetupIngredients();
        List<String> missing = NexoHook.findMissing(player, setupCost);
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return null;
        }
        if (!NexoHook.consume(player, setupCost)) {
            return null;
        }

        String id = UUID.randomUUID().toString().substring(0, 8);
        FactoryLine line = new FactoryLine(
                id,
                loom.getWorld().getName(),
                loom.getX(), loom.getY(), loom.getZ(),
                inputFace,
                player.getUniqueId(),
                player.getName(),
                corpId,
                brandName,
                QualityTier.STANDARD,
                0,
                List.of(),
                false,
                0,
                0,
                System.currentTimeMillis()
        );
        index(line);
        CitySwag.getDatabaseManager().saveFactory(line);
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.65f, 1.25f);
        Text.send(player, "factory-created", "%brand%", brandName);
        return line;
    }

    public void swapDirection(FactoryLine line) {
        unindex(line);
        line.setInputFace(line.getInputFace().getOppositeFace());
        line.setProgressSeconds(0);
        index(line);
        CitySwag.getDatabaseManager().saveFactory(line);
    }

    public boolean performMaintenance(Player player, FactoryLine line) {
        if (line.getItemsSinceMaintenance() <= 0) {
            Text.send(player, "factory-already-maintained");
            return false;
        }
        Block inBlock = line.inputBlock();
        Inventory inputInv = (inBlock != null && inBlock.getState() instanceof Barrel b) ? b.getInventory() : null;

        List<NexoHook.IngredientSpec> req = getMaintenanceIngredients();
        List<String> missing = new ArrayList<>();
        for (NexoHook.IngredientSpec sp : NexoHook.mergeSpecs(req)) {
            int have = NexoHook.countInStorage(player, sp) + NexoHook.countInInventory(inputInv, sp);
            if (have < sp.amount()) {
                missing.add((sp.amount() - have) + "x " + sp.displayName());
            }
        }
        if (!missing.isEmpty()) {
            Text.send(player, "missing-ingredients", "%missing%", String.join(", ", missing));
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return false;
        }
        if (!NexoHook.consumeCombined(player, inputInv, req)) return false;

        line.setItemsSinceMaintenance(0);
        line.setLiveStatus(line.isRunning() ? "Ready" : "Paused");
        CitySwag.getDatabaseManager().saveFactory(line);
        player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.75f, 1.3f);
        Text.send(player, "factory-maintained");
        return true;
    }

    public void unregisterFactory(FactoryLine line) {
        unindex(line);
        CitySwag.getDatabaseManager().deleteFactory(line.getId());
    }

    // ---- Chunk-Safe 1-Second Production Tick ----

    private void tickFactories() {
        Set<String> visited = new HashSet<>();
        for (FactoryLine line : List.copyOf(byBlock.values())) {
            if (!visited.add(line.getId())) continue;
            tickSingleFactory(line);
        }
    }

    private void tickSingleFactory(FactoryLine line) {
        if (!line.areChunksLoaded()) return;

        int maintLimit = getMaintenanceInterval();
        if (line.getItemsSinceMaintenance() >= maintLimit) {
            line.setProgressSeconds(0);
            line.setLiveStatus("Needs Tune-Up (" + maintLimit + "/" + maintLimit + " runs)");
            return;
        }
        if (!line.isRunning()) {
            line.setProgressSeconds(0);
            line.setLiveStatus("Paused");
            return;
        }

        Block loom = line.loomBlock();
        Block inBlock = line.inputBlock();
        Block outBlock = line.outputBlock();
        if (loom == null || inBlock == null || outBlock == null
                || loom.getType() != Material.LOOM
                || !(inBlock.getState() instanceof Barrel inBarrel)
                || !(outBlock.getState() instanceof Barrel outBarrel)) {
            line.setProgressSeconds(0);
            line.setLiveStatus("Missing Barrel or Loom");
            return;
        }

        Inventory inputInv = inBarrel.getInventory();
        Inventory outputInv = outBarrel.getInventory();

        // 1. Find active Master Pattern in Input Barrel
        int patternSlot = -1;
        Design activeDesign = null;
        ItemStack[] inContents = inputInv.getStorageContents();
        for (int i = 0; i < inContents.length; i++) {
            ItemStack st = inContents[i];
            if (!GarmentItem.isMasterPattern(st) || GarmentItem.getPatternUses(st) <= 0) continue;
            Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getPatternDesignId(st));
            if (d != null && !d.isRemoved() && !d.isLimitedEdition()) {
                patternSlot = i;
                activeDesign = d;
                break;
            }
        }
        if (activeDesign == null) {
            line.setProgressSeconds(0);
            line.setLiveStatus("Waiting for Pattern in Input Barrel");
            return;
        }

        // 2. Build exact ingredient list for configured QualityTier, Factory Jewelry Material (8/16/32) & compatible Upgrades
        TailorManager tm = CitySwag.getTailorManager();
        TailorSession specSession = new TailorSession(activeDesign);
        specSession.setTier(line.getTier());
        specSession.setFabricOptionIndex(line.getFabricOptionIndex());
        JewelryMaterial factoryMat = line.getJewelryMaterial() != null ? line.getJewelryMaterial() : JewelryMaterial.GOLD;
        specSession.setJewelryMaterial(factoryMat);
        int baseUnits = switch (line.getTier()) {
            case STANDARD -> 8;
            case REFINED -> 16;
            case PRIME -> 32;
        };
        specSession.setJewelryMilestoneByUnits(baseUnits);

        int maxInf = tm.getMaxInfusionsPerGarment();
        for (String infId : line.getInfusionIds()) {
            Infusion inf = tm.getInfusions().get(infId);
            if (inf != null && inf.supports(activeDesign.getType()) && specSession.getSelectedInfusions().size() < maxInf) {
                specSession.getSelectedInfusions().add(infId);
            }
        }

        List<NexoHook.IngredientSpec> required = tm.computeTailorIngredients(specSession);
        List<String> missing = NexoHook.findMissingInInventory(inputInv, required);
        if (!missing.isEmpty()) {
            line.setProgressSeconds(0);
            String firstMissing = missing.size() > 2
                    ? (missing.get(0) + ", " + missing.get(1) + " +" + (missing.size() - 2) + " more")
                    : String.join(", ", missing);
            line.setLiveStatus("Missing: " + firstMissing);
            return;
        }

        // 3. Check Output Barrel capacity before advancing/finishing
        boolean isStatJewelry = activeDesign.getType().isJewelry() && activeDesign.getType() != Garment.PIN;
        ItemStack outputGarment = GarmentItem.createGarment(
                activeDesign,
                line.getBrandName(),
                line.getOwnerUuid(),
                0,
                line.getTier(),
                specSession.getSelectedInfusions(),
                tm.getInfusions(),
                isStatJewelry ? factoryMat : null,
                isStatJewelry ? baseUnits : 0,
                null, null, null, null
        );
        if (!canFitSingleItem(outputInv, outputGarment)) {
            line.setLiveStatus("Output Barrel full");
            return;
        }

        // 4. Advance production timer (scaled by owner's Copper Jewelry & adjacent Minetorio Battery PowerGrid)
        int cycleSec = getCycleSeconds(line.getTier(), line.getOwnerUuid());
        int powerCost = getMinetorioPowerCost(line.getOwnerUuid());
        boolean gridPowered = powerCost > 0 && MinetorioPowerHook.hasAdjacentPower(loom, line.getOwnerUuid(), powerCost);
        if (gridPowered) {
            double mult = Math.max(1.0, Configuration.getJewelry().getDouble("minetorio-factory-power.speed-multiplier", 1.5));
            cycleSec = Math.max(2, (int) Math.round(cycleSec / mult));
        }

        int nextSec = line.getProgressSeconds() + 1;
        if (nextSec < cycleSec) {
            line.setProgressSeconds(nextSec);
            String pwrTag = gridPowered ? " [Powered]" : "";
            line.setLiveStatus("Crafting " + activeDesign.getName() + pwrTag + " (" + (cycleSec - nextSec) + "s)");
            return;
        }

        // 5. Complete craft cycle atomically
        if (!NexoHook.consumeFromInventory(inputInv, inBlock.getLocation().add(0.5, 1.0, 0.5), required)) {
            line.setProgressSeconds(0);
            return;
        }
        boolean drainedGrid = gridPowered && MinetorioPowerHook.drainAdjacentPower(loom, line.getOwnerUuid(), powerCost);

        ItemStack[] freshIn = inputInv.getStorageContents();
        ItemStack patStack = freshIn[patternSlot];
        if (!GarmentItem.isMasterPattern(patStack) || GarmentItem.getPatternUses(patStack) <= 0) {
            line.setProgressSeconds(0);
            return;
        }
        int remUses = GarmentItem.consumePatternUse(patStack, activeDesign);
        if (remUses <= 0) {
            freshIn[patternSlot] = null;
        }
        inputInv.setStorageContents(freshIn);

        outputInv.addItem(outputGarment);
        CitySwag.getDatabaseManager().incrementMintedCount(activeDesign);

        line.setProgressSeconds(0);
        // Powered Minetorio cycles & Copper Jewelry reduce mechanical Tune-Up wear
        boolean halveMaint = drainedGrid && (Configuration.getJewelry() == null
                || Configuration.getJewelry().getBoolean("minetorio-factory-power.halve-maintenance-wear", true));
        double copperCare = tm.getActiveFit(line.getOwnerUuid()).watchPrecisionBonus();
        boolean skipWear = (halveMaint && java.util.concurrent.ThreadLocalRandom.current().nextBoolean())
                || (copperCare > 0.0 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < copperCare);
        if (!skipWear) {
            line.setItemsSinceMaintenance(line.getItemsSinceMaintenance() + 1);
        }
        line.setTotalCrafted(line.getTotalCrafted() + 1);
        line.setLiveStatus(line.getItemsSinceMaintenance() >= maintLimit
                ? "Needs Tune-Up (" + maintLimit + "/" + maintLimit + " runs)"
                : ("Crafted " + activeDesign.getName()));

        loom.getWorld().playSound(loom.getLocation().add(0.5, 0.5, 0.5), Sound.UI_LOOM_TAKE_RESULT, 0.45f, 1.1f);
        CitySwag.getDatabaseManager().saveFactory(line);
    }

    private static boolean canFitSingleItem(Inventory inv, ItemStack item) {
        for (ItemStack slot : inv.getStorageContents()) {
            if (slot == null || slot.getType().isAir()) return true;
            if (slot.isSimilar(item) && slot.getAmount() < slot.getMaxStackSize()) return true;
        }
        return false;
    }

    // ---- Multiblock Protection Listeners ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFactoryBreak(BlockBreakEvent event) {
        FactoryLine line = getFactoryAt(event.getBlock());
        if (line == null) return;

        Player player = event.getPlayer();
        if (!canAccess(player, line)) {
            event.setCancelled(true);
            Text.send(player, "factory-protected", "%brand%", line.getBrandName());
            return;
        }

        // Prevent accidental single-hit barrel/loom breaks; Sneak + Break on the Loom unregisters cleanly
        Block loom = line.loomBlock();
        if (player.isSneaking() && loom != null && loom.equals(event.getBlock())) {
            unregisterFactory(line);
            Text.send(player, "factory-removed");
            return;
        }

        event.setCancelled(true);
        Text.send(player, "factory-break-hint");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> getFactoryAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> getFactoryAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) {
            if (getFactoryAt(b) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block b : event.getBlocks()) {
            if (getFactoryAt(b) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }
}
