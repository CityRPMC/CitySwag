package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.menus.SwagGui;
import com.cityswag.painting.PaintSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Native GUI manager handling the Loom Clothing Atelier, Starter Preset Picker,
 * Multi-Slot Saved Drafts, Clothing Catalog, and Staff Moderation menu.
 */
public class MenuManager extends Manager implements Listener {

    public MenuManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SwagGui gui)) return;
        event.setCancelled(true);
        if (event.getClickedInventory() == event.getView().getTopInventory()) {
            gui.handleClick(event);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SwagGui) {
            event.setCancelled(true);
        }
    }

    // ---- 1. Loom Clothing Atelier Hub ----

    public void openAtelier(Player player) {
        String title = Configuration.getGuis().getString("atelier.title", "<dark_gray>Clothing Atelier");
        SwagGui gui = new SwagGui(3, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        int draftCount = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).size();
        int maxDrafts = CitySwag.getPaintManager().getMaxDraftSlots(player);

        gui.set(11, SwagGui.item(Material.BRUSH, "<gold><bold>New Clothing Draft",
                "<gray>Pick a starter silhouette (Beanie, Cap,",
                "<gray>T-Shirt, Hoodie, Shorts, Jeans, Sneakers)",
                "<gray>or start from a clear canvas.",
                "",
                "<yellow>Click to choose a preset"), e -> {
            clickSound(player);
            openPresets(player);
        });

        gui.set(13, SwagGui.item(Material.WRITABLE_BOOK,
                "<aqua><bold>My Saved Drafts <gray>(" + draftCount + "/" + maxDrafts + ")",
                "<gray>Resume painting, rename drafts, group",
                "<gray>pieces into a 4-piece outfit Collection,",
                "<gray>or delete unfinished drafts.",
                "",
                "<yellow>Click to view your drafts"), e -> {
            clickSound(player);
            openDrafts(player);
        });

        gui.set(15, SwagGui.leatherItem(Material.LEATHER_CHESTPLATE, 0xD4AC6E,
                "<green><bold>Clothing Catalog",
                "<gray>Browse published clothing designs",
                "<gray>created across CityRP.",
                "",
                "<yellow>Click to open catalog"), e -> {
            clickSound(player);
            openDesigns(player, null, 0);
        });

        gui.open(player);
    }

    // ---- 2. Starter Preset Picker ----

    public void openPresets(Player player) {
        String title = Configuration.getGuis().getString("presets.title", "<dark_gray>New Draft — Choose Starter");
        SwagGui gui = new SwagGui(6, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        Garment[] rows = {Garment.HAT, Garment.SHIRT, Garment.PANTS, Garment.BOOTS};
        for (int r = 0; r < rows.length; r++) {
            Garment g = rows[r];
            int rowBase = (r + 1) * 9;
            gui.set(rowBase + 1, SwagGui.item(Material.NAME_TAG, "<gold><bold>" + g.title() + "s",
                    "<gray>Select a starter silhouette on the right."), null);

            List<Preset> presets = Preset.forGarment(g);
            for (int i = 0; i < presets.size() && i < 5; i++) {
                Preset preset = presets.get(i);
                gui.set(rowBase + 3 + i, SwagGui.leatherItem(
                        g.leatherMaterial,
                        preset.iconRgb(),
                        "<white><bold>" + preset.title(),
                        List.of(
                                "<gray>" + preset.description(),
                                "<dark_gray>Slot: " + g.title(),
                                "",
                                "<yellow>Click to open 3-map studio"
                        )
                ), e -> {
                    player.closeInventory();
                    clickSound(player);
                    boolean canFloat = player.hasPermission("cityswag.command.template");
                    CitySwag.getPaintManager().createAndOpenPreset(player, preset, canFloat);
                });
            }
        }

        gui.set(49, SwagGui.item(Material.ARROW, "<gray>Back to Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.open(player);
    }

    // ---- 3. Multi-Slot Saved Drafts Menu ----

    public void openDrafts(Player player) {
        List<Draft> drafts = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId());
        int maxDrafts = CitySwag.getPaintManager().getMaxDraftSlots(player);
        String rawTitle = Configuration.getGuis().getString("drafts.title", "<dark_gray>My Clothing Drafts (%count%/%max%)")
                .replace("%count%", String.valueOf(drafts.size()))
                .replace("%max%", String.valueOf(maxDrafts));

        SwagGui gui = new SwagGui(4, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < drafts.size() && i < slots.length; i++) {
            Draft draft = drafts.get(i);
            String edited = CitySwag.getDesignManager().formatDate(draft.getUpdatedAt());
            List<String> lore = List.of(
                    "<gray>Type: <white>" + draft.getGarment().title(),
                    "<gray>Collection: <aqua>" + Text.escape(draft.getCollection()),
                    "<dark_gray>Edited " + edited,
                    "",
                    "<yellow>Left-Click <gray>to paint on 3-map studio",
                    "<yellow>Right-Click <gray>to rename draft",
                    "<aqua>Shift + Left-Click <gray>to set outfit Collection",
                    "<red>Shift + Right-Click <gray>to delete draft"
            );

            gui.set(slots[i], SwagGui.leatherItem(
                    draft.getGarment().leatherMaterial,
                    draft.getPainting().dominantRgb(),
                    "<white><bold>" + Text.escape(draft.getName()),
                    lore
            ), event -> {
                ClickType click = event.getClick();
                if (click == ClickType.SHIFT_RIGHT) {
                    CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), draft.getId());
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.8f);
                    Text.send(player, "draft-deleted", "%name%", draft.getName());
                    openDrafts(player);
                } else if (click == ClickType.SHIFT_LEFT) {
                    clickSound(player);
                    CitySwag.getPaintManager().promptDraftCollection(player, draft);
                } else if (click == ClickType.RIGHT) {
                    clickSound(player);
                    CitySwag.getPaintManager().promptRenameDraft(player, draft);
                } else if (click == ClickType.LEFT) {
                    player.closeInventory();
                    clickSound(player);
                    boolean canFloat = player.hasPermission("cityswag.command.template");
                    CitySwag.getPaintManager().openDraft(player, draft, canFloat);
                }
            });
        }

        gui.set(30, SwagGui.item(Material.BRUSH, "<gold>+ New Draft",
                "<gray>Start another piece of clothing."), e -> {
            clickSound(player);
            openPresets(player);
        });
        gui.set(32, SwagGui.item(Material.ARROW, "<gray>Back to Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.open(player);
    }

    // ---- 3b. Interactive Preview Outfit Layer Picker ----

    public void openOutfitLayers(Player player, PaintSession session) {
        String title = Configuration.getGuis().getString("layers.title", "<dark_gray>Preview Outfit Layers");
        SwagGui gui = new SwagGui(6, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        Garment[] rows = {Garment.HAT, Garment.SHIRT, Garment.PANTS, Garment.BOOTS};
        for (int r = 0; r < rows.length; r++) {
            Garment slot = rows[r];
            int rowBase = (r + 1) * 9;

            if (slot == session.getDraft().getGarment()) {
                gui.set(rowBase + 1, SwagGui.withGlint(SwagGui.leatherItem(
                        slot.leatherMaterial,
                        session.getDraft().getPainting().dominantRgb(),
                        "<gold><bold>Painting Now: <white>" + Text.escape(session.getDraft().getName()),
                        "<gray>Slot: <white>" + slot.title(),
                        "<green>● Live on center canvas"
                ), true), null);
                continue;
            }

            String activeKey = session.getOutfitLayerKey(slot);
            boolean bareSelected = (activeKey == null);

            gui.set(rowBase + 1, SwagGui.withGlint(SwagGui.item(
                    bareSelected ? Material.LIME_STAINED_GLASS_PANE : Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "<yellow><bold>Bare Skin (" + slot.title() + ")",
                    bareSelected ? "<green>● Shown in preview" : "<gray>Click to hide " + slot.id() + " layer"
            ), bareSelected), e -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
                session.setOutfitLayer(slot, null);
                openOutfitLayers(player, session);
            });

            List<PaintManager.OutfitLayer> options = CitySwag.getPaintManager().listAvailableLayers(player, slot);
            for (int i = 0; i < options.size() && i < 6; i++) {
                PaintManager.OutfitLayer opt = options.get(i);
                boolean selected = opt.sourceKey().equals(activeKey);
                List<String> lore = List.of(
                        "<gray>" + Text.escape(opt.subtitle()),
                        "<dark_gray>Slot: " + slot.title(),
                        "",
                        selected ? "<green>● Shown in preview" : "<yellow>Click to preview on mannequin"
                );
                gui.set(rowBase + 2 + i, SwagGui.withGlint(SwagGui.leatherItem(
                        slot.leatherMaterial,
                        opt.dominantRgb(),
                        "<white><bold>" + Text.escape(opt.label()),
                        lore
                ), selected), e -> {
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.15f);
                    session.setOutfitLayer(slot, opt);
                    openOutfitLayers(player, session);
                });
            }
        }

        gui.set(47, SwagGui.item(Material.SPONGE, "<yellow>Solo View (Hide Other Slots)",
                "<gray>Show only the piece you're currently",
                "<gray>painting over your bare skin."), e -> {
            clickSound(player);
            session.clearOtherLayers();
            openOutfitLayers(player, session);
        });

        gui.set(49, SwagGui.item(Material.EMERALD, "<green><bold>Done (Back to Studio)",
                "<gray>Your left Preview Map and TEST FIT",
                "<gray>will show these selected layers."), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.set(51, SwagGui.item(Material.ARMOR_STAND, "<aqua>Auto-Fill Latest Outfit",
                "<gray>Equip your latest saved drafts or",
                "<gray>published pieces across all slots."), e -> {
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.1f);
            session.applyOutfit(CitySwag.getPaintManager().resolveDefaultOutfit(player, session.getDraft()));
            openOutfitLayers(player, session);
        });

        gui.open(player);
    }

    // ---- 4. Published Clothing Catalog & Staff Menu ----

    public void openDesigns(Player player, String designerFilter, int page) {
        openDesignList(player, designerFilter, page, false);
    }

    public void openStaff(Player player, String designerFilter, int page) {
        openDesignList(player, designerFilter, page, true);
    }

    private void openDesignList(Player player, String designerFilter, int page, boolean staffMode) {
        List<Design> filtered = CitySwag.getDatabaseManager().getDesigns().stream()
                .filter(d -> designerFilter == null || d.getDesignerName().equalsIgnoreCase(designerFilter))
                .toList();
        if (filtered.isEmpty()) {
            player.closeInventory();
            Text.send(player, "no-designs");
            return;
        }

        int perPage = 45;
        int maxPage = Math.max(0, (filtered.size() - 1) / perPage);
        int safePage = Math.clamp(page, 0, maxPage);

        String key = staffMode ? "staff" : "designs";
        String rawTitle = Configuration.getGuis().getString(key + ".title", "<dark_gray>Clothing Designs")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        List<String> loreTemplate = Configuration.getGuis().getStringList(key + ".icon-lore");
        boolean canCopy = !staffMode && player.hasPermission("cityswag.command.copy");

        int start = safePage * perPage;
        for (int i = 0; i < perPage && (start + i) < filtered.size(); i++) {
            Design design = filtered.get(start + i);
            String dateStr = CitySwag.getDesignManager().formatDate(design.getCreatedAt());
            List<String> lore = new ArrayList<>();
            for (String line : loreTemplate) {
                lore.add(line
                        .replace("%designer%", Text.escape(design.getDesignerName()))
                        .replace("%uuid%", design.getDesignerUuid().toString())
                        .replace("%type%", design.getType().title())
                        .replace("%date%", dateStr)
                        .replace("%id%", design.getId()));
            }
            if (canCopy) {
                lore.add("");
                lore.add("<green>Click <gray>to mint a test copy.");
            }

            gui.set(i, SwagGui.leatherItem(
                    design.getType().leatherMaterial,
                    design.getDominantRgb(),
                    "<white><bold>" + Text.escape(design.getName()),
                    lore
            ), event -> {
                if (staffMode) {
                    if (event.getClick() != ClickType.SHIFT_RIGHT || !player.hasPermission("cityswag.command.staff")) return;
                    CitySwag.getDesignManager().remove(design, player);
                    openDesignList(player, designerFilter, safePage, true);
                } else if (player.hasPermission("cityswag.command.copy")) {
                    if (design.isRemoved()) {
                        openDesignList(player, designerFilter, safePage, false);
                    } else if (CitySwag.getDesignManager().giveCopy(player, design)) {
                        Text.send(player, "copied", "%name%", design.getName());
                    }
                }
            });
        }

        for (int s = 45; s < 54; s++) {
            gui.set(s, SwagGui.item(Material.GRAY_STAINED_GLASS_PANE, " "), null);
        }
        if (safePage > 0) {
            gui.set(48, SwagGui.item(Material.ARROW, "<yellow>Previous Page"), e -> {
                clickSound(player);
                openDesignList(player, designerFilter, safePage - 1, staffMode);
            });
        }
        if (safePage < maxPage) {
            gui.set(50, SwagGui.item(Material.ARROW, "<yellow>Next Page"), e -> {
                clickSound(player);
                openDesignList(player, designerFilter, safePage + 1, staffMode);
            });
        }

        gui.open(player);
    }

    private static void clickSound(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
    }

    @Override
    public void close() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof SwagGui) {
                player.closeInventory();
            }
        }
    }
}
