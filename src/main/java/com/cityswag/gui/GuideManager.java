package com.cityswag.gui;

import com.cityswag.CitySwagPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Task-first in-game handbook modeled on CitySpices and CityHealth.
 * Cross-linked directly from studio, tailoring, and factory menus.
 */
public final class GuideManager implements Listener {
    private static final int[] STEP_SLOTS = {10, 12, 14, 16, 28, 30, 32};
    private static final Map<Integer, Page> PAGES = buildPages();

    private final CitySwagPlugin plugin;

    private record Page(String id, Material icon, String title, List<String> steps) {}

    private static final class LandingHolder implements InventoryHolder {
        private Inventory inventory;
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    private static final class ChapterHolder implements InventoryHolder {
        private final Page page;
        private final int pageIndex;
        private Inventory inventory;
        ChapterHolder(Page page, int pageIndex) { this.page = page; this.pageIndex = pageIndex; }
        @Override public @NotNull Inventory getInventory() { return inventory; }
    }

    public GuideManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        LandingHolder holder = new LandingHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Clothing Handbook", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        ItemStack pane = card(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);

        inv.setItem(4, card(Material.BOOK,
                ni(Component.text("CitySwag Handbook", NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true)),
                List.of(
                        ni(Component.text("Design pixel textures on an easel, tailor pieces at", NamedTextColor.GRAY)),
                        ni(Component.text("a Loom, or mass-produce lines in a Barrel-Loom factory.", NamedTextColor.GRAY)),
                        ni(Component.text("Select a topic below.", NamedTextColor.YELLOW))
                )));

        PAGES.forEach((slot, page) -> inv.setItem(slot, card(page.icon(),
                ni(Component.text(page.title(), NamedTextColor.AQUA)),
                List.of(ni(Component.text("Click to read.", NamedTextColor.GRAY))))));

        inv.setItem(21, card(Material.WRITABLE_BOOK,
                ni(Component.text("Your Drafts", NamedTextColor.GREEN)),
                List.of(ni(Component.text("Open your saved drafts.", NamedTextColor.GRAY)))));

        inv.setItem(23, card(Material.PAINTING,
                ni(Component.text("Lookbook", NamedTextColor.LIGHT_PURPLE)),
                List.of(ni(Component.text("Browse approved server clothing.", NamedTextColor.GRAY)))));

        player.openInventory(inv);
    }

    public void openChapter(Player player, String id) {
        for (Page p : PAGES.values()) {
            if (p.id().equalsIgnoreCase(id)) {
                openPage(player, p, 0);
                return;
            }
        }
        open(player);
    }

    private void openPage(Player player, Page page, int index) {
        int totalPages = pageCount(page);
        ChapterHolder holder = new ChapterHolder(page, index);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text(page.title(), NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        ItemStack pane = card(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);

        inv.setItem(4, card(page.icon(),
                ni(Component.text(page.title(), NamedTextColor.GOLD).decoration(TextDecoration.BOLD, true)),
                List.of(ni(Component.text("Page " + (index + 1) + " of " + totalPages, NamedTextColor.GRAY)))));

        int first = index * STEP_SLOTS.length;
        for (int offset = 0; offset < STEP_SLOTS.length && first + offset < page.steps().size(); offset++) {
            int stepNumber = first + offset + 1;
            inv.setItem(STEP_SLOTS[offset], card(Material.PAPER,
                    ni(Component.text("Step " + stepNumber, NamedTextColor.AQUA)),
                    wrap(page.steps().get(first + offset))));
        }

        if (index > 0) {
            inv.setItem(45, card(Material.ARROW, ni(Component.text("Previous Page", NamedTextColor.YELLOW)), List.of()));
        }
        inv.setItem(49, card(Material.BARRIER, ni(Component.text("Back to Handbook", NamedTextColor.RED)), List.of()));
        if (index + 1 < totalPages) {
            inv.setItem(53, card(Material.ARROW, ni(Component.text("Next Page", NamedTextColor.YELLOW)), List.of()));
        }

        player.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof LandingHolder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            int slot = event.getRawSlot();
            if (slot == 21) {
                plugin.getMenuManager().openDraftsMenu(player);
                return;
            }
            if (slot == 23) {
                plugin.getMenuManager().openLookbook(player, 0, true);
                return;
            }
            Page page = PAGES.get(slot);
            if (page != null) openPage(player, page, 0);
            return;
        }

        if (top.getHolder() instanceof ChapterHolder holder) {
            event.setCancelled(true);
            if (!(event.getWhoClicked() instanceof Player player)) return;
            int slot = event.getRawSlot();
            int total = pageCount(holder.page);
            if (slot == 49) open(player);
            else if (slot == 45 && holder.pageIndex > 0) openPage(player, holder.page, holder.pageIndex - 1);
            else if (slot == 53 && holder.pageIndex + 1 < total) openPage(player, holder.page, holder.pageIndex + 1);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof LandingHolder || top.getHolder() instanceof ChapterHolder) {
            event.setCancelled(true);
        }
    }

    private static int pageCount(Page page) {
        return Math.max(1, (page.steps().size() + STEP_SLOTS.length - 1) / STEP_SLOTS.length);
    }

    private static List<Component> wrap(String text) {
        List<Component> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!cur.isEmpty() && cur.length() + word.length() + 1 > 44) {
                lines.add(ni(Component.text(cur.toString(), NamedTextColor.GRAY)));
                cur.setLength(0);
            }
            if (!cur.isEmpty()) cur.append(' ');
            cur.append(word);
        }
        if (!cur.isEmpty()) lines.add(ni(Component.text(cur.toString(), NamedTextColor.GRAY)));
        return lines;
    }

    private static ItemStack card(Material mat, Component title, List<Component> lore) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(title);
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component ni(Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }

    private static Map<Integer, Page> buildPages() {
        Map<Integer, Page> m = new LinkedHashMap<>();
        m.put(9, new Page("start", Material.COMPASS, "1. Quick Start", List.of(
                "Run /swag easel to get a Design Easel, then right-click the top of any floor block to set it up.",
                "Right-click the standing easel and pick a blank garment or starter silhouette to sit down and paint.",
                "Hold Right-Click to paint smooth strokes on the left canvas. The right panel shows a live Front and Back mannequin preview.",
                "Press Shift to stand up and save your draft, or click the emerald in slot 9 to submit it.",
                "Sneak-right-click an unregistered Loom to tailor single pieces or create a 16-use Master Pattern.",
                "Load a Master Pattern into a Barrel - Loom - Barrel factory line to automate larger runs.",
                "Finished textures appear in-game as soon as the next Nexo pack sync runs."
        )));
        m.put(10, new Page("studio", Material.FEATHER, "2. Drawing Studio", List.of(
                "Sitting at an easel backs up your inventory and places studio tools on your hotbar.",
                "A live white cursor box tracks the exact pixel under your crosshair. Hold Right-Click to paint continuous strokes.",
                "Left-click any painted pixel to pick its color with the eyedropper. Press Q (drop item) to undo your last stroke.",
                "Hold the Blaze Rod (slot 4) and left-click the air to switch between Line, Outline Box, and Filled Box.",
                "For Line and Box tools, right-click once to set the blue corner marker, then right-click a second pixel in the same panel.",
                "Right-click the Amethyst Shard (slot 7) to toggle horizontal symmetry.",
                "Save custom brand colors with /swag colors set #HEX <name>. Saved colors appear at the bottom of the palette menu.",
                "Press Shift (or disconnect) at any time to stand up, save your draft, and restore your inventory."
        )));
        m.put(11, new Page("moderation", Material.SPYGLASS, "3. Drafts & Moderation", List.of(
                "You can keep up to 5 unfinished drafts at once (/swag drafts). Delete old drafts if your slots are full.",
                "At least 25% of the garment's primary front and back panels must be painted before submitting.",
                "Set the garment name, brand, collection, and optional Limited Edition cap before submitting.",
                "Pending designs wait in the moderation queue until staff inspect and approve them.",
                "If a moderator returns a submission for revision, it moves back to your Drafts intact so you can adjust it.",
                "Once a single garment or Master Pattern is tailored from an approved design, its pixels and edition cap lock permanently."
        )));
        m.put(12, new Page("dyes", Material.RED_DYE, "4. Proportional Dyes", List.of(
                "Every garment requires 8 dyes divided in proportion to the colors you painted on its canvas.",
                "Colors are matched perceptually to the 16 Minecraft dyes. Any color covering at least 5% of the garment requires at least 1 dye.",
                "Example: a jacket painted 60% crimson, 25% off-white, and 15% black requires 5 Red Dye, 2 White Dye, and 1 Black Dye.",
                "Standard vanilla dyes contribute a 60% material score.",
                "At a Tailoring Loom, you can refine vanilla dyes with Honeycomb and Quartz into Colorfast Pigments (95% material score).",
                "Tailoring and factory lines use Colorfast Pigments first when present, then fall back to standard vanilla dyes."
        )));
        m.put(13, new Page("tailoring", Material.LOOM, "5. Tailoring Loom", List.of(
                "Sneak-right-click any unregistered Loom to open the Tailoring Bench. Normal right-click still opens the vanilla Loom.",
                "Select an approved design belonging to you or a brand that has trusted you (/swag brand).",
                "Check the ingredient card: green lines are in your inventory, red lines show what is still missing.",
                "Tailoring runs two short checks: Dye & Tension Valves followed by Seam Stitching.",
                "Final quality combines 30% material grade and 70% minigame accuracy across five tiers: Ruined, Rough, Standard, Refined, and Prime.",
                "Limited Edition pieces (#1/25) must be hand-tailored one at a time.",
                "Unlimited designs can also be tailored into a 16-use Master Pattern for factory production."
        )));
        m.put(14, new Page("infusions", Material.PRISMARINE_CRYSTALS, "6. Functional Infusions", List.of(
                "During tailoring, you can attach up to 2 functional infusions to a garment or Master Pattern.",
                "Each infusion consumes a specific Nexo item (such as Icefish or Gemfish) or vanilla material per piece.",
                "Infusion strength scales from Rough (1%) up to Prime (100%). Ruined pieces (0%) grant no infusion effect.",
                "Master Patterns lock in their chosen infusions: every factory run requires those same infusion items in the input barrel.",
                "Wearing 4 pieces from the same Brand and Collection grants a +10% synergy bonus to active infusions.",
                "Cargo Rigging adds persistent pocket slots accessible with /swag pockets while wearing the piece."
        )));
        m.put(15, new Page("factory", Material.BARREL, "7. Factory Lines", List.of(
                "Place Barrel - Loom - Barrel in a straight horizontal row (facing north, south, east, or west).",
                "Look at the center Loom and run /swag factory add, then right-click the Loom to open the line dashboard.",
                "Click Calibrate and complete the tension check to unlock 8 automated runs.",
                "Load the input barrel with 1 Master Pattern, plain leather armor, string, the 8 proportional dyes, and any locked infusion items.",
                "Hoppers can feed the input barrel and pull finished clothes from the output barrel.",
                "Each started batch uses 1 charge from the Master Pattern. Factory outputs cannot be used as new Master Patterns.",
                "Factory quality is capped by the Master Pattern's quality ceiling: min(Master, 70% Calibration + 30% Materials)."
        )));
        m.put(16, new Page("condition", Material.SHEARS, "8. Condition & Care", List.of(
                "Custom garments never shatter when damaged. Instead, combat and hazards lower Condition from 100% down to 0%.",
                "Refined and Prime garments lose Condition up to twice as slowly as Rough garments.",
                "At 50-100% (Crisp), infusions and custom defense work at full strength.",
                "At 15-49% (Worn), infusions operate at half strength. Below 15% (Tattered), bonuses pause until the piece is steamed.",
                "Sneak-right-click a Loom and select Steam & Repair while holding a worn garment, 2 String, and 1 matching dye to restore 100% Condition."
        )));
        m.put(17, new Page("commands", Material.NAME_TAG, "9. Brands & Commands", List.of(
                "/swag - open the main hub.",
                "/swag guide - open this handbook.",
                "/swag easel - receive a placeable Design Easel.",
                "/swag drafts - manage saved drafts.",
                "/swag lookbook - browse and rate approved designs.",
                "/swag pockets - open Cargo Rigging pockets on worn gear.",
                "/swag colors set #HEX <name> - save a custom brand color.",
                "/swag brand trust <player> - allow a tailor to craft and pull Master Patterns for your designs.",
                "/swag factory add|remove|status - manage Barrel-Loom-Barrel factory lines."
        )));
        return Map.copyOf(m);
    }
}
