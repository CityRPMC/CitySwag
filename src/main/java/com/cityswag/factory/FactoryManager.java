package com.cityswag.factory;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.FactoryMachine;
import com.cityswag.model.InfusionDefinition;
import com.cityswag.model.QualityTier;
import com.cityswag.recipe.InventoryPlanner;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * CityHealth-style automated garment manufacturing lines:
 *  - Rotatable horizontal Barrel (-1,0,0) - Loom (0,0,0) - Barrel (1,0,0)
 *  - Tension Calibration minigame unlocking N automated runs
 *  - Chunk-safe single scanner consuming 1 Master Pattern charge + proportional dyes + infusions
 *  - Restart-safe batch UUID delivery that waits if output barrel is full
 */
public class FactoryManager implements Listener {
    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private final CitySwagPlugin plugin;
    private final Map<FactoryMachine.BlockKey, UUID> activeCalibrations = new ConcurrentHashMap<>();
    private final Map<UUID, CalibrationSession> playerCalibrations = new ConcurrentHashMap<>();
    private BukkitTask scannerTask;

    private enum Screen { DASHBOARD, CALIBRATION }

    private static final class FactoryHolder implements InventoryHolder {
        final Screen screen;
        final FactoryMachine.BlockKey machineKey;
        Inventory inventory;

        FactoryHolder(Screen screen, FactoryMachine.BlockKey machineKey) {
            this.screen = screen;
            this.machineKey = machineKey;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private static final class CalibrationSession {
        final FactoryMachine machine;
        final List<Integer> targetSlots = new ArrayList<>();
        int nextIndex = 0;
        int mistakes = 0;
        final long startMs = System.currentTimeMillis();
        BukkitTask timeoutTask;

        CalibrationSession(FactoryMachine machine) {
            this.machine = machine;
            List<Integer> pool = new ArrayList<>();
            for (int i = 9; i < 27; i++) pool.add(i);
            Collections.shuffle(pool, ThreadLocalRandom.current());
            for (int i = 0; i < 6; i++) targetSlots.add(pool.get(i));
        }
    }

    public FactoryManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void startScanner() {
        if (scannerTask != null) scannerTask.cancel();
        long interval = Math.max(5L, Math.min(1200L, plugin.getConfig().getLong("factory.scan-interval-ticks", 20L)));
        scannerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRegisteredMachines, interval, interval);
    }

    public void shutdown() {
        if (scannerTask != null) {
            scannerTask.cancel();
            scannerTask = null;
        }
        for (CalibrationSession cs : playerCalibrations.values()) {
            if (cs.timeoutTask != null) cs.timeoutTask.cancel();
        }
        playerCalibrations.clear();
        activeCalibrations.clear();
    }

    public FactoryMachine getFactory(FactoryMachine.BlockKey key) {
        return plugin.getDatabaseManager().getFactory(key);
    }

    /**
     * Detects a valid horizontal Barrel - Loom - Barrel orientation around the target Loom.
     */
    public BlockFace detectValidOrientation(Block loomBlock) {
        if (loomBlock == null || loomBlock.getType() != Material.LOOM) return null;
        FactoryMachine.BlockKey center = FactoryMachine.BlockKey.of(loomBlock.getLocation());

        for (BlockFace face : HORIZONTAL_FACES) {
            FactoryMachine probe = new FactoryMachine(center, UUID.randomUUID(), face, 0, 0, "", 0L, "", 0, List.of());
            Location inLoc = probe.inputBarrelKey().toLocation();
            Location outLoc = probe.outputBarrelKey().toLocation();
            if (inLoc != null && outLoc != null
                    && inLoc.getBlock().getType() == Material.BARREL
                    && outLoc.getBlock().getType() == Material.BARREL) {
                return face;
            }
        }
        return null;
    }

    public String registerMachine(Player player, Block targetBlock) {
        if (targetBlock == null || targetBlock.getType() != Material.LOOM) {
            return "Look directly at the center Loom of a Barrel - Loom - Barrel line.";
        }
        FactoryMachine.BlockKey key = FactoryMachine.BlockKey.of(targetBlock.getLocation());
        if (getFactory(key) != null) {
            return "That Loom is already registered as a factory controller.";
        }
        BlockFace facing = detectValidOrientation(targetBlock);
        if (facing == null) {
            return "Missing adjacent Barrels. Build Barrel - Loom - Barrel in a straight horizontal row.";
        }

        FactoryMachine machine = new FactoryMachine(key, player.getUniqueId(), facing, 0, 0, "", 0L, "", 0, List.of());
        plugin.getDatabaseManager().saveFactory(machine);
        return null;
    }

    public String removeMachine(Player player, Block targetBlock) {
        if (targetBlock == null) return "Look at a registered factory Loom.";
        FactoryMachine.BlockKey key = FactoryMachine.BlockKey.of(targetBlock.getLocation());
        FactoryMachine m = getFactory(key);
        if (m == null) return "That block is not a registered factory Loom.";
        if (!m.getOwnerUuid().equals(player.getUniqueId()) && !player.hasPermission("cityswag.admin")) {
            return "Only the line owner or an admin can remove this factory.";
        }
        if (m.isProcessing() || activeCalibrations.containsKey(key)) {
            return "Wait for the active batch or calibration to finish before removing this line.";
        }
        plugin.getDatabaseManager().deleteFactory(key);
        return null;
    }

    // ---- Central Chunk-Safe Scanner ----

    private void tickRegisteredMachines() {
        long now = System.currentTimeMillis();
        for (FactoryMachine m : plugin.getDatabaseManager().getAllFactories()) {
            FactoryMachine.BlockKey ctrlKey = m.getKey();
            FactoryMachine.BlockKey inKey = m.inputBarrelKey();
            FactoryMachine.BlockKey outKey = m.outputBarrelKey();

            // Never force-load unloaded chunks
            if (!ctrlKey.isChunkLoaded() || !inKey.isChunkLoaded() || !outKey.isChunkLoaded()) {
                continue;
            }

            Location ctrlLoc = ctrlKey.toLocation();
            Location inLoc = inKey.toLocation();
            Location outLoc = outKey.toLocation();
            if (ctrlLoc == null || inLoc == null || outLoc == null) continue;
            if (ctrlLoc.getBlock().getType() != Material.LOOM) continue;
            if (!(inLoc.getBlock().getState() instanceof Barrel inBarrel)) continue;
            if (!(outLoc.getBlock().getState() instanceof Barrel outBarrel)) continue;

            if (m.isProcessing()) {
                if (now >= m.getDeadlineEpochMs()) {
                    tryDeliverFinishedBatch(m, outBarrel.getInventory());
                }
                continue;
            }

            if (m.getCalibratedBatchesRemaining() <= 0) continue;
            if (activeCalibrations.containsKey(ctrlKey)) continue;

            tryStartNextBatch(m, inBarrel.getInventory());
        }
    }

    private void tryDeliverFinishedBatch(FactoryMachine m, Inventory outInv) {
        String batchId = m.getActiveBatchId();
        // Deduplicate on restart if output barrel already received this exact batch UUID
        for (ItemStack existing : outInv.getStorageContents()) {
            if (existing != null && existing.hasItemMeta()) {
                String existingBatch = existing.getItemMeta().getPersistentDataContainer()
                        .get(plugin.getItemFactory().KEY_BATCH_ID, org.bukkit.persistence.PersistentDataType.STRING);
                if (batchId.equals(existingBatch)) {
                    m.clearActiveBatch();
                    plugin.getDatabaseManager().saveFactory(m);
                    return;
                }
            }
        }

        if (outInv.firstEmpty() == -1) {
            return; // Output barrel full — wait safely without dropping or losing output
        }

        ClothingDesign design = plugin.getDatabaseManager().getDesign(m.getActiveDesignId());
        if (design == null || design.isRevoked()) {
            m.clearActiveBatch();
            plugin.getDatabaseManager().saveFactory(m);
            return;
        }

        int edition = design.getMintedCount() + 1;
        design.setMintedCount(edition);
        plugin.getDatabaseManager().saveDesign(design);

        ItemStack garment = plugin.getItemFactory().createGarmentItem(
                design, edition, m.getActiveQuality(), 100, m.getActiveInfusions(), batchId, true);
        outInv.addItem(garment);

        m.clearActiveBatch();
        plugin.getDatabaseManager().saveFactory(m);
    }

    private void tryStartNextBatch(FactoryMachine m, Inventory inInv) {
        ItemStack[] contents = inInv.getStorageContents();
        int masterSlot = -1;
        ItemStack masterStack = null;
        ClothingDesign design = null;

        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (plugin.getItemFactory().isMasterPattern(s)) {
                String designId = plugin.getItemFactory().getMasterDesignId(s);
                ClothingDesign candidate = plugin.getDatabaseManager().getDesign(designId);
                if (candidate != null && candidate.isApproved() && !candidate.isLimitedEdition()) {
                    masterSlot = i;
                    masterStack = s;
                    design = candidate;
                    break;
                }
            }
        }

        if (masterSlot == -1 || design == null) return;

        int masterQuality = plugin.getItemFactory().getMasterQuality(masterStack);
        List<String> infIds = plugin.getItemFactory().getMasterInfusions(masterStack);
        List<InfusionDefinition> infDefs = plugin.getInfusionRegistry().resolveList(infIds);

        InventoryPlanner.Plan plan = InventoryPlanner.planGarmentInputs(plugin, inInv, design, infDefs);
        if (!plan.ready()) return;
        if (!plan.consumeAtomically(inInv)) return;

        // Consume 1 charge from the Master Pattern in-place
        ItemStack currentMaster = inInv.getItem(masterSlot);
        if (currentMaster != null) {
            ItemStack degraded = plugin.getItemFactory().consumeOneMasterUse(currentMaster);
            if (currentMaster.getAmount() > 1) {
                inInv.setItem(masterSlot, currentMaster.asQuantity(currentMaster.getAmount() - 1));
                if (degraded != null) {
                    var leftover = inInv.addItem(degraded);
                    leftover.values().forEach(d -> inInv.getLocation().getWorld().dropItemNaturally(inInv.getLocation(), d));
                }
            } else {
                inInv.setItem(masterSlot, degraded);
            }
        }

        int lineQuality = (int) Math.round(0.70 * m.getCalibrationScore() + 0.30 * plan.materialQualityScore());
        int outputQuality = Math.max(1, Math.min(masterQuality, lineQuality));

        long procSeconds = Math.max(5L, plugin.getConfig().getLong("factory.processing-seconds", 45L));
        String batchId = UUID.randomUUID().toString().substring(0, 8);
        m.startBatch(batchId, System.currentTimeMillis() + procSeconds * 1000L, design.getId(), outputQuality, infIds);
        plugin.getDatabaseManager().saveFactory(m);
    }

    // ---- Controller Interaction & Calibration Minigame ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoomInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.LOOM) return;

        FactoryMachine.BlockKey key = FactoryMachine.BlockKey.of(block.getLocation());
        FactoryMachine machine = getFactory(key);
        if (machine == null) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.hasPermission("cityswag.factory.use") && !player.hasPermission("cityswag.admin")) {
            player.sendMessage(Component.text("You don't have permission (cityswag.factory.use) to operate factory lines.", NamedTextColor.RED));
            return;
        }
        if (!machine.getOwnerUuid().equals(player.getUniqueId())
                && !plugin.getDatabaseManager().isBrandTrusted(machine.getOwnerUuid(), player.getUniqueId())
                && !player.hasPermission("cityswag.admin")) {
            player.sendMessage(Component.text("You aren't authorized on this brand's factory line.", NamedTextColor.RED));
            return;
        }

        if (player.isSneaking()) {
            tryBeginCalibration(player, machine);
        } else {
            openDashboard(player, machine);
        }
    }

    private void openDashboard(Player player, FactoryMachine m) {
        FactoryHolder holder = new FactoryHolder(Screen.DASHBOARD, m.getKey());
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Garment Factory Line", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        ItemStack bg = btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        QualityTier calTier = QualityTier.fromScore(m.getCalibrationScore());
        String batchText;
        if (m.isProcessing()) {
            long secs = Math.max(0L, (m.getDeadlineEpochMs() - System.currentTimeMillis()) / 1000L);
            ClothingDesign d = plugin.getDatabaseManager().getDesign(m.getActiveDesignId());
            String dName = d != null ? d.getName() : m.getActiveDesignId();
            batchText = secs > 0 ? ("Running: " + dName + " (" + secs + "s left)") : ("Waiting for output barrel space: " + dName);
        } else {
            batchText = m.getCalibratedBatchesRemaining() > 0 ? "Idle (waiting for input barrel supplies)" : "Paused (recalibrate to resume)";
        }

        inv.setItem(11, btn(Material.LOOM, "Line Status", NamedTextColor.AQUA,
                batchText,
                "Calibrated Runs Remaining: " + m.getCalibratedBatchesRemaining(),
                "Calibration Score: " + m.getCalibrationScore() + "% (" + calTier.label() + ")"));

        int strCost = plugin.getConfig().getInt("factory.calibration-string-cost", 8);
        int copCost = plugin.getConfig().getInt("factory.calibration-copper-cost", 4);
        int runs = plugin.getConfig().getInt("factory.calibrated-batches-per-run", 8);
        inv.setItem(13, btn(Material.REDSTONE_TORCH, "Calibrate Tension", NamedTextColor.GOLD,
                "Requires: " + strCost + "x String + " + copCost + "x Copper Ingot",
                "Unlocks " + runs + " automated runs.",
                "Click to start calibration."));

        inv.setItem(15, btn(Material.BOOK, "Factory Guide", NamedTextColor.GREEN,
                "Read how Master Patterns, hoppers,",
                "and barrel placement work."));

        player.openInventory(inv);
    }

    private void tryBeginCalibration(Player player, FactoryMachine m) {
        if (activeCalibrations.putIfAbsent(m.getKey(), player.getUniqueId()) != null) {
            player.sendMessage(Component.text("Another operator is calibrating this line right now.", NamedTextColor.RED));
            return;
        }

        int strCost = Math.max(0, plugin.getConfig().getInt("factory.calibration-string-cost", 8));
        int copCost = Math.max(0, plugin.getConfig().getInt("factory.calibration-copper-cost", 4));
        if ((strCost > 0 && !player.getInventory().contains(Material.STRING, strCost))
                || (copCost > 0 && !player.getInventory().contains(Material.COPPER_INGOT, copCost))) {
            activeCalibrations.remove(m.getKey());
            player.sendMessage(Component.text("Calibration requires " + strCost + "x String and " + copCost + "x Copper Ingot.", NamedTextColor.RED));
            return;
        }

        if (strCost > 0) player.getInventory().removeItem(new ItemStack(Material.STRING, strCost));
        if (copCost > 0) player.getInventory().removeItem(new ItemStack(Material.COPPER_INGOT, copCost));

        CalibrationSession cs = new CalibrationSession(m);
        playerCalibrations.put(player.getUniqueId(), cs);

        FactoryHolder holder = new FactoryHolder(Screen.CALIBRATION, m.getKey());
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Calibrate: Click Bobbins 1 -> 6", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        renderCalibrationBoard(inv, cs);
        player.openInventory(inv);

        cs.timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (playerCalibrations.remove(player.getUniqueId()) != null) {
                activeCalibrations.remove(m.getKey());
                player.closeInventory();
                player.sendMessage(Component.text("Calibration timed out. No batches unlocked.", NamedTextColor.RED));
            }
        }, 20L * 20L);
    }

    private void renderCalibrationBoard(Inventory inv, CalibrationSession cs) {
        ItemStack bg = btn(Material.BLACK_STAINED_GLASS_PANE, "Wrong Bobbin", NamedTextColor.DARK_GRAY);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        ItemStack header = btn(Material.COMPASS, "Click Bobbin #" + (cs.nextIndex + 1), NamedTextColor.GOLD,
                "Mistakes: " + cs.mistakes);
        for (int i = 0; i < 9; i++) inv.setItem(i, i == 4 ? header : btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY));

        for (int idx = cs.nextIndex; idx < cs.targetSlots.size(); idx++) {
            int slot = cs.targetSlots.get(idx);
            boolean current = (idx == cs.nextIndex);
            ItemStack bobbin = btn(
                    current ? Material.LIME_STAINED_GLASS_PANE : Material.YELLOW_STAINED_GLASS_PANE,
                    "Bobbin #" + (idx + 1),
                    current ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                    current ? "Click now." : "Click in order.");
            bobbin.setAmount(idx + 1);
            inv.setItem(slot, bobbin);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof FactoryHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof FactoryHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        if (holder.screen == Screen.DASHBOARD) {
            FactoryMachine m = getFactory(holder.machineKey);
            if (m == null) {
                player.closeInventory();
                return;
            }
            if (slot == 13) tryBeginCalibration(player, m);
            else if (slot == 15) plugin.getGuideManager().openChapter(player, "factory");
            return;
        }

        if (holder.screen == Screen.CALIBRATION && slot >= 9) {
            CalibrationSession cs = playerCalibrations.get(player.getUniqueId());
            if (cs == null) return;

            int expectedSlot = cs.targetSlots.get(cs.nextIndex);
            if (slot == expectedSlot) {
                cs.nextIndex++;
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.0f + cs.nextIndex * 0.12f);
                if (cs.nextIndex >= cs.targetSlots.size()) {
                    finishCalibration(player, cs);
                } else {
                    renderCalibrationBoard(event.getView().getTopInventory(), cs);
                }
            } else {
                cs.mistakes++;
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
                if (cs.mistakes >= 4) {
                    failCalibration(player, cs, "Too many misclicks. Calibration aborted.");
                } else {
                    renderCalibrationBoard(event.getView().getTopInventory(), cs);
                }
            }
        }
    }

    private void finishCalibration(Player player, CalibrationSession cs) {
        playerCalibrations.remove(player.getUniqueId());
        activeCalibrations.remove(cs.machine.getKey());
        if (cs.timeoutTask != null) cs.timeoutTask.cancel();

        long elapsedMs = System.currentTimeMillis() - cs.startMs;
        int speedPenalty = elapsedMs > 8000L ? (int) ((elapsedMs - 8000L) / 400L) : 0;
        int score = Math.max(25, Math.min(100, 100 - cs.mistakes * 18 - speedPenalty));
        int batches = plugin.getConfig().getInt("factory.calibrated-batches-per-run", 8);

        cs.machine.setCalibration(score, batches);
        plugin.getDatabaseManager().saveFactory(cs.machine);

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.4f);
        player.sendMessage(Component.text("Line calibrated at " + score + "% (" + batches + " runs unlocked).", NamedTextColor.GREEN));
    }

    private void failCalibration(Player player, CalibrationSession cs, String msg) {
        playerCalibrations.remove(player.getUniqueId());
        activeCalibrations.remove(cs.machine.getKey());
        if (cs.timeoutTask != null) cs.timeoutTask.cancel();
        player.closeInventory();
        player.sendMessage(Component.text(msg, NamedTextColor.RED));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof FactoryHolder holder)) return;
        if (holder.screen != Screen.CALIBRATION) return;

        CalibrationSession cs = playerCalibrations.remove(player.getUniqueId());
        if (cs != null) {
            activeCalibrations.remove(cs.machine.getKey());
            if (cs.timeoutTask != null) cs.timeoutTask.cancel();
            player.sendMessage(Component.text("Calibration closed early. No batches unlocked.", NamedTextColor.YELLOW));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakProtectedBlock(BlockBreakEvent event) {
        FactoryMachine.BlockKey broken = FactoryMachine.BlockKey.of(event.getBlock().getLocation());
        FactoryMachine direct = getFactory(broken);
        if (direct != null) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(Component.text("Run /swag factory remove before breaking a registered factory Loom.", NamedTextColor.RED));
            return;
        }
        for (FactoryMachine m : plugin.getDatabaseManager().getAllFactories()) {
            if (m.isProcessing() && (m.inputBarrelKey().equals(broken) || m.outputBarrelKey().equals(broken))) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(Component.text("Wait for the active factory batch to finish before breaking its barrels.", NamedTextColor.RED));
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFactoryEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedFactoryBlock);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFactoryBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isProtectedFactoryBlock);
    }

    private boolean isProtectedFactoryBlock(Block block) {
        FactoryMachine.BlockKey key = FactoryMachine.BlockKey.of(block.getLocation());
        if (getFactory(key) != null) return true;
        for (FactoryMachine m : plugin.getDatabaseManager().getAllFactories()) {
            if (m.inputBarrelKey().equals(key) || m.outputBarrelKey().equals(key)) return true;
        }
        return false;
    }

    private static ItemStack btn(Material mat, String title, NamedTextColor color, String... loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(ni(Component.text(title, color).decoration(TextDecoration.BOLD, true)));
        List<Component> lore = new ArrayList<>(loreLines.length);
        for (String line : loreLines) {
            lore.add(ni(Component.text(line, NamedTextColor.GRAY)));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component ni(Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }
}
