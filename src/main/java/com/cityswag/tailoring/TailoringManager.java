package com.cityswag.tailoring;

import com.cityswag.CitySwagPlugin;
import com.cityswag.hook.NexoHook;
import com.cityswag.model.*;
import com.cityswag.recipe.DyeRecipeCalculator;
import com.cityswag.recipe.InventoryPlanner;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles unregistered Loom tailoring:
 *  - Blueprint & Infusion Work Order configuration
 *  - Stage 1 (Dye & Tension Valves) and Stage 2 (Seam Stitching) skill checks
 *  - Colorfast Pigment refining (95% material grade)
 *  - Non-destructive Garment Steaming / Condition restoration
 */
public class TailoringManager implements Listener {
    private static final Material[] ALL_DYES = {
            Material.WHITE_DYE, Material.LIGHT_GRAY_DYE, Material.GRAY_DYE, Material.BLACK_DYE,
            Material.BROWN_DYE, Material.RED_DYE, Material.ORANGE_DYE, Material.YELLOW_DYE,
            Material.LIME_DYE, Material.GREEN_DYE, Material.CYAN_DYE, Material.LIGHT_BLUE_DYE,
            Material.BLUE_DYE, Material.PURPLE_DYE, Material.MAGENTA_DYE, Material.PINK_DYE
    };

    private final CitySwagPlugin plugin;
    private final Map<UUID, List<String>> selectedInfusions = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveCraftSession> activeSessions = new ConcurrentHashMap<>();

    private enum Screen { DESIGNS, WORK_ORDER, INFUSION_PICKER, PIGMENT_VAT, VALVE_GAME, STITCH_GAME }

    private static final class TailorHolder implements InventoryHolder {
        final Screen screen;
        final String designId;
        final int page;
        Inventory inventory;

        TailorHolder(Screen screen, String designId, int page) {
            this.screen = screen;
            this.designId = designId;
            this.page = page;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private static final class ActiveCraftSession {
        final UUID playerUuid;
        final ClothingDesign design;
        final boolean masterPatternOutput;
        final List<String> infusionIds;
        final int materialQuality;

        // Stage 1: 3 valves (1..5)
        final int[] targetValves = new int[3];
        final int[] currentValves = new int[]{3, 3, 3};
        int valveSecondsLeft = 18;
        int stage1Score = -1;

        // Stage 2: Seam needle (0..8, center = 4 -> slot 13)
        int needlePos = 0;
        int needleDir = 1;
        int stitchesDone = 0;
        int stitchScoreSum = 0;
        boolean transitioningStage = false;
        BukkitTask task;

        ActiveCraftSession(UUID playerUuid, ClothingDesign design, boolean masterPatternOutput, List<String> infusionIds, int materialQuality) {
            this.playerUuid = playerUuid;
            this.design = design;
            this.masterPatternOutput = masterPatternOutput;
            this.infusionIds = List.copyOf(infusionIds);
            this.materialQuality = materialQuality;
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            for (int i = 0; i < 3; i++) {
                targetValves[i] = rng.nextInt(1, 6);
            }
        }
    }

    public TailoringManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoomSneakInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.LOOM) return;

        // Registered factory Looms are handled by FactoryManager
        FactoryMachine.BlockKey key = FactoryMachine.BlockKey.of(block.getLocation());
        if (plugin.getFactoryManager().getFactory(key) != null) return;

        Player player = event.getPlayer();
        if (!player.isSneaking()) return; // Preserve vanilla Loom on normal right-click

        event.setCancelled(true);
        if (!player.hasPermission("cityswag.tailor")) {
            player.sendMessage(Component.text("You need tailoring permission (cityswag.tailor) to use the Tailoring Bench.", NamedTextColor.RED));
            return;
        }
        openDesignBrowser(player, 0);
    }

    public void openDesignBrowser(Player player, int page) {
        List<ClothingDesign> designs = plugin.getDatabaseManager().getTailorableDesignsFor(player.getUniqueId());
        int totalPages = Math.max(1, (designs.size() + 35) / 36);
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        TailorHolder holder = new TailorHolder(Screen.DESIGNS, null, safePage);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("Tailoring Bench · " + (safePage + 1) + "/" + totalPages, NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        ItemStack filler = btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 36; i < 54; i++) inv.setItem(i, filler);

        int start = safePage * 36;
        for (int i = 0; i < 36 && start + i < designs.size(); i++) {
            ClothingDesign d = designs.get(start + i);
            ItemStack item = new ItemStack(d.getSlot().getLeatherMaterial());
            LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
            meta.setColor(Color.fromRGB(d.getPrimaryColorRgb()));
            meta.displayName(ni(Component.text(d.getName(), TextColor.color(d.getPrimaryColorRgb())).decoration(TextDecoration.BOLD, true)));
            String supply = d.isLimitedEdition()
                    ? d.getMintedCount() + "/" + d.getMaxEditions() + " tailored (Limited)"
                    : d.getMintedCount() + " tailored (Unlimited)";
            meta.lore(List.of(
                    ni(Component.text(d.getBrand() + " · " + d.getCollection(), NamedTextColor.GOLD)),
                    ni(Component.text("Slot: " + d.getSlot().getDisplayName(), NamedTextColor.GRAY)),
                    ni(Component.text("Produced: " + supply, NamedTextColor.GRAY)),
                    Component.empty(),
                    ni(Component.text("Click to configure recipe & tailor.", NamedTextColor.YELLOW))
            ));
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }

        if (safePage > 0) inv.setItem(45, btn(Material.ARROW, "Previous Page", NamedTextColor.YELLOW));
        inv.setItem(47, btn(Material.BREWING_STAND, "Refine Colorfast Pigments", NamedTextColor.AQUA,
                "Upgrade vanilla dyes to 95% material grade",
                "using Honeycomb and Quartz."));
        inv.setItem(49, buildSteamButton(player));
        inv.setItem(51, btn(Material.BOOK, "Tailoring Guide", NamedTextColor.GREEN,
                "Read how proportional dyes, infusions,",
                "and quality tiers work."));
        if (safePage + 1 < totalPages) inv.setItem(53, btn(Material.ARROW, "Next Page", NamedTextColor.YELLOW));

        player.openInventory(inv);
    }

    private ItemStack buildSteamButton(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        var meta = plugin.getItemFactory().readGarmentMetadata(held);
        int strCost = plugin.getConfig().getInt("tailoring.steam-repair-string-cost", 2);
        int dyeCost = plugin.getConfig().getInt("tailoring.steam-repair-dye-cost", 1);

        if (meta == null) {
            return btn(Material.SHEARS, "Steam & Restore Garment", NamedTextColor.YELLOW,
                    "Hold a worn garment in your main hand,",
                    "then sneak-right-click the Loom to steam it.",
                    "Cost: " + strCost + "x String + " + dyeCost + "x matching Dye.");
        }
        ClothingDesign d = plugin.getDatabaseManager().getDesign(meta.designId());
        Material domDye = d != null ? DyeRecipeCalculator.dominantDye(d.getPixels()) : Material.WHITE_DYE;
        return btn(Material.SHEARS, "Steam Held Garment (" + meta.condition() + "% -> 100%)", NamedTextColor.GREEN,
                "Requires: " + strCost + "x String + " + dyeCost + "x " + NexoHook.formatMaterial(domDye),
                "Click to steam back to 100% Crisp condition.");
    }

    // ---- Work Order & Infusion Picker ----

    public void openWorkOrder(Player player, ClothingDesign design) {
        TailorHolder holder = new TailorHolder(Screen.WORK_ORDER, design.getId(), 0);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Tailor: " + design.getName(), NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        ItemStack pane = btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);

        List<String> infIds = selectedInfusions.getOrDefault(player.getUniqueId(), List.of());
        List<InfusionDefinition> infDefs = plugin.getInfusionRegistry().resolveList(infIds);
        InventoryPlanner.Plan plan = InventoryPlanner.planGarmentInputs(plugin, player.getInventory(), design, infDefs);

        // Slot 11: Infusions button
        int maxInf = plugin.getConfig().getInt("recipes.max-infusion-slots", 2);
        List<String> infLore = new ArrayList<>();
        infLore.add("Selected (" + infDefs.size() + "/" + maxInf + "):");
        if (infDefs.isEmpty()) {
            infLore.add(" · None");
        } else {
            for (InfusionDefinition def : infDefs) {
                infLore.add(" · " + def.name() + " (" + def.amount() + "x " + plugin.getInfusionRegistry().ingredientLabel(def) + ")");
            }
        }
        infLore.add("Click to add or remove infusions.");
        inv.setItem(11, btn(Material.PRISMARINE_CRYSTALS, "Functional Infusions", NamedTextColor.AQUA, infLore.toArray(new String[0])));

        // Slot 13: Hand-Tailored Single Garment button
        double singleFee = plugin.getConfig().getDouble("tailoring.vault-fee", 150.0);
        boolean canAffordSingle = plugin.getEconomyHook().hasBalance(player, singleFee);
        boolean canMint = design.canMintMore();
        boolean singleReady = plan.ready() && canAffordSingle && canMint;

        inv.setItem(13, buildRecipeCard(
                singleReady ? Material.LOOM : Material.RED_STAINED_GLASS_PANE,
                singleReady ? "Stitch Garment (1x)" : "Locked: Stitch Garment",
                singleReady ? NamedTextColor.GREEN : NamedTextColor.RED,
                plan,
                singleFee,
                canAffordSingle,
                canMint ? null : "Limited Edition cap reached.",
                "Runs 2 skill checks (Valves + Stitching)."
        ));

        // Slot 15: 16-Use Master Pattern button (Unlimited designs only)
        if (design.isLimitedEdition()) {
            inv.setItem(15, btn(Material.BARRIER, "Master Pattern Unavailable", NamedTextColor.RED,
                    "Limited Edition designs must be",
                    "hand-tailored one piece at a time."));
        } else {
            double masterFee = plugin.getConfig().getDouble("tailoring.master-pattern-vault-fee", 400.0);
            int uses = plugin.getConfig().getInt("tailoring.master-copy-limit", 16);
            boolean canAffordMaster = plugin.getEconomyHook().hasBalance(player, masterFee);
            boolean masterReady = plan.ready() && canAffordMaster;
            inv.setItem(15, buildRecipeCard(
                    masterReady ? Material.PAPER : Material.RED_STAINED_GLASS_PANE,
                    masterReady ? "Create Master Pattern (" + uses + " runs)" : "Locked: Master Pattern",
                    masterReady ? NamedTextColor.GOLD : NamedTextColor.RED,
                    plan,
                    masterFee,
                    canAffordMaster,
                    null,
                    "Produces a " + uses + "-run factory Master Pattern."
            ));
        }

        inv.setItem(18, btn(Material.ARROW, "Back", NamedTextColor.YELLOW));
        inv.setItem(26, btn(Material.BOOK, "Infusions Guide", NamedTextColor.GREEN));
        player.openInventory(inv);
    }

    private ItemStack buildRecipeCard(
            Material mat,
            String title,
            NamedTextColor titleColor,
            InventoryPlanner.Plan plan,
            double fee,
            boolean canAffordFee,
            String lockReason,
            String footer
    ) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(ni(Component.text(title, titleColor).decoration(TextDecoration.BOLD, true)));
        List<Component> lore = new ArrayList<>();

        if (lockReason != null) {
            lore.add(ni(Component.text(lockReason, NamedTextColor.RED)));
        }
        lore.add(ni(Component.text("Material Grade: " + plan.materialQualityScore() + "%", NamedTextColor.AQUA)));
        if (fee > 0) {
            lore.add(ni(Component.text("Fee: " + plugin.getEconomyHook().format(fee),
                    canAffordFee ? NamedTextColor.GREEN : NamedTextColor.RED)));
        }
        for (String h : plan.haveLines()) {
            lore.add(ni(Component.text(" + " + h, NamedTextColor.GREEN)));
        }
        for (String m : plan.missingLines()) {
            lore.add(ni(Component.text(" - Missing: " + m, NamedTextColor.RED)));
        }
        lore.add(Component.empty());
        lore.add(ni(Component.text(footer, NamedTextColor.GRAY)));
        meta.lore(lore);
        stack.setItemMeta(meta);
        return stack;
    }

    public void openInfusionPicker(Player player, ClothingDesign design) {
        TailorHolder holder = new TailorHolder(Screen.INFUSION_PICKER, design.getId(), 0);
        Inventory inv = Bukkit.createInventory(holder, 36, Component.text("Select Infusions", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        List<String> current = new ArrayList<>(selectedInfusions.getOrDefault(player.getUniqueId(), List.of()));
        int slotIdx = 0;
        for (InfusionDefinition def : plugin.getInfusionRegistry().getAll()) {
            if (slotIdx >= 27) break;
            boolean active = current.contains(def.id());
            Material icon = active ? Material.ENCHANTED_BOOK : def.fallbackMaterial();
            String ing = def.amount() + "x " + plugin.getInfusionRegistry().ingredientLabel(def);
            String range = def.formatLine(def.minValue()) + " .. " + def.formatLine(def.maxValue());

            inv.setItem(slotIdx++, btn(icon, (active ? "[Selected] " : "") + def.name(),
                    active ? NamedTextColor.GREEN : NamedTextColor.AQUA,
                    "Requires: " + ing,
                    "Range: " + range,
                    active ? "Click to remove." : "Click to attach."));
        }

        inv.setItem(31, btn(Material.ARROW, "Done", NamedTextColor.GREEN));
        player.openInventory(inv);
    }

    // ---- Colorfast Pigment Vat ----

    public void openPigmentVat(Player player) {
        TailorHolder holder = new TailorHolder(Screen.PIGMENT_VAT, null, 0);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Refine Colorfast Pigments", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        int q = plugin.getConfig().getInt("recipes.colorfast-pigment-quality", 95);
        for (int i = 0; i < ALL_DYES.length; i++) {
            Material dye = ALL_DYES[i];
            inv.setItem(i, btn(dye, "Refine 4x " + NexoHook.formatMaterial(dye), NamedTextColor.AQUA,
                    "Requires: 4x " + NexoHook.formatMaterial(dye) + ", 1x Honeycomb, 1x Quartz",
                    "Produces 4x Colorfast Pigment (" + q + "% Material Grade).",
                    "Click to refine."));
        }
        inv.setItem(22, btn(Material.ARROW, "Back", NamedTextColor.YELLOW));
        player.openInventory(inv);
    }

    // ---- 2-Stage Skill Checks ----

    private void startTailoringRun(Player player, ClothingDesign design, boolean masterOutput) {
        if (activeSessions.containsKey(player.getUniqueId())) return;
        if (!masterOutput && !design.canMintMore()) {
            player.sendMessage(Component.text("Limited Edition cap already reached.", NamedTextColor.RED));
            return;
        }

        double fee = masterOutput
                ? plugin.getConfig().getDouble("tailoring.master-pattern-vault-fee", 400.0)
                : plugin.getConfig().getDouble("tailoring.vault-fee", 150.0);

        if (!plugin.getEconomyHook().hasBalance(player, fee)) {
            player.sendMessage(Component.text("You need " + plugin.getEconomyHook().format(fee) + " for this work order.", NamedTextColor.RED));
            return;
        }

        List<String> infIds = selectedInfusions.getOrDefault(player.getUniqueId(), List.of());
        List<InfusionDefinition> infDefs = plugin.getInfusionRegistry().resolveList(infIds);
        InventoryPlanner.Plan plan = InventoryPlanner.planGarmentInputs(plugin, player.getInventory(), design, infDefs);
        if (!plan.ready() || !plan.consumeAtomically(player.getInventory())) {
            player.sendMessage(Component.text("Missing ingredients or your inventory changed. Nothing was taken.", NamedTextColor.RED));
            openWorkOrder(player, design);
            return;
        }
        if (!plugin.getEconomyHook().withdraw(player, fee)) {
            player.sendMessage(Component.text("Payment failed.", NamedTextColor.RED));
            return;
        }

        ActiveCraftSession session = new ActiveCraftSession(
                player.getUniqueId(), design, masterOutput, infIds, plan.materialQualityScore());
        activeSessions.put(player.getUniqueId(), session);
        openValveStage(player, session);
    }

    private void openValveStage(Player player, ActiveCraftSession session) {
        TailorHolder holder = new TailorHolder(Screen.VALVE_GAME, session.design.getId(), 0);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Stage 1/2: Dye & Tension Valves", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        session.valveSecondsLeft = 18;
        renderValveBoard(inv, session, session.valveSecondsLeft);

        session.transitioningStage = true;
        player.openInventory(inv);
        session.transitioningStage = false;

        session.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            session.valveSecondsLeft--;
            if (session.valveSecondsLeft <= 0) {
                finishValveStage(player, session, false);
            } else {
                renderValveBoard(inv, session, session.valveSecondsLeft);
            }
        }, 20L, 20L);
    }

    private void renderValveBoard(Inventory inv, ActiveCraftSession s, int secondsLeft) {
        ItemStack bg = btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        int[] cols = {2, 4, 6};
        for (int v = 0; v < 3; v++) {
            int col = cols[v];
            boolean match = s.currentValves[v] == s.targetValves[v];
            inv.setItem(col, btn(Material.LIME_STAINED_GLASS_PANE, "Valve " + (v + 1) + ": Increase (+1)", NamedTextColor.GREEN,
                    "Target: " + s.targetValves[v] + "  |  Current: " + s.currentValves[v]));
            inv.setItem(col + 9, btn(match ? Material.EMERALD_BLOCK : Material.COPPER_BLOCK,
                    "Valve " + (v + 1) + " [" + s.currentValves[v] + " -> Target " + s.targetValves[v] + "]",
                    match ? NamedTextColor.GREEN : NamedTextColor.GOLD,
                    match ? "Aligned." : "Adjust up or down to match " + s.targetValves[v] + "."));
            inv.setItem(col + 18, btn(Material.RED_STAINED_GLASS_PANE, "Valve " + (v + 1) + ": Decrease (-1)", NamedTextColor.RED,
                    "Target: " + s.targetValves[v] + "  |  Current: " + s.currentValves[v]));
        }

        inv.setItem(17, btn(Material.LEVER, "Lock Valves (" + secondsLeft + "s)", NamedTextColor.AQUA,
                "Click when all three valves match their targets."));
    }

    private void finishValveStage(Player player, ActiveCraftSession session, boolean abandoned) {
        if (session.task != null) {
            session.task.cancel();
            session.task = null;
        }
        if (abandoned) {
            session.stage1Score = 0;
        } else {
            int diff = 0;
            for (int i = 0; i < 3; i++) {
                diff += Math.abs(session.currentValves[i] - session.targetValves[i]);
            }
            session.stage1Score = Math.max(0, 100 - diff * 25);
        }
        player.playSound(player.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.6f, 1.2f);
        openStitchStage(player, session);
    }

    private void openStitchStage(Player player, ActiveCraftSession session) {
        TailorHolder holder = new TailorHolder(Screen.STITCH_GAME, session.design.getId(), 0);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Stage 2/2: Seam Stitching (3 Hits)", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        renderStitchBoard(inv, session);

        session.transitioningStage = true;
        player.openInventory(inv);
        session.transitioningStage = false;

        final int[] ticks = {0};
        session.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            ticks[0] += 3;
            if (ticks[0] > 20 * 20) {
                completeCraft(player, session);
                return;
            }
            session.needlePos += session.needleDir;
            if (session.needlePos >= 8) {
                session.needlePos = 8;
                session.needleDir = -1;
            } else if (session.needlePos <= 0) {
                session.needlePos = 0;
                session.needleDir = 1;
            }
            renderStitchBoard(inv, session);
        }, 3L, 3L);
    }

    private void renderStitchBoard(Inventory inv, ActiveCraftSession s) {
        ItemStack bg = btn(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < 27; i++) inv.setItem(i, bg);

        inv.setItem(4, btn(Material.GREEN_STAINED_GLASS_PANE, "Seam Center", NamedTextColor.GREEN,
                "Press Stitch below when the needle hits slot 5 (center)."));

        for (int x = 0; x < 9; x++) {
            Material trackMat;
            String label;
            NamedTextColor col;
            if (x == s.needlePos) {
                trackMat = Material.SHEARS;
                label = "Needle";
                col = NamedTextColor.AQUA;
            } else if (x == 4) {
                trackMat = Material.LIME_STAINED_GLASS_PANE;
                label = "Ideal Seam";
                col = NamedTextColor.GREEN;
            } else if (Math.abs(x - 4) == 1) {
                trackMat = Material.YELLOW_STAINED_GLASS_PANE;
                label = "Close Seam";
                col = NamedTextColor.YELLOW;
            } else {
                trackMat = Material.BLACK_STAINED_GLASS_PANE;
                label = "Off Seam";
                col = NamedTextColor.DARK_GRAY;
            }
            inv.setItem(9 + x, btn(trackMat, label, col));
        }

        inv.setItem(22, btn(Material.LOOM, "Stitch Seam (" + s.stitchesDone + "/3)", NamedTextColor.GOLD,
                "Click when the needle crosses the green center."));
    }

    private void completeCraft(Player player, ActiveCraftSession session) {
        activeSessions.remove(player.getUniqueId());
        if (session.task != null) {
            session.task.cancel();
            session.task = null;
        }
        session.transitioningStage = true;
        player.closeInventory();

        int s1 = Math.max(0, session.stage1Score);
        int s2 = session.stitchesDone == 0 ? 0 : (session.stitchScoreSum / 3);
        int finalQuality;
        if (s1 == 0 && s2 == 0) {
            finalQuality = 0;
        } else {
            double skillAvg = (s1 + s2) / 2.0;
            finalQuality = (int) Math.round(0.30 * session.materialQuality + 0.70 * skillAvg);
            finalQuality = Math.max(1, Math.min(100, finalQuality));
        }

        QualityTier tier = QualityTier.fromScore(finalQuality);
        ClothingDesign d = session.design;
        ItemStack output;

        if (session.masterPatternOutput) {
            int uses = plugin.getConfig().getInt("tailoring.master-copy-limit", 16);
            d.setMasterCount(d.getMasterCount() + 1);
            plugin.getDatabaseManager().saveDesign(d);
            output = plugin.getItemFactory().createMasterPattern(d, Math.max(1, finalQuality), uses, session.infusionIds);
        } else {
            int edition = d.getMintedCount() + 1;
            d.setMintedCount(edition);
            plugin.getDatabaseManager().saveDesign(d);
            String batch = UUID.randomUUID().toString().substring(0, 8);
            output = plugin.getItemFactory().createGarmentItem(
                    d, edition, finalQuality, 100, session.infusionIds, batch, false);
        }

        var leftovers = player.getInventory().addItem(output);
        for (ItemStack drop : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }

        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_WORK_LEATHERWORKER, 0.9f, 1.1f);
        player.sendMessage(Component.text("Finished " + (session.masterPatternOutput ? "Master Pattern: " : "")
                + d.getName() + " at ", NamedTextColor.GREEN)
                .append(Component.text(tier.label() + " (" + finalQuality + "%)", tier.color())));
    }

    // ---- GUI Events ----

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TailorHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof TailorHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        switch (holder.screen) {
            case DESIGNS -> handleDesignsClick(player, holder.page, slot);
            case WORK_ORDER -> handleWorkOrderClick(player, holder.designId, slot);
            case INFUSION_PICKER -> handleInfusionPickerClick(player, holder.designId, slot);
            case PIGMENT_VAT -> handlePigmentClick(player, slot);
            case VALVE_GAME -> handleValveGameClick(player, slot);
            case STITCH_GAME -> handleStitchGameClick(player, slot);
        }
    }

    private void handleDesignsClick(Player player, int page, int slot) {
        List<ClothingDesign> designs = plugin.getDatabaseManager().getTailorableDesignsFor(player.getUniqueId());
        if (slot == 45 && page > 0) {
            openDesignBrowser(player, page - 1);
            return;
        }
        if (slot == 53 && (page + 1) * 36 < designs.size()) {
            openDesignBrowser(player, page + 1);
            return;
        }
        if (slot == 47) {
            openPigmentVat(player);
            return;
        }
        if (slot == 49) {
            steamHeldGarment(player);
            openDesignBrowser(player, page);
            return;
        }
        if (slot == 51) {
            plugin.getGuideManager().openChapter(player, "tailoring");
            return;
        }
        int idx = page * 36 + slot;
        if (slot < 36 && idx < designs.size()) {
            openWorkOrder(player, designs.get(idx));
        }
    }

    private void steamHeldGarment(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        var meta = plugin.getItemFactory().readGarmentMetadata(held);
        if (meta == null) {
            player.sendMessage(Component.text("Hold a worn CitySwag garment in your main hand to steam it.", NamedTextColor.YELLOW));
            return;
        }
        if (meta.condition() >= 100) {
            player.sendMessage(Component.text("That garment is already at 100% Condition.", NamedTextColor.GRAY));
            return;
        }
        ClothingDesign d = plugin.getDatabaseManager().getDesign(meta.designId());
        Material domDye = d != null ? DyeRecipeCalculator.dominantDye(d.getPixels()) : Material.WHITE_DYE;
        int strCost = Math.max(0, plugin.getConfig().getInt("tailoring.steam-repair-string-cost", 2));
        int dyeCost = Math.max(0, plugin.getConfig().getInt("tailoring.steam-repair-dye-cost", 1));

        if (strCost > 0 && !player.getInventory().contains(Material.STRING, strCost)) {
            player.sendMessage(Component.text("Missing " + strCost + "x String to steam this garment.", NamedTextColor.RED));
            return;
        }
        if (dyeCost > 0 && !player.getInventory().contains(domDye, dyeCost)) {
            player.sendMessage(Component.text("Missing " + dyeCost + "x " + NexoHook.formatMaterial(domDye) + " to steam this garment.", NamedTextColor.RED));
            return;
        }

        if (strCost > 0) player.getInventory().removeItem(new ItemStack(Material.STRING, strCost));
        if (dyeCost > 0) player.getInventory().removeItem(new ItemStack(domDye, dyeCost));

        plugin.getItemFactory().updateGarmentCondition(held, 100);
        plugin.getEffectManager().refreshPlayerFit(player);
        player.playSound(player.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.5f);
        player.sendMessage(Component.text("Steamed garment back to 100% Crisp condition.", NamedTextColor.GREEN));
    }

    private void handleWorkOrderClick(Player player, String designId, int slot) {
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design == null) {
            openDesignBrowser(player, 0);
            return;
        }
        switch (slot) {
            case 11 -> openInfusionPicker(player, design);
            case 13 -> startTailoringRun(player, design, false);
            case 15 -> {
                if (!design.isLimitedEdition()) startTailoringRun(player, design, true);
            }
            case 18 -> openDesignBrowser(player, 0);
            case 26 -> plugin.getGuideManager().openChapter(player, "infusions");
        }
    }

    private void handleInfusionPickerClick(Player player, String designId, int slot) {
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design == null) return;
        if (slot == 31) {
            openWorkOrder(player, design);
            return;
        }
        List<InfusionDefinition> all = new ArrayList<>(plugin.getInfusionRegistry().getAll());
        if (slot >= all.size()) return;
        InfusionDefinition clicked = all.get(slot);

        List<String> current = new ArrayList<>(selectedInfusions.getOrDefault(player.getUniqueId(), List.of()));
        int maxSlots = plugin.getConfig().getInt("recipes.max-infusion-slots", 2);
        if (current.contains(clicked.id())) {
            current.remove(clicked.id());
        } else {
            if (current.size() >= maxSlots) {
                player.sendMessage(Component.text("Maximum " + maxSlots + " infusions per garment.", NamedTextColor.RED));
                return;
            }
            current.add(clicked.id());
        }
        selectedInfusions.put(player.getUniqueId(), current);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        openInfusionPicker(player, design);
    }

    private void handlePigmentClick(Player player, int slot) {
        if (slot == 22) {
            openDesignBrowser(player, 0);
            return;
        }
        if (slot >= ALL_DYES.length) return;
        Material dye = ALL_DYES[slot];

        // Count plain (non-Colorfast) dye in inventory
        int plainCount = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (ItemStack s : contents) {
            if (s != null && s.getType() == dye && !plugin.getItemFactory().isAnyCitySwagSpecial(s)) {
                plainCount += s.getAmount();
            }
        }
        if (plainCount < 4 || !player.getInventory().contains(Material.HONEYCOMB, 1)
                || !player.getInventory().contains(Material.QUARTZ, 1)) {
            player.sendMessage(Component.text("Requires 4x plain " + NexoHook.formatMaterial(dye)
                    + ", 1x Honeycomb, and 1x Quartz.", NamedTextColor.RED));
            return;
        }

        // Deduct 4 plain dye + 1 honeycomb + 1 quartz
        int needDye = 4;
        for (int i = 0; i < contents.length && needDye > 0; i++) {
            ItemStack s = contents[i];
            if (s != null && s.getType() == dye && !plugin.getItemFactory().isAnyCitySwagSpecial(s)) {
                int take = Math.min(s.getAmount(), needDye);
                needDye -= take;
                int left = s.getAmount() - take;
                player.getInventory().setItem(i, left <= 0 ? null : s.asQuantity(left));
            }
        }
        player.getInventory().removeItem(new ItemStack(Material.HONEYCOMB, 1), new ItemStack(Material.QUARTZ, 1));

        ItemStack out = plugin.getItemFactory().createColorfastPigment(dye, 4);
        var leftover = player.getInventory().addItem(out);
        leftover.values().forEach(d -> player.getWorld().dropItemNaturally(player.getLocation(), d));
        player.playSound(player.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.7f, 1.4f);
        player.sendMessage(Component.text("Refined 4x Colorfast " + NexoHook.formatMaterial(dye) + ".", NamedTextColor.GREEN));
    }

    private void handleValveGameClick(Player player, int slot) {
        ActiveCraftSession s = activeSessions.get(player.getUniqueId());
        if (s == null) return;

        int[] cols = {2, 4, 6};
        for (int v = 0; v < 3; v++) {
            if (slot == cols[v]) {
                s.currentValves[v] = Math.min(5, s.currentValves[v] + 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
                renderValveBoard(player.getOpenInventory().getTopInventory(), s, s.valveSecondsLeft);
                return;
            }
            if (slot == cols[v] + 18) {
                s.currentValves[v] = Math.max(1, s.currentValves[v] - 1);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
                renderValveBoard(player.getOpenInventory().getTopInventory(), s, s.valveSecondsLeft);
                return;
            }
        }
        if (slot == 17) {
            finishValveStage(player, s, false);
        }
    }

    private void handleStitchGameClick(Player player, int slot) {
        ActiveCraftSession s = activeSessions.get(player.getUniqueId());
        if (s == null || slot != 22) return;

        int dist = Math.abs(s.needlePos - 4);
        int hitScore = switch (dist) {
            case 0 -> 100;
            case 1 -> 80;
            case 2 -> 50;
            case 3 -> 20;
            default -> 0;
        };
        s.stitchScoreSum += hitScore;
        s.stitchesDone++;
        player.playSound(player.getLocation(), Sound.ENTITY_SHEEP_SHEAR, 0.7f, dist == 0 ? 1.5f : 1.0f);

        if (s.stitchesDone >= 3) {
            completeCraft(player, s);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof TailorHolder holder)) return;

        ActiveCraftSession s = activeSessions.get(player.getUniqueId());
        if (s == null || s.transitioningStage) return;

        if (holder.screen == Screen.VALVE_GAME) {
            Bukkit.getScheduler().runTask(plugin, () -> finishValveStage(player, s, true));
        } else if (holder.screen == Screen.STITCH_GAME) {
            Bukkit.getScheduler().runTask(plugin, () -> completeCraft(player, s));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ActiveCraftSession s = activeSessions.remove(event.getPlayer().getUniqueId());
        if (s != null && s.task != null) {
            s.task.cancel();
        }
    }

    public void shutdown() {
        for (ActiveCraftSession s : activeSessions.values()) {
            if (s.task != null) s.task.cancel();
        }
        activeSessions.clear();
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
