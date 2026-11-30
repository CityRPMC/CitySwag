package com.cityswag.gui;

import com.cityswag.CitySwagPlugin;
import com.cityswag.hook.NexoHook;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DesignStatus;
import com.cityswag.model.GarmentTemplate;
import com.cityswag.recipe.DyeRecipeCalculator;
import com.cityswag.studio.PaletteUtil;
import com.cityswag.studio.StudioSession;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.jetbrains.annotations.NotNull;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Studio, Drafts, Moderation, Palette, and Lookbook chest menus.
 * All menus cross-link to /swag guide so players never need to memorize commands.
 */
public class MenuManager implements Listener {
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    private final CitySwagPlugin plugin;
    private final Map<UUID, ChatPrompt> activePrompts = new ConcurrentHashMap<>();

    private enum MenuType {
        MAIN_HUB,
        TEMPLATE_PICKER,
        COLOR_PALETTE,
        DRAFTS,
        EDIT_DRAFT,
        PUBLISH,
        MODERATION,
        LOOKBOOK
    }

    private enum PromptKind { HEX_COLOR, DESIGN_NAME, BRAND_NAME, COLLECTION_NAME, EDITION_CAP }

    private record ChatPrompt(PromptKind kind, String designId) {}

    private static final class SwagMenuHolder implements InventoryHolder {
        final MenuType type;
        final String contextId;
        final int page;
        final boolean sortByRating;
        Inventory inventory;

        SwagMenuHolder(MenuType type, String contextId, int page, boolean sortByRating) {
            this.type = type;
            this.contextId = contextId;
            this.page = page;
            this.sortByRating = sortByRating;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public MenuManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    // ---- 1. Main Hub (/swag) ----

    public void openMainHub(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.MAIN_HUB, null, 0, true);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("CitySwag", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        int rating = plugin.getDatabaseManager().getDesignerRating(player.getUniqueId());
        int minted = plugin.getDatabaseManager().getDesignerMintedTotal(player.getUniqueId());

        inv.setItem(10, button(Material.ITEM_FRAME, "Get Design Easel", NamedTextColor.GOLD,
                "Receive an easel to place on a wall",
                "and start painting clothing textures."));

        inv.setItem(12, button(Material.WRITABLE_BOOK, "Drafts", NamedTextColor.AQUA,
                "View, edit, submit, or clear your",
                "unfinished clothing drafts."));

        inv.setItem(14, button(Material.PAINTING, "Lookbook", NamedTextColor.LIGHT_PURPLE,
                "Browse approved clothing across the server,",
                "check dye recipes, and rate designers."));

        inv.setItem(16, button(Material.BOOK, "Clothing Handbook", NamedTextColor.GREEN,
                "Step-by-step instructions for easels,",
                "proportional dyes, tailoring, and factories."));

        inv.setItem(20, button(Material.CHEST, "Cargo Pockets", NamedTextColor.YELLOW,
                "Open extra pocket storage granted by",
                "worn Cargo Rigging garments."));

        inv.setItem(22, button(Material.NAME_TAG, "Designer Profile", NamedTextColor.WHITE,
                "Net Rating: " + (rating >= 0 ? "+" + rating : rating),
                "Pieces Produced: " + minted));

        if (player.hasPermission("cityswag.moderator") || player.hasPermission("cityswag.admin")) {
            int pending = plugin.getDatabaseManager().getPendingModeration().size();
            inv.setItem(24, button(Material.SPYGLASS, "Moderation Queue (" + pending + ")", NamedTextColor.RED,
                    "Inspect pending designs on a 3D mannequin,",
                    "approve to Nexo, or return for revision."));
        }

        player.openInventory(inv);
    }

    // ---- 2. Template Picker ----

    public void openTemplatePicker(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.TEMPLATE_PICKER, null, 0, true);
        Inventory inv = Bukkit.createInventory(holder, 36, Component.text("Choose Garment Template", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        GarmentTemplate[] templates = GarmentTemplate.values();
        for (int i = 0; i < templates.length && i < 27; i++) {
            GarmentTemplate t = templates[i];
            inv.setItem(i, button(t.getIcon(), t.getDisplayName(), NamedTextColor.GOLD,
                    "Slot: " + t.getSlot().getDisplayName(),
                    t.getDescription(),
                    "Click to start a new draft."));
        }

        inv.setItem(30, button(Material.WRITABLE_BOOK, "Resume Saved Draft", NamedTextColor.AQUA,
                "Continue editing one of your saved drafts."));
        inv.setItem(32, button(Material.BOOK, "Studio Guide", NamedTextColor.GREEN,
                "Read how easel tools, symmetry, and Q-undo work."));

        player.openInventory(inv);
    }

    // ---- 3. Color Palette & Saved Brand Colors ----

    public void openColorPalette(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.COLOR_PALETTE, null, 0, true);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("Color Palette", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        List<PaletteUtil.Swatch> swatches = PaletteUtil.SWATCHES;
        for (int i = 0; i < swatches.size() && i < 36; i++) {
            PaletteUtil.Swatch sw = swatches.get(i);
            inv.setItem(i, dyedSwatch(sw.name(), sw.rgb(), sw.hex()));
        }

        Map<String, Integer> saved = plugin.getDatabaseManager().getSavedColors(player.getUniqueId());
        int idx = 36;
        for (Map.Entry<String, Integer> entry : saved.entrySet()) {
            if (idx >= 45) break;
            inv.setItem(idx++, dyedSwatch("Saved: " + entry.getKey(), entry.getValue(), PaletteUtil.toHex(entry.getValue())));
        }

        inv.setItem(49, button(Material.NAME_TAG, "Enter Custom #HEX Color", NamedTextColor.LIGHT_PURPLE,
                "Click and type any #RRGGBB code in chat.",
                "Tip: /swag colors set #HEX <name> saves brand colors."));

        player.openInventory(inv);
    }

    private ItemStack dyedSwatch(String label, int rgb, String hex) {
        ItemStack item = new ItemStack(Material.LEATHER_CHESTPLATE);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(rgb & 0xFFFFFF));
        meta.displayName(ni(Component.text(label, TextColor.color(rgb & 0xFFFFFF)).decoration(TextDecoration.BOLD, true)));
        meta.lore(List.of(
                ni(Component.text(hex, NamedTextColor.GRAY)),
                ni(Component.text("Click to select.", NamedTextColor.YELLOW))
        ));
        meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    // ---- 4. Drafts & Edit Draft ----

    public void openDraftsMenu(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.DRAFTS, null, 0, true);
        List<ClothingDesign> drafts = plugin.getDatabaseManager().getDraftsByPlayer(player.getUniqueId());
        int maxSlots = plugin.getStudioManager().getMaxDraftSlots(player);

        Inventory inv = Bukkit.createInventory(holder, 36,
                Component.text("Drafts (" + drafts.size() + "/" + maxSlots + ")", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        for (int i = 0; i < drafts.size() && i < 27; i++) {
            ClothingDesign d = drafts.get(i);
            ItemStack icon = new ItemStack(d.getSlot().getLeatherMaterial());
            LeatherArmorMeta meta = (LeatherArmorMeta) icon.getItemMeta();
            meta.setColor(Color.fromRGB(d.getPrimaryColorRgb()));
            meta.displayName(ni(Component.text(d.getName(), TextColor.color(d.getPrimaryColorRgb())).decoration(TextDecoration.BOLD, true)));
            int cov = (int) Math.round(d.computeUvCoverage() * 100.0);
            meta.lore(List.of(
                    ni(Component.text("Slot: " + d.getSlot().getDisplayName() + " · Coverage: " + cov + "%", NamedTextColor.GRAY)),
                    ni(Component.text("Last edited: " + DATE_FMT.format(new Date(d.getUpdatedAt())), NamedTextColor.DARK_GRAY)),
                    Component.empty(),
                    ni(Component.text("Click to manage this draft.", NamedTextColor.YELLOW))
            ));
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        inv.setItem(31, button(Material.ARROW, "Back", NamedTextColor.YELLOW));
        inv.setItem(35, button(Material.BOOK, "Drafts Guide", NamedTextColor.GREEN, "Read how drafts and moderation work."));
        player.openInventory(inv);
    }

    public void openEditDraftMenu(Player player, ClothingDesign draft) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.EDIT_DRAFT, draft.getId(), 0, true);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Draft: " + draft.getName(), NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, button(Material.FEATHER, "Edit on Easel", NamedTextColor.AQUA,
                "Requires right-clicking a placed Design Easel first."));
        inv.setItem(12, button(Material.EMERALD, "Submit / Publish", NamedTextColor.GREEN,
                "Configure name, brand, edition cap, and submit."));
        inv.setItem(14, button(Material.SPONGE, "Clear Canvas", NamedTextColor.YELLOW,
                "Wipes all pixels on this draft so you can start fresh."));
        inv.setItem(16, button(Material.BARRIER, "Delete Draft", NamedTextColor.RED,
                "Permanently removes this draft and frees its slot."));
        inv.setItem(22, button(Material.ARROW, "Back to Drafts", NamedTextColor.GRAY));

        player.openInventory(inv);
    }

    // ---- 5. Publish & Submit Menu ----

    public void openPublishMenu(Player player, ClothingDesign design) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.PUBLISH, design.getId(), 0, true);
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("Submit Design", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;
        fillBorder(inv, Material.GRAY_STAINED_GLASS_PANE);

        inv.setItem(10, button(Material.NAME_TAG, "Name: " + design.getName(), NamedTextColor.AQUA,
                "Click to set garment name."));
        inv.setItem(11, button(Material.GOLD_INGOT, "Brand: " + design.getBrand(), NamedTextColor.GOLD,
                "Click to set fashion brand."));
        inv.setItem(12, button(Material.PAINTING, "Collection: " + design.getCollection(), NamedTextColor.YELLOW,
                "Click to set collection / season."));
        inv.setItem(13, button(Material.AMETHYST_SHARD,
                "Editions: " + (design.isLimitedEdition() ? design.getMaxEditions() + " (Hand-Tailored Only)" : "Unlimited (Factory Eligible)"),
                NamedTextColor.LIGHT_PURPLE,
                "Click to set max copies (0 = Unlimited)."));

        inv.setItem(14, button(Material.ARMOR_STAND, "Test Fit (Real Armor)", NamedTextColor.GOLD,
                "Loads a tiny private preview pack for just you",
                "and equips the real final armor on an Armor Stand.",
                "Shortcut while painting: press F (Swap Hands)."));
        inv.setItem(15, button(Material.WRITABLE_BOOK, "Save Draft & Close", NamedTextColor.GRAY,
                "Keep as an unpublished draft."));
        inv.setItem(22, button(Material.SPYGLASS, "Live 3D Web Preview", NamedTextColor.AQUA,
                "Sends a clickable link to a live 3D Minecraft",
                "player viewer that updates as you paint."));

        double minCov = plugin.getConfig().getDouble("studio.minimum-uv-coverage", 0.25);
        double curCov = design.computeUvCoverage();
        int totalDyes = plugin.getConfig().getInt("recipes.dye-count." + design.getSlot().getId(), 8);
        double accent = plugin.getConfig().getDouble("recipes.accent-guarantee-threshold", 0.05);
        Map<Material, Integer> dyes = DyeRecipeCalculator.calculate(design.getPixels(), totalDyes, accent);

        List<String> submitLore = new ArrayList<>();
        submitLore.add("UV Coverage: " + (int) Math.round(curCov * 100) + "% (minimum " + (int) Math.round(minCov * 100) + "%)");
        submitLore.add("Computed " + totalDyes + "-Dye Recipe:");
        for (Map.Entry<Material, Integer> e : dyes.entrySet()) {
            submitLore.add(" · " + e.getValue() + "x " + NexoHook.formatMaterial(e.getKey()));
        }
        boolean bypass = !plugin.getConfig().getBoolean("moderation.enabled", true)
                || player.hasPermission("cityswag.moderation.bypass");
        submitLore.add(bypass ? "Approves immediately and stages to Nexo." : "Submits to staff moderation queue.");

        inv.setItem(16, button(curCov >= minCov ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                curCov >= minCov ? (bypass ? "Publish Blueprint" : "Submit for Moderation") : "Locked: Paint More Coverage",
                curCov >= minCov ? NamedTextColor.GREEN : NamedTextColor.RED,
                submitLore.toArray(new String[0])));

        player.openInventory(inv);
    }

    // ---- 6. Staff Moderation Queue (/swag moderate) ----

    public void openModerationMenu(Player player, int page) {
        List<ClothingDesign> pending = plugin.getDatabaseManager().getPendingModeration();
        int totalPages = Math.max(1, (pending.size() + 44) / 45);
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SwagMenuHolder holder = new SwagMenuHolder(MenuType.MODERATION, null, safePage, true);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("Moderation Queue · " + (safePage + 1) + "/" + totalPages, NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        int start = safePage * 45;
        for (int i = 0; i < 45 && start + i < pending.size(); i++) {
            ClothingDesign d = pending.get(start + i);
            ItemStack item = new ItemStack(d.getSlot().getLeatherMaterial());
            LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
            meta.setColor(Color.fromRGB(d.getPrimaryColorRgb()));
            meta.displayName(ni(Component.text(d.getName(), TextColor.color(d.getPrimaryColorRgb())).decoration(TextDecoration.BOLD, true)));
            meta.lore(List.of(
                    ni(Component.text("Designer: " + d.getDesignerName(), NamedTextColor.WHITE)),
                    ni(Component.text("Brand: " + d.getBrand() + " · " + d.getCollection(), NamedTextColor.GOLD)),
                    ni(Component.text("Slot: " + d.getSlot().getDisplayName() + " · ID: " + d.getId(), NamedTextColor.GRAY)),
                    ni(Component.text("Submitted: " + DATE_FMT.format(new Date(d.getUpdatedAt())), NamedTextColor.DARK_GRAY)),
                    Component.empty(),
                    ni(Component.text("Left-click: Preview on 3D Mannequin", NamedTextColor.AQUA)),
                    ni(Component.text("Right-click: Approve & Export to Nexo", NamedTextColor.GREEN)),
                    ni(Component.text("Shift-right-click: Return to Designer Drafts", NamedTextColor.YELLOW))
            ));
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }

        if (safePage > 0) inv.setItem(45, button(Material.ARROW, "Previous Page", NamedTextColor.YELLOW));
        inv.setItem(49, button(Material.BARRIER, "Back", NamedTextColor.RED));
        if (safePage + 1 < totalPages) inv.setItem(53, button(Material.ARROW, "Next Page", NamedTextColor.YELLOW));

        player.openInventory(inv);
    }

    // ---- 7. Physical-Economy Lookbook (/swag lookbook) ----

    public void openLookbook(Player player, int page, boolean sortByRating) {
        List<ClothingDesign> approved = new ArrayList<>(plugin.getDatabaseManager().getApprovedDesigns());
        if (!sortByRating) {
            approved.sort(Comparator.comparingLong(ClothingDesign::getCreatedAt).reversed());
        }
        int totalPages = Math.max(1, (approved.size() + 44) / 45);
        int safePage = Math.max(0, Math.min(page, totalPages - 1));

        SwagMenuHolder holder = new SwagMenuHolder(MenuType.LOOKBOOK, null, safePage, sortByRating);
        Inventory inv = Bukkit.createInventory(holder, 54,
                Component.text("Lookbook · " + (safePage + 1) + "/" + totalPages, NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        int start = safePage * 45;
        for (int i = 0; i < 45 && start + i < approved.size(); i++) {
            ClothingDesign d = approved.get(start + i);
            ItemStack icon = new ItemStack(d.getSlot().getLeatherMaterial());
            LeatherArmorMeta meta = (LeatherArmorMeta) icon.getItemMeta();
            meta.setColor(Color.fromRGB(d.getPrimaryColorRgb()));
            meta.displayName(ni(Component.text(d.getName(), TextColor.color(d.getPrimaryColorRgb())).decoration(TextDecoration.BOLD, true)));

            int totalDyes = plugin.getConfig().getInt("recipes.dye-count." + d.getSlot().getId(), 8);
            double accent = plugin.getConfig().getDouble("recipes.accent-guarantee-threshold", 0.05);
            Map<Material, Integer> dyes = DyeRecipeCalculator.calculate(d.getPixels(), totalDyes, accent);

            List<Component> lore = new ArrayList<>();
            lore.add(ni(Component.text(d.getBrand() + " · " + d.getCollection(), NamedTextColor.GOLD)));
            lore.add(ni(Component.text("Designer: " + d.getDesignerName(), NamedTextColor.WHITE)));
            String ed = d.isLimitedEdition()
                    ? d.getMintedCount() + " / " + d.getMaxEditions() + " tailored (Limited)"
                    : d.getMintedCount() + " produced";
            lore.add(ni(Component.text("Supply: " + ed, NamedTextColor.GRAY)));
            lore.add(ni(Component.text("Rating: " + (d.getNetRating() >= 0 ? "+" : "") + d.getNetRating()
                    + " (" + d.getLikes() + " up / " + d.getDislikes() + " down)", NamedTextColor.AQUA)));

            StringBuilder dyeLine = new StringBuilder("Dyes: ");
            boolean first = true;
            for (Map.Entry<Material, Integer> e : dyes.entrySet()) {
                if (!first) dyeLine.append(", ");
                first = false;
                dyeLine.append(e.getValue()).append("x ").append(NexoHook.formatMaterial(e.getKey()).replace(" Dye", ""));
            }
            lore.add(ni(Component.text(dyeLine.toString(), NamedTextColor.DARK_GRAY)));
            lore.add(Component.empty());
            lore.add(ni(Component.text("Left-click: Upvote  |  Right-click: Downvote", NamedTextColor.YELLOW)));
            lore.add(ni(Component.text("Purchase finished garments from player shops.", NamedTextColor.DARK_GRAY)));

            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        if (safePage > 0) inv.setItem(45, button(Material.ARROW, "Previous Page", NamedTextColor.YELLOW));
        inv.setItem(47, button(Material.HOPPER,
                "Sort: " + (sortByRating ? "Top Rated" : "Newest"),
                NamedTextColor.AQUA, "Click to switch sort order."));
        inv.setItem(49, button(Material.BARRIER, "Back", NamedTextColor.RED));
        inv.setItem(51, button(Material.BOOK, "Clothing Handbook", NamedTextColor.GREEN));
        if (safePage + 1 < totalPages) inv.setItem(53, button(Material.ARROW, "Next Page", NamedTextColor.YELLOW));

        player.openInventory(inv);
    }

    // ---- Click & Drag Routing ----

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SwagMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getView().getTopInventory().getHolder() instanceof SwagMenuHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

        switch (holder.type) {
            case MAIN_HUB -> handleMainHub(player, slot);
            case TEMPLATE_PICKER -> handleTemplateClick(player, slot);
            case COLOR_PALETTE -> handlePaletteClick(player, slot);
            case DRAFTS -> handleDraftsClick(player, slot);
            case EDIT_DRAFT -> handleEditDraftClick(player, holder.contextId, slot);
            case PUBLISH -> handlePublishClick(player, holder.contextId, slot);
            case MODERATION -> handleModerationClick(player, holder.page, slot, event.isLeftClick(), event.isRightClick(), event.isShiftClick());
            case LOOKBOOK -> handleLookbookClick(player, holder.page, holder.sortByRating, slot, event.isLeftClick());
        }
    }

    private void handleMainHub(Player player, int slot) {
        switch (slot) {
            case 10 -> {
                if (!player.hasPermission("cityswag.draw")) {
                    player.sendMessage(Component.text("You don't have permission to use Design Easels.", NamedTextColor.RED));
                    return;
                }
                player.closeInventory();
                player.getInventory().addItem(plugin.getItemFactory().createEaselItem());
                player.sendMessage(Component.text("Received a Design Easel. Place it on a wall to begin.", NamedTextColor.GREEN));
            }
            case 12 -> openDraftsMenu(player);
            case 14 -> openLookbook(player, 0, true);
            case 16 -> plugin.getGuideManager().open(player);
            case 20 -> {
                player.closeInventory();
                plugin.getEffectManager().openCargoPockets(player);
            }
            case 24 -> {
                if (player.hasPermission("cityswag.moderator") || player.hasPermission("cityswag.admin")) {
                    openModerationMenu(player, 0);
                }
            }
        }
    }

    private void handleTemplateClick(Player player, int slot) {
        if (slot == 30) {
            openDraftsMenu(player);
            return;
        }
        if (slot == 32) {
            plugin.getGuideManager().openChapter(player, "studio");
            return;
        }

        var easel = plugin.getStudioManager().getPendingEasel(player);
        if (easel == null) {
            player.closeInventory();
            player.sendMessage(Component.text("Easel is no longer available.", NamedTextColor.RED));
            return;
        }

        List<ClothingDesign> existingDrafts = plugin.getDatabaseManager().getDraftsByPlayer(player.getUniqueId());
        int maxDrafts = plugin.getStudioManager().getMaxDraftSlots(player);
        if (existingDrafts.size() >= maxDrafts) {
            player.sendMessage(Component.text("Draft limit reached (" + maxDrafts + "). Submit or delete a draft in /swag drafts.", NamedTextColor.RED));
            return;
        }

        GarmentTemplate[] templates = GarmentTemplate.values();
        if (slot < templates.length) {
            ClothingDesign draft = plugin.getStudioManager().createNewDraft(player, templates[slot]);
            plugin.getStudioManager().clearPendingEasel(player);
            player.closeInventory();
            plugin.getStudioManager().startSession(player, easel, draft);
        }
    }

    private void handlePaletteClick(Player player, int slot) {
        StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
        if (session == null) {
            player.closeInventory();
            return;
        }
        if (slot == 49) {
            promptChat(player, PromptKind.HEX_COLOR, session.getDesign().getId(), "Type a #RRGGBB hex color in chat (or 'cancel'):");
            return;
        }
        if (slot < PaletteUtil.SWATCHES.size()) {
            PaletteUtil.Swatch sw = PaletteUtil.SWATCHES.get(slot);
            session.setActiveColorRgb(sw.rgb());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            player.closeInventory();
            return;
        }
        if (slot >= 36 && slot < 45) {
            List<Map.Entry<String, Integer>> saved = new ArrayList<>(
                    plugin.getDatabaseManager().getSavedColors(player.getUniqueId()).entrySet());
            int idx = slot - 36;
            if (idx < saved.size()) {
                int rgb = saved.get(idx).getValue();
                session.setActiveColorRgb(rgb);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                player.closeInventory();
            }
        }
    }

    private void handleDraftsClick(Player player, int slot) {
        if (slot == 31) {
            openMainHub(player);
            return;
        }
        if (slot == 35) {
            plugin.getGuideManager().openChapter(player, "moderation");
            return;
        }
        List<ClothingDesign> drafts = plugin.getDatabaseManager().getDraftsByPlayer(player.getUniqueId());
        if (slot < drafts.size()) {
            openEditDraftMenu(player, drafts.get(slot));
        }
    }

    private void handleEditDraftClick(Player player, String designId, int slot) {
        ClothingDesign draft = plugin.getDatabaseManager().getDesign(designId);
        if (draft == null || draft.getStatus() != DesignStatus.DRAFT) {
            openDraftsMenu(player);
            return;
        }
        switch (slot) {
            case 10 -> {
                var easel = plugin.getStudioManager().getPendingEasel(player);
                if (easel == null) {
                    player.closeInventory();
                    player.sendMessage(Component.text("Right-click a placed Design Easel first, then pick Resume Saved Draft.", NamedTextColor.YELLOW));
                    return;
                }
                plugin.getStudioManager().clearPendingEasel(player);
                player.closeInventory();
                plugin.getStudioManager().startSession(player, easel, draft);
            }
            case 12 -> openPublishMenu(player, draft);
            case 14 -> {
                draft.clearPixels();
                plugin.getDatabaseManager().saveDesign(draft);
                player.sendMessage(Component.text("Cleared pixels on '" + draft.getName() + "'.", NamedTextColor.YELLOW));
                openEditDraftMenu(player, draft);
            }
            case 16 -> {
                plugin.getDatabaseManager().deleteDesign(draft.getId());
                player.sendMessage(Component.text("Deleted draft '" + draft.getName() + "'.", NamedTextColor.GRAY));
                openDraftsMenu(player);
            }
            case 22 -> openDraftsMenu(player);
        }
    }

    private void handlePublishClick(Player player, String designId, int slot) {
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design == null) {
            player.closeInventory();
            return;
        }

        switch (slot) {
            case 10 -> promptChat(player, PromptKind.DESIGN_NAME, designId, "Enter garment name in chat (or 'cancel'):");
            case 11 -> promptChat(player, PromptKind.BRAND_NAME, designId, "Enter brand name in chat (or 'cancel'):");
            case 12 -> promptChat(player, PromptKind.COLLECTION_NAME, designId, "Enter collection name in chat (or 'cancel'):");
            case 13 -> promptChat(player, PromptKind.EDITION_CAP, designId, "Enter max Limited Edition count (0 for Unlimited, or 'cancel'):");
            case 14 -> {
                player.closeInventory();
                if (plugin.getStudioManager().isInStudio(player.getUniqueId())) {
                    plugin.getStudioManager().triggerTestFit(player);
                } else {
                    player.sendMessage(Component.text("Sit at a Design Easel to run an in-game Test Fit preview.", NamedTextColor.YELLOW));
                }
            }
            case 22 -> {
                player.closeInventory();
                plugin.getStudioManager().sendLiveWebPreviewLink(player, design);
            }
            case 15 -> {
                player.closeInventory();
                if (plugin.getStudioManager().isInStudio(player.getUniqueId())) {
                    plugin.getStudioManager().endSession(player.getUniqueId(), true);
                } else {
                    plugin.getDatabaseManager().saveDesign(design);
                }
                player.sendMessage(Component.text("Draft saved.", NamedTextColor.GREEN));
            }
            case 16 -> {
                double minCov = plugin.getConfig().getDouble("studio.minimum-uv-coverage", 0.25);
                if (design.computeUvCoverage() < minCov) {
                    player.sendMessage(Component.text("Paint at least " + (int) Math.round(minCov * 100)
                            + "% of the garment's front and back panels before submitting.", NamedTextColor.RED));
                    return;
                }

                boolean bypass = !plugin.getConfig().getBoolean("moderation.enabled", true)
                        || player.hasPermission("cityswag.moderation.bypass");

                if (!bypass) {
                    int maxPending = plugin.getConfig().getInt("moderation.max-pending-queue", 60);
                    if (plugin.getDatabaseManager().getPendingModeration().size() >= maxPending) {
                        player.sendMessage(Component.text("The moderation queue is full right now. Try again after staff review.", NamedTextColor.RED));
                        return;
                    }
                }

                design.setPrimaryColorRgb(design.computeDominantRgb());
                player.closeInventory();
                if (plugin.getStudioManager().isInStudio(player.getUniqueId())) {
                    plugin.getStudioManager().endSession(player.getUniqueId(), false);
                }

                if (bypass) {
                    approveAndStageDesign(design);
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
                    player.sendMessage(Component.text("Published '" + design.getName()
                            + "'. Sneak-right-click a Loom to tailor pieces or Master Patterns.", NamedTextColor.GREEN));
                } else {
                    design.setStatus(DesignStatus.PENDING_MODERATION);
                    plugin.getDatabaseManager().saveDesign(design);
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
                    player.sendMessage(Component.text("Submitted '" + design.getName() + "' for moderation.", NamedTextColor.GREEN));
                }
            }
        }
    }

    private void handleModerationClick(Player moderator, int page, int slot, boolean left, boolean right, boolean shift) {
        if (slot == 49) {
            openMainHub(moderator);
            return;
        }
        List<ClothingDesign> pending = plugin.getDatabaseManager().getPendingModeration();
        if (slot == 45 && page > 0) {
            openModerationMenu(moderator, page - 1);
            return;
        }
        if (slot == 53 && (page + 1) * 45 < pending.size()) {
            openModerationMenu(moderator, page + 1);
            return;
        }

        int idx = page * 45 + slot;
        if (slot >= 45 || idx >= pending.size()) return;
        ClothingDesign d = pending.get(idx);

        if (left && !shift) {
            moderator.closeInventory();
            plugin.getStudioManager().showModeratorPreview(moderator, d);
        } else if (right && shift) {
            d.setStatus(DesignStatus.DRAFT);
            plugin.getDatabaseManager().saveDesign(d);
            moderator.sendMessage(Component.text("Returned '" + d.getName() + "' to " + d.getDesignerName() + "'s drafts.", NamedTextColor.YELLOW));
            Player author = Bukkit.getPlayer(d.getDesignerUuid());
            if (author != null) {
                author.sendMessage(Component.text("Your design '" + d.getName() + "' was returned to your drafts for revision.", NamedTextColor.YELLOW));
            }
            openModerationMenu(moderator, page);
        } else if (right) {
            approveAndStageDesign(d);
            moderator.sendMessage(Component.text("Approved '" + d.getName() + "' and staged assets into Nexo.", NamedTextColor.GREEN));
            Player author = Bukkit.getPlayer(d.getDesignerUuid());
            if (author != null) {
                author.sendMessage(Component.text("Your design '" + d.getName() + "' passed moderation and is ready for tailoring.", NamedTextColor.GREEN));
            }
            openModerationMenu(moderator, page);
        }
    }

    private void approveAndStageDesign(ClothingDesign design) {
        design.setStatus(DesignStatus.APPROVED);
        design.setSyncedToNexo(false);
        plugin.getDatabaseManager().saveDesign(design);
        plugin.getNexoPackExporter().exportDesign(design);
        plugin.getDiscordWebhook().announceApprovedDesign(design);
    }

    private void handleLookbookClick(Player player, int page, boolean sortByRating, int slot, boolean leftClick) {
        if (slot == 49) {
            openMainHub(player);
            return;
        }
        if (slot == 47) {
            openLookbook(player, 0, !sortByRating);
            return;
        }
        if (slot == 51) {
            plugin.getGuideManager().open(player);
            return;
        }

        List<ClothingDesign> approved = new ArrayList<>(plugin.getDatabaseManager().getApprovedDesigns());
        if (!sortByRating) {
            approved.sort(Comparator.comparingLong(ClothingDesign::getCreatedAt).reversed());
        }

        if (slot == 45 && page > 0) {
            openLookbook(player, page - 1, sortByRating);
            return;
        }
        if (slot == 53 && (page + 1) * 45 < approved.size()) {
            openLookbook(player, page + 1, sortByRating);
            return;
        }

        int idx = page * 45 + slot;
        if (slot >= 45 || idx >= approved.size()) return;
        ClothingDesign d = approved.get(idx);

        if (d.getDesignerUuid().equals(player.getUniqueId())) {
            player.sendMessage(Component.text("You cannot vote on your own design.", NamedTextColor.GRAY));
            return;
        }

        if (plugin.getDatabaseManager().recordVote(d.getId(), player.getUniqueId(), leftClick ? 1 : -1)) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, leftClick ? 1.3f : 0.8f);
            openLookbook(player, page, sortByRating);
        }
    }

    public void clearPrompt(UUID playerUuid) {
        activePrompts.remove(playerUuid);
    }

    private void promptChat(Player player, PromptKind kind, String designId, String message) {
        player.closeInventory();
        activePrompts.put(player.getUniqueId(), new ChatPrompt(kind, designId));
        player.sendMessage(Component.text(message, NamedTextColor.AQUA));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatPrompt(AsyncChatEvent event) {
        Player player = event.getPlayer();
        ChatPrompt prompt = activePrompts.remove(player.getUniqueId());
        if (prompt == null) return;

        event.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (text.equalsIgnoreCase("cancel")) {
                player.sendMessage(Component.text("Cancelled.", NamedTextColor.GRAY));
                return;
            }

            StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
            ClothingDesign design = plugin.getDatabaseManager().getDesign(prompt.designId());

            switch (prompt.kind()) {
                case HEX_COLOR -> {
                    int rgb = PaletteUtil.parseHex(text);
                    if (rgb < 0) {
                        player.sendMessage(Component.text("Invalid hex format. Example: #FF55AA", NamedTextColor.RED));
                        return;
                    }
                    if (session != null) {
                        session.setActiveColorRgb(rgb);
                        player.sendMessage(Component.text("Selected " + PaletteUtil.toHex(rgb), TextColor.color(rgb)));
                    }
                }
                case DESIGN_NAME -> {
                    if (design != null) {
                        design.setName(limit(text, 40));
                        plugin.getDatabaseManager().saveDesign(design);
                        openPublishMenu(player, design);
                    }
                }
                case BRAND_NAME -> {
                    if (design != null) {
                        design.setBrand(limit(text, 36));
                        plugin.getDatabaseManager().saveDesign(design);
                        openPublishMenu(player, design);
                    }
                }
                case COLLECTION_NAME -> {
                    if (design != null) {
                        design.setCollection(limit(text, 36));
                        plugin.getDatabaseManager().saveDesign(design);
                        openPublishMenu(player, design);
                    }
                }
                case EDITION_CAP -> {
                    if (design != null) {
                        try {
                            int cap = Math.max(0, Integer.parseInt(text));
                            design.setMaxEditions(cap);
                            plugin.getDatabaseManager().saveDesign(design);
                            openPublishMenu(player, design);
                        } catch (NumberFormatException e) {
                            player.sendMessage(Component.text("Enter a whole number (0 for Unlimited).", NamedTextColor.RED));
                        }
                    }
                }
            }
        });
    }

    private static String limit(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void fillBorder(Inventory inv, Material mat) {
        ItemStack pane = button(mat, " ", NamedTextColor.GRAY);
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            if (i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, pane);
            }
        }
    }

    private ItemStack button(Material mat, String title, NamedTextColor color, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(ni(Component.text(title, color).decoration(TextDecoration.BOLD, true)));
        List<Component> lore = new ArrayList<>(loreLines.length);
        for (String line : loreLines) {
            lore.add(ni(Component.text(line, NamedTextColor.GRAY)));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private static Component ni(Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }
}
