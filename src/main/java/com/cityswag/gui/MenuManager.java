package com.cityswag.gui;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentTemplate;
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
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages all CitySwag chest GUIs:
 *  - Template & Slot Picker (when starting a new easel session)
 *  - Color Palette & Hex Picker
 *  - Publish & Branding Setup
 *  - Designer Blueprints & Sewing Menu
 */
public class MenuManager implements Listener {
    private final CitySwagPlugin plugin;
    private final Map<UUID, ChatPrompt> activePrompts = new ConcurrentHashMap<>();

    private enum MenuType { TEMPLATE_PICKER, COLOR_PALETTE, PUBLISH, BLUEPRINTS }
    private enum PromptKind { HEX_COLOR, DESIGN_NAME, BRAND_NAME, COLLECTION_NAME, EDITION_CAP }

    private record ChatPrompt(PromptKind kind, String designId) {}

    private static class SwagMenuHolder implements InventoryHolder {
        final MenuType type;
        final String contextId;
        Inventory inventory;

        SwagMenuHolder(MenuType type, String contextId) {
            this.type = type;
            this.contextId = contextId;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    public MenuManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    // ---- 1. Template Picker GUI ----

    public void openTemplatePicker(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.TEMPLATE_PICKER, null);
        Inventory inv = Bukkit.createInventory(holder, 36, Component.text("CitySwag — Choose Template", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        GarmentTemplate[] templates = GarmentTemplate.values();
        for (int i = 0; i < templates.length && i < 27; i++) {
            GarmentTemplate t = templates[i];
            inv.setItem(i, makeButton(t.getIcon(), t.getDisplayName(), NamedTextColor.GOLD,
                    "Slot: " + t.getSlot().getDisplayName(),
                    t.getDescription(),
                    "",
                    "Click to start designing!"));
        }

        inv.setItem(31, makeButton(Material.BOOK, "Resume Existing Draft / Blueprints", NamedTextColor.AQUA,
                "Open your saved drafts to continue editing on this easel."));

        player.openInventory(inv);
    }

    // ---- 2. Color Palette GUI ----

    public void openColorPalette(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.COLOR_PALETTE, null);
        Inventory inv = Bukkit.createInventory(holder, 45, Component.text("CitySwag — Color Palette", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        List<PaletteUtil.Swatch> swatches = PaletteUtil.SWATCHES;
        for (int i = 0; i < swatches.size() && i < 36; i++) {
            PaletteUtil.Swatch sw = swatches.get(i);
            ItemStack item = new ItemStack(Material.LEATHER_CHESTPLATE);
            LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
            meta.setColor(Color.fromRGB(sw.rgb()));
            meta.displayName(Component.text(sw.name(), TextColor.color(sw.rgb()))
                    .decoration(TextDecoration.ITALIC, false)
                    .decoration(TextDecoration.BOLD, true));
            meta.lore(List.of(
                    Component.text(sw.hex(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.text("Click to select color", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
            inv.setItem(i, item);
        }

        inv.setItem(40, makeButton(Material.NAME_TAG, "Enter Custom #HEX Color", NamedTextColor.LIGHT_PURPLE,
                "Click and type any #RRGGBB hex code in chat (e.g. #FF55AA)."));

        player.openInventory(inv);
    }

    // ---- 3. Publish & Branding GUI ----

    public void openPublishMenu(Player player, ClothingDesign design) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.PUBLISH, design.getId());
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("CitySwag — Publish & Brand", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        inv.setItem(10, makeButton(Material.NAME_TAG, "Design Name: " + design.getName(), NamedTextColor.AQUA,
                "Click to rename this garment in chat."));
        inv.setItem(11, makeButton(Material.GOLD_INGOT, "Brand: " + design.getBrand(), NamedTextColor.GOLD,
                "Click to set your fashion brand name."));
        inv.setItem(12, makeButton(Material.PAINTING, "Collection: " + design.getCollection(), NamedTextColor.YELLOW,
                "Click to set the collection / season name."));
        inv.setItem(13, makeButton(Material.AMETHYST_CLUSTER,
                "Edition Cap: " + (design.getMaxEditions() == 0 ? "Unlimited" : design.getMaxEditions()),
                NamedTextColor.LIGHT_PURPLE,
                "Click to enter max edition count (0 = Unlimited)."));

        inv.setItem(15, makeButton(Material.WRITABLE_BOOK, "Save Draft & Exit", NamedTextColor.GRAY,
                "Saves your progress without publishing yet."));
        inv.setItem(16, makeButton(Material.EMERALD_BLOCK, "Publish Blueprint!", NamedTextColor.GREEN,
                "Compiles texture into Nexo's pack folder",
                "(synced on next pack reload — zero interruption)",
                "and unlocks sewing physical copies!"));

        player.openInventory(inv);
    }

    // ---- 4. Blueprints & Sewing GUI ----

    public void openBlueprintsMenu(Player player) {
        SwagMenuHolder holder = new SwagMenuHolder(MenuType.BLUEPRINTS, null);
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("CitySwag — Your Blueprints", NamedTextColor.DARK_GRAY));
        holder.inventory = inv;

        List<ClothingDesign> designs = plugin.getDatabaseManager().getDesignsByDesigner(player.getUniqueId());
        for (int i = 0; i < designs.size() && i < 45; i++) {
            ClothingDesign d = designs.get(i);
            ItemStack icon = new ItemStack(d.getSlot().getLeatherMaterial());
            LeatherArmorMeta meta = (LeatherArmorMeta) icon.getItemMeta();
            meta.setColor(Color.fromRGB(d.getPrimaryColorRgb()));
            meta.displayName(Component.text(d.getName(), TextColor.color(d.getPrimaryColorRgb()))
                    .decoration(TextDecoration.ITALIC, false)
                    .decoration(TextDecoration.BOLD, true));

            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(d.getBrand() + " • " + d.getCollection(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
            lore.add(Component.text("Slot: " + d.getSlot().getDisplayName() + " | ID: " + d.getId(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            if (d.isPublished()) {
                String edText = d.getMaxEditions() > 0
                        ? d.getMintedCount() + " / " + d.getMaxEditions() + " sewn"
                        : d.getMintedCount() + " sewn (Unlimited)";
                lore.add(Component.text("Status: PUBLISHED (" + edText + ")", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Nexo Sync: " + (d.isSyncedToNexo() ? "Live" : "Queued for next sync"),
                        d.isSyncedToNexo() ? NamedTextColor.AQUA : NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.empty());
                lore.add(Component.text("Left-Click: Sew Physical Copy (" + plugin.getEconomyHook().formatFee() + ")", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
            } else {
                lore.add(Component.text("Status: DRAFT (Unpublished)", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.empty());
                lore.add(Component.text("Left-Click: Resume on Easel", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
            }
            lore.add(Component.text("Shift + Right-Click: Delete Draft", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));

            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }

        inv.setItem(49, makeButton(Material.BARRIER, "Close", NamedTextColor.RED));
        player.openInventory(inv);
    }

    // ---- Click Handling ----

    @EventHandler(priority = EventPriority.HIGH)
    public void onMenuClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!(event.getInventory().getHolder() instanceof SwagMenuHolder holder)) return;
        event.setCancelled(true);

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getInventory().getSize()) return;

        switch (holder.type) {
            case TEMPLATE_PICKER -> handleTemplateClick(player, slot);
            case COLOR_PALETTE -> handlePaletteClick(player, slot);
            case PUBLISH -> handlePublishClick(player, holder.contextId, slot);
            case BLUEPRINTS -> handleBlueprintsClick(player, slot, event.isShiftClick() && event.isRightClick());
        }
    }

    private void handleTemplateClick(Player player, int slot) {
        ItemFrame easel = plugin.getStudioManager().getPendingEasel(player);
        if (easel == null || !easel.isValid()) {
            player.closeInventory();
            player.sendMessage(Component.text("Easel is no longer available.", NamedTextColor.RED));
            return;
        }

        if (slot == 31) {
            openBlueprintsMenu(player);
            return;
        }

        GarmentTemplate[] templates = GarmentTemplate.values();
        if (slot < templates.length) {
            GarmentTemplate selected = templates[slot];
            ClothingDesign draft = plugin.getStudioManager().createNewDraft(player, selected);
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

        if (slot == 40) {
            player.closeInventory();
            activePrompts.put(player.getUniqueId(), new ChatPrompt(PromptKind.HEX_COLOR, session.getDesign().getId()));
            player.sendMessage(Component.text("Type a hex color in chat (e.g. #FF55AA), or type 'cancel':", NamedTextColor.LIGHT_PURPLE));
            return;
        }

        if (slot < PaletteUtil.SWATCHES.size()) {
            PaletteUtil.Swatch sw = PaletteUtil.SWATCHES.get(slot);
            session.setActiveColorRgb(sw.rgb());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            player.sendMessage(Component.text("Selected color: " + sw.name() + " (" + sw.hex() + ")", TextColor.color(sw.rgb())));
            player.closeInventory();
        }
    }

    private void handlePublishClick(Player player, String designId, int slot) {
        ClothingDesign design = plugin.getDatabaseManager().getDesign(designId);
        if (design == null) {
            player.closeInventory();
            return;
        }

        switch (slot) {
            case 10 -> promptChat(player, PromptKind.DESIGN_NAME, designId, "Type the new Design Name in chat (or 'cancel'):");
            case 11 -> promptChat(player, PromptKind.BRAND_NAME, designId, "Type your Brand Name in chat (or 'cancel'):");
            case 12 -> promptChat(player, PromptKind.COLLECTION_NAME, designId, "Type your Collection Name in chat (or 'cancel'):");
            case 13 -> promptChat(player, PromptKind.EDITION_CAP, designId, "Type max Limited Edition count (0 = Unlimited, or 'cancel'):");
            case 15 -> {
                player.closeInventory();
                plugin.getStudioManager().endSession(player.getUniqueId(), true);
                player.sendMessage(Component.text("Saved draft '" + design.getName() + "' and exited studio.", NamedTextColor.GREEN));
            }
            case 16 -> {
                design.setPrimaryColorRgb(design.computeDominantRgb());
                design.setPublished(true);
                design.setSyncedToNexo(false);
                plugin.getDatabaseManager().saveDesign(design);

                boolean exported = plugin.getNexoPackExporter().exportDesign(design);
                player.closeInventory();
                plugin.getStudioManager().endSession(player.getUniqueId(), true);

                if (exported) {
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                    player.sendMessage(Component.text("Published '" + design.getName() + "'! ", NamedTextColor.GREEN)
                            .append(Component.text("Assets staged to Nexo (live on next pack sync). Use /cityswag blueprints to sew copies!", NamedTextColor.GRAY)));
                } else {
                    player.sendMessage(Component.text("Published in database, but failed to write Nexo pack files—check console.", NamedTextColor.RED));
                }
            }
        }
    }

    private void handleBlueprintsClick(Player player, int slot, boolean shiftRight) {
        if (slot == 49) {
            player.closeInventory();
            return;
        }
        List<ClothingDesign> designs = plugin.getDatabaseManager().getDesignsByDesigner(player.getUniqueId());
        if (slot >= designs.size()) return;
        ClothingDesign design = designs.get(slot);

        if (shiftRight && !design.isPublished()) {
            plugin.getDatabaseManager().deleteDesign(design.getId());
            player.sendMessage(Component.text("Deleted draft '" + design.getName() + "'.", NamedTextColor.YELLOW));
            openBlueprintsMenu(player);
            return;
        }

        if (!design.isPublished()) {
            ItemFrame easel = plugin.getStudioManager().getPendingEasel(player);
            if (easel == null || !easel.isValid()) {
                player.sendMessage(Component.text("Right-click a placed Design Easel first to resume editing this draft.", NamedTextColor.YELLOW));
                return;
            }
            plugin.getStudioManager().clearPendingEasel(player);
            player.closeInventory();
            plugin.getStudioManager().startSession(player, easel, design);
            return;
        }

        // Sew physical copy of published blueprint
        if (!design.canMintMore()) {
            player.sendMessage(Component.text("This Limited Edition blueprint is sold out (" + design.getMintedCount() + "/" + design.getMaxEditions() + ").", NamedTextColor.RED));
            return;
        }

        String err = plugin.getEconomyHook().chargeForSewing(player, design.getSlot());
        if (err != null) {
            player.sendMessage(Component.text(err, NamedTextColor.RED));
            return;
        }

        int edition = design.getMintedCount() + 1;
        design.setMintedCount(edition);
        plugin.getDatabaseManager().saveDesign(design);

        ItemStack garment = plugin.getItemFactory().createGarmentItem(design, edition);
        var leftover = player.getInventory().addItem(garment);
        for (ItemStack drop : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_WORK_LEATHERWORKER, 0.9f, 1.1f);
        player.sendMessage(Component.text("Sewed " + design.getName() + " (#" + edition + ")!", NamedTextColor.GREEN));
        openBlueprintsMenu(player);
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
                        player.sendMessage(Component.text("Invalid hex color. Use format #RRGGBB (e.g. #FF55AA).", NamedTextColor.RED));
                        return;
                    }
                    if (session != null) {
                        session.setActiveColorRgb(rgb);
                        player.sendMessage(Component.text("Set brush color to " + PaletteUtil.toHex(rgb), TextColor.color(rgb)));
                    }
                }
                case DESIGN_NAME -> {
                    if (design != null) {
                        design.setName(limit(text, 48));
                        plugin.getDatabaseManager().saveDesign(design);
                        openPublishMenu(player, design);
                    }
                }
                case BRAND_NAME -> {
                    if (design != null) {
                        design.setBrand(limit(text, 48));
                        plugin.getDatabaseManager().saveDesign(design);
                        openPublishMenu(player, design);
                    }
                }
                case COLLECTION_NAME -> {
                    if (design != null) {
                        design.setCollection(limit(text, 48));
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
                            player.sendMessage(Component.text("Please enter a valid number (0 for Unlimited).", NamedTextColor.RED));
                        }
                    }
                }
            }
        });
    }

    private static String limit(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private ItemStack makeButton(Material mat, String title, NamedTextColor color, String... loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color)
                .decoration(TextDecoration.ITALIC, false)
                .decoration(TextDecoration.BOLD, true));
        List<Component> lore = new ArrayList<>();
        for (String line : loreLines) {
            lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }
}
