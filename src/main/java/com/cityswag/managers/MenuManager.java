package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.PublishForm;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.menus.SwagDialogs;
import com.cityswag.menus.SwagGui;
import com.cityswag.painting.PaintSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import com.cityswag.web.TempPackServer;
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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Native GUI manager handling the Loom Clothing Atelier, Starter Preset Picker,
 * Multi-Slot Saved Drafts, Outfit Layer Picker, Phase 2 Publish Blueprint Setup,
 * Public Lookbook (Upvotes, Sorting, Brand/Designer Filtering), and Staff Moderation.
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
            openPresets(player, () -> openAtelier(player), "Clothing Atelier");
        });

        gui.set(13, SwagGui.item(Material.WRITABLE_BOOK,
                "<aqua><bold>My Saved Drafts <gray>(" + draftCount + "/" + maxDrafts + ")",
                "<gray>Resume painting, edit name & collection,",
                "<gray>or publish a finished draft.",
                "",
                "<yellow>Click to view your drafts"), e -> {
            clickSound(player);
            openDrafts(player);
        });

        gui.set(15, SwagGui.leatherItem(Material.LEATHER_CHESTPLATE, 0xD4AC6E,
                "<green><bold>Public Lookbook",
                "<gray>Browse published clothing lines across",
                "<gray>CityRP, filter by Brand, and upvote",
                "<gray>your favorite designs.",
                "",
                "<yellow>Click to open Lookbook"), e -> {
            clickSound(player);
            openLookbook(player, null, false, 0);
        });

        if (player.hasPermission("cityswag.command.staff")) {
            gui.set(18, SwagGui.item(Material.RECOVERY_COMPASS, "<red><bold>Staff Moderation",
                    "<gray>Review or revoke published designs.",
                    "",
                    "<yellow>Click to open Staff Menu"), e -> {
                clickSound(player);
                openStaff(player, null, 0);
            });
        }

        gui.set(22, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 2. Starter Preset Picker ----

    public void openPresets(Player player) {
        openPresets(player, () -> openAtelier(player), "Clothing Atelier");
    }

    public void openPresets(Player player, Runnable onBack, String backLabel) {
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

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>← Back to " + backLabel), e -> {
            clickSound(player);
            onBack.run();
        });

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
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

        if (drafts.isEmpty()) {
            gui.set(13, SwagGui.item(Material.BOOK, "<gray>No Saved Drafts Yet",
                    "<dark_gray>You haven't started any clothing drafts.",
                    "<gray>Click <gold>+ New Draft</gold> below to choose a",
                    "<gray>starter silhouette and begin painting."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < drafts.size() && i < slots.length; i++) {
            Draft draft = drafts.get(i);
            String edited = CitySwag.getDesignManager().formatDate(draft.getUpdatedAt());
            int covPct = (int) Math.round(draft.getPainting().uvCoverage() * 100);
            List<String> lore = List.of(
                    "<gray>Type: <white>" + draft.getGarment().title() + " <dark_gray>(" + covPct + "% painted)",
                    "<gray>Collection: <aqua>" + Text.escape(draft.getCollection()),
                    "<dark_gray>Edited " + edited,
                    "",
                    "<yellow>Left-Click <gray>to paint on 3-map studio",
                    "<aqua>Right-Click <gray>to edit Name & Collection",
                    "<green>Shift + Left-Click <gray>to Publish design",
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
                    clickSound(player);
                    SwagDialogs.openConfirmDeleteDraft(player, draft);
                } else if (click == ClickType.SHIFT_LEFT || click == ClickType.MIDDLE || click == ClickType.DROP) {
                    clickSound(player);
                    PublishForm form = CitySwag.getPaintManager().preparePublishForm(player, draft, null);
                    openPublish(player, form, () -> openDrafts(player), "My Drafts");
                } else if (click == ClickType.RIGHT) {
                    clickSound(player);
                    SwagDialogs.openEditDraft(player, draft, null);
                } else if (click == ClickType.LEFT) {
                    player.closeInventory();
                    clickSound(player);
                    boolean canFloat = player.hasPermission("cityswag.command.template");
                    CitySwag.getPaintManager().openDraft(player, draft, canFloat);
                }
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>← Back to Clothing Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(31, SwagGui.item(Material.BRUSH, "<gold>+ New Draft",
                "<gray>Start another piece of clothing."), e -> {
            clickSound(player);
            openPresets(player, () -> openDrafts(player), "My Drafts");
        });

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 4. Interactive Preview Outfit Layer Picker ----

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

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>← Back to Studio",
                "<gray>Return to your 3-map studio canvas."), e -> {
            clickSound(player);
            player.closeInventory();
        });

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

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 5. Phase 2 Publish Blueprint Menu ----

    public void openPublish(Player player, PublishForm form) {
        boolean hasStudio = CitySwag.getPaintManager().getSession(player.getUniqueId()) != null;
        if (hasStudio) {
            openPublish(player, form, player::closeInventory, "Studio");
        } else {
            openPublish(player, form, () -> openDrafts(player), "My Drafts");
        }
    }

    public void openPublish(Player player, PublishForm form, Runnable onBack, String backLabel) {
        String title = Configuration.getGuis().getString("publish.title", "<dark_gray>Publish Clothing Design");
        SwagGui gui = new SwagGui(3, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        List<CityCorpHook.CorpSummary> playerCorps = CityCorpHook.getPlayerCorporations(player.getUniqueId());
        if (form.isCorporate()) {
            CityCorpHook.CorpSummary match = playerCorps.stream()
                    .filter(c -> c.id() == form.getCorpId()).findFirst().orElse(null);
            if (match != null) {
                form.setBrandName(match.name());
            } else {
                form.setCorpId(0L);
                form.setBrandName("Independent");
            }
        }

        // Slot 10: Design Name -> opens unified Blueprint Details Dialog
        gui.set(10, SwagGui.item(Material.NAME_TAG,
                "<aqua><bold>Name: <white>" + Text.escape(form.getName()),
                "<gray>Garment Type: <white>" + form.getDraft().getGarment().title(),
                "",
                "<yellow>Click to edit in dialog"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        // Slot 11: Brand (Independent <-> CityCorp businesses)
        List<String> brandLore = new ArrayList<>();
        if (form.isCorporate()) {
            brandLore.add("<gray>Publishing under CityCorp business:");
            brandLore.add("<gold>● " + Text.escape(form.getBrandName()) + " <dark_gray>(Corp #" + form.getCorpId() + ")");
            brandLore.add("<gray>Authorized employees in this Corp will");
            brandLore.add("<gray>be able to tailor & manufacture this line.");
        } else {
            brandLore.add("<gray>Publishing as an <white>Independent</white> designer.");
            brandLore.add("<gray>Only you can tailor copies of this design.");
        }
        brandLore.add("");
        if (playerCorps.isEmpty()) {
            brandLore.add("<dark_gray>Join or create a /corp to publish under a company.");
            brandLore.add("<yellow>Click to edit Blueprint Details");
        } else {
            brandLore.add("<yellow>Left-Click <gray>to cycle Brand (" + (playerCorps.size() + 1) + " options)");
            brandLore.add("<yellow>Right-Click <gray>to open Blueprint Details dialog");
        }

        gui.set(11, SwagGui.item(form.isCorporate() ? Material.GOLD_BLOCK : Material.GOLD_INGOT,
                "<gold><bold>Brand: <white>" + Text.escape(form.getBrandName()),
                brandLore), event -> {
            clickSound(player);
            if (playerCorps.isEmpty() || event.getClick() == ClickType.RIGHT) {
                SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
                return;
            }
            if (!form.isCorporate()) {
                CityCorpHook.CorpSummary first = playerCorps.getFirst();
                form.setCorpId(first.id());
                form.setBrandName(first.name());
            } else {
                int idx = -1;
                for (int i = 0; i < playerCorps.size(); i++) {
                    if (playerCorps.get(i).id() == form.getCorpId()) { idx = i; break; }
                }
                if (idx < 0 || idx + 1 >= playerCorps.size()) {
                    form.setCorpId(0L);
                    form.setBrandName("Independent");
                } else {
                    CityCorpHook.CorpSummary next = playerCorps.get(idx + 1);
                    form.setCorpId(next.id());
                    form.setBrandName(next.name());
                }
            }
            openPublish(player, form, onBack, backLabel);
        });

        // Slot 12: Collection / Season -> opens Blueprint Details Dialog
        gui.set(12, SwagGui.item(Material.BOOK,
                "<yellow><bold>Collection: <white>" + Text.escape(form.getCollection()),
                "<gray>Groups matching pieces together in the",
                "<gray>Lookbook and 4-piece Collection Synergy.",
                "",
                "<yellow>Click to edit in dialog"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        // Slot 13: Edition Cap (Unlimited vs Limited Edition)
        String edTitle = form.isLimitedEdition()
                ? (form.getMaxEditions() + " Copies (Hand-Tailored Only)")
                : "Unlimited (Factory Eligible)";
        gui.set(13, SwagGui.item(Material.AMETHYST_SHARD,
                "<light_purple><bold>Editions: <white>" + edTitle,
                "<gray>Limited Editions stamp <white>#1 of N</white> on each",
                "<gray>piece and cannot be mass-produced in factories.",
                "",
                "<yellow>Left-Click <gray>to set Limited Edition cap",
                "<yellow>Right-Click <gray>to reset to Unlimited"), event -> {
            clickSound(player);
            if (event.getClick() == ClickType.RIGHT) {
                form.setMaxEditions(0);
                openPublish(player, form, onBack, backLabel);
            } else {
                SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
            }
        });

        // Slot 16: Confirm & Publish
        double minCov = Configuration.getConfig().getDouble("settings.publishing.min-uv-coverage", 0.15);
        double curCov = form.getDraft().getPainting().uvCoverage();
        boolean covOk = curCov >= minCov || player.hasPermission("cityswag.bypass.limits");
        double fee = Configuration.getConfig().getDouble("settings.publishing.registration-fee", 0.0);

        int activeCount = form.isCorporate()
                ? CitySwag.getDatabaseManager().countActiveByCorp(form.getCorpId())
                : CitySwag.getDatabaseManager().countActiveBySoloPlayer(player.getUniqueId());
        int maxDesigns = form.isCorporate()
                ? Configuration.getConfig().getInt("settings.publishing.max-designs-per-corp", 75)
                : Configuration.getConfig().getInt("settings.publishing.max-designs-per-player", 25);

        List<String> pubLore = new ArrayList<>();
        pubLore.add("<gray>Painted Coverage: " + (covOk ? "<green>" : "<red>")
                + Math.round(curCov * 100) + "% <dark_gray>(min " + Math.round(minCov * 100) + "%)");
        pubLore.add("<gray>Active Designs: <white>" + activeCount + "/" + maxDesigns);
        if (fee > 0) {
            pubLore.add("<gray>Registration Fee: <gold>" + VaultHook.format(fee)
                    + (form.isCorporate() ? " <dark_gray>(Corp Treasury)" : " <dark_gray>(Personal)"));
        }
        pubLore.add("");
        pubLore.add(covOk
                ? "<green>Click to publish live to CityRP!"
                : "<red>Paint more of the garment before publishing.");

        gui.set(16, SwagGui.item(covOk ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                covOk ? "<green><bold>Confirm & Publish" : "<red><bold>More Coverage Needed",
                pubLore), e -> {
            if (!covOk) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                return;
            }
            if (CitySwag.getDesignManager().publish(player, form)) {
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
                player.closeInventory();
                CitySwag.getPaintManager().completePublish(player);
            }
        });

        // Bottom Navigation Bar
        gui.set(18, SwagGui.item(Material.ARROW, "<yellow>← Back to " + backLabel,
                "<gray>Return without publishing yet."), e -> {
            clickSound(player);
            onBack.run();
        });

        gui.set(22, SwagGui.item(Material.WRITABLE_BOOK, "<aqua>Edit All Details (Dialog)",
                "<gray>Edit Name, Brand, Collection, and",
                "<gray>Edition Cap together in one form.",
                "",
                "<yellow>Click to open dialog"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        gui.set(26, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 6. Public Lookbook (/swag designs, /swag lookbook) ----

    public void openLookbook(Player player, String filter, boolean sortByVotes, int page) {
        String normFilter = (filter == null || filter.isBlank()) ? null : filter.trim().toLowerCase(Locale.ROOT);

        List<Design> list = new ArrayList<>(CitySwag.getDatabaseManager().getDesigns());
        if (normFilter != null) {
            list.removeIf(d -> !d.getDesignerName().toLowerCase(Locale.ROOT).contains(normFilter)
                    && !d.getBrandName().toLowerCase(Locale.ROOT).contains(normFilter)
                    && !d.getCollection().toLowerCase(Locale.ROOT).contains(normFilter)
                    && !d.getName().toLowerCase(Locale.ROOT).contains(normFilter));
        }

        if (sortByVotes) {
            list.sort(Comparator.comparingInt(Design::getUpvotes).reversed()
                    .thenComparing(Comparator.comparingLong(Design::getCreatedAt).reversed()));
        }

        int perPage = 45;
        int maxPage = Math.max(0, (list.size() - 1) / perPage);
        int safePage = Math.clamp(page, 0, maxPage);

        String rawTitle = Configuration.getGuis().getString("lookbook.title", "<dark_gray>Lookbook · Page %page%")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (list.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK,
                    normFilter != null ? "<yellow>No Matching Designs" : "<gray>No Published Designs Yet",
                    normFilter != null
                            ? List.of("<gray>Nothing matched \"<white>" + Text.escape(filter.trim()) + "</white>\".",
                                      "",
                                      "<yellow>Click to clear search filter")
                            : List.of("<gray>Be the first to publish a clothing line",
                                      "<gray>from the Loom Clothing Atelier!")
            ), normFilter != null ? e -> {
                clickSound(player);
                openLookbook(player, null, sortByVotes, 0);
            } : null);
        }

        boolean canAdminCopy = player.hasPermission("cityswag.command.copy");
        int start = safePage * perPage;

        for (int i = 0; i < perPage && (start + i) < list.size(); i++) {
            Design design = list.get(start + i);
            boolean voted = CitySwag.getDatabaseManager().hasUpvoted(design.getId(), player.getUniqueId());
            String brandLabel = design.isCorporate()
                    ? ("<gold>[Corp] <white>" + Text.escape(design.getBrandName()))
                    : ("<white>" + Text.escape(design.getBrandName()));
            String editionLabel = design.isLimitedEdition()
                    ? ("<light_purple>Limited · " + design.getMintedCount() + "/" + design.getMaxEditions()
                            + (design.isSoldOut() ? " <red>(SOLD OUT)" : ""))
                    : ("<gray>Unlimited · " + design.getMintedCount() + " minted");

            List<String> lore = new ArrayList<>();
            lore.add("<gray>Brand: " + brandLabel + " <dark_gray>· <aqua>" + Text.escape(design.getCollection()));
            lore.add("<gray>Designer: <white>" + Text.escape(design.getDesignerName()));
            lore.add("<gray>Slot: <white>" + design.getType().title() + " <dark_gray>· " + CitySwag.getDesignManager().formatDate(design.getCreatedAt()));
            lore.add("<gray>Edition: " + editionLabel);
            lore.add("<gray>Rating: " + (voted ? "<gold>★ " : "<yellow>☆ ") + design.getUpvotes() + " upvotes");
            lore.add("<dark_gray>ID " + design.getId());
            lore.add("");
            if (!design.getDesignerUuid().equals(player.getUniqueId())) {
                lore.add(voted ? "<yellow>Left-Click <gray>to remove upvote" : "<yellow>Left-Click <gray>to upvote ★");
            }
            if (!design.isSyncedToNexo()) {
                lore.add("<aqua>Right-Click <gray>to load live preview texture");
            }
            if (canAdminCopy) {
                lore.add("<green>Shift + Left-Click <gray>to mint admin copy");
            }

            gui.set(i, SwagGui.withGlint(SwagGui.leatherItem(
                    design.getType().leatherMaterial,
                    design.getDominantRgb(),
                    "<white><bold>" + Text.escape(design.getName()),
                    lore
            ), voted), event -> {
                ClickType click = event.getClick();
                if (click == ClickType.SHIFT_LEFT && player.hasPermission("cityswag.command.copy")) {
                    if (design.isRemoved()) {
                        openLookbook(player, filter, sortByVotes, safePage);
                    } else if (CitySwag.getDesignManager().giveCopy(player, design)) {
                        Text.send(player, "copied", "%name%", design.getName());
                        openLookbook(player, filter, sortByVotes, safePage);
                    }
                    return;
                }
                if (click == ClickType.RIGHT && !design.isSyncedToNexo()) {
                    TempPackServer temp = CitySwag.getTempPackServer();
                    if (temp != null && temp.ensurePlayerHasUnsyncedPack(player)) {
                        clickSound(player);
                    }
                    return;
                }
                if (click == ClickType.LEFT) {
                    if (design.getDesignerUuid().equals(player.getUniqueId())) {
                        Text.send(player, "cannot-vote-own");
                        return;
                    }
                    boolean nowVoted = CitySwag.getDatabaseManager().toggleUpvote(design, player.getUniqueId());
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, nowVoted ? 1.35f : 0.9f);
                    openLookbook(player, filter, sortByVotes, safePage);
                }
            });
        }

        for (int s = 45; s < 54; s++) {
            gui.set(s, SwagGui.item(Material.GRAY_STAINED_GLASS_PANE, " "), null);
        }

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>← Back to Clothing Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(46, SwagGui.item(Material.HOPPER,
                "<gold>Sort: <white>" + (sortByVotes ? "Top Upvoted ★" : "Newest First"),
                "<yellow>Click to switch sort order"), e -> {
            clickSound(player);
            openLookbook(player, filter, !sortByVotes, 0);
        });

        if (safePage > 0) {
            gui.set(48, SwagGui.item(Material.ARROW, "<yellow>Previous Page"), e -> {
                clickSound(player);
                openLookbook(player, filter, sortByVotes, safePage - 1);
            });
        }

        gui.set(49, SwagGui.item(Material.COMPASS,
                "<aqua>Filter: <white>" + (normFilter == null ? "All Brands & Designers" : Text.escape(filter.trim())),
                "<yellow>Left-Click <gray>to search Brand, Designer, or Collection",
                "<yellow>Right-Click <gray>to clear filter"), event -> {
            clickSound(player);
            if (event.getClick() == ClickType.RIGHT && normFilter != null) {
                openLookbook(player, null, sortByVotes, 0);
            } else {
                SwagDialogs.openLookbookSearch(player, normFilter == null ? null : filter.trim(), sortByVotes, safePage);
            }
        });

        if (safePage < maxPage) {
            gui.set(50, SwagGui.item(Material.ARROW, "<yellow>Next Page"), e -> {
                clickSound(player);
                openLookbook(player, filter, sortByVotes, safePage + 1);
            });
        }

        TempPackServer temp = CitySwag.getTempPackServer();
        if (temp != null && temp.hasUnsyncedBundle()) {
            gui.set(52, SwagGui.item(Material.SPYGLASS, "<aqua>Load Latest Clothing Textures",
                    "<gray>Loads newly published designs released",
                    "<gray>since the last server-wide pack sync."), e -> {
                clickSound(player);
                temp.ensurePlayerHasUnsyncedPack(player);
            });
        }

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 7. Staff Moderation Menu (/swag staff) ----

    public void openStaff(Player player, String filter, int page) {
        String normFilter = (filter == null || filter.isBlank()) ? null : filter.trim().toLowerCase(Locale.ROOT);
        List<Design> filtered = CitySwag.getDatabaseManager().getDesigns().stream()
                .filter(d -> normFilter == null
                        || d.getDesignerName().toLowerCase(Locale.ROOT).contains(normFilter)
                        || d.getBrandName().toLowerCase(Locale.ROOT).contains(normFilter)
                        || d.getName().toLowerCase(Locale.ROOT).contains(normFilter)
                        || d.getId().toLowerCase(Locale.ROOT).contains(normFilter))
                .toList();

        int perPage = 45;
        int maxPage = Math.max(0, (filtered.size() - 1) / perPage);
        int safePage = Math.clamp(page, 0, maxPage);

        String rawTitle = Configuration.getGuis().getString("staff.title", "<dark_gray>Staff — Manage Designs (Page %page%)")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (filtered.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK,
                    normFilter != null ? "<yellow>No Matching Designs" : "<gray>No Active Designs",
                    normFilter != null
                            ? List.of("<gray>Nothing matched \"<white>" + Text.escape(filter.trim()) + "</white>\".",
                                      "",
                                      "<yellow>Click to clear search filter")
                            : List.of("<gray>There are currently no active published designs.")
            ), normFilter != null ? e -> {
                clickSound(player);
                openStaff(player, null, 0);
            } : null);
        }

        List<String> loreTemplate = Configuration.getGuis().getStringList("staff.icon-lore");
        int start = safePage * perPage;

        for (int i = 0; i < perPage && (start + i) < filtered.size(); i++) {
            Design design = filtered.get(start + i);
            String dateStr = CitySwag.getDesignManager().formatDate(design.getCreatedAt());
            List<String> lore = new ArrayList<>();
            for (String line : loreTemplate) {
                lore.add(line
                        .replace("%brand%", Text.escape(design.getBrandName()))
                        .replace("%collection%", Text.escape(design.getCollection()))
                        .replace("%designer%", Text.escape(design.getDesignerName()))
                        .replace("%uuid%", design.getDesignerUuid().toString())
                        .replace("%type%", design.getType().title())
                        .replace("%date%", dateStr)
                        .replace("%id%", design.getId()));
            }

            gui.set(i, SwagGui.leatherItem(
                    design.getType().leatherMaterial,
                    design.getDominantRgb(),
                    "<white><bold>" + Text.escape(design.getName()),
                    lore
            ), event -> {
                if (event.getClick() != ClickType.SHIFT_RIGHT || !player.hasPermission("cityswag.command.staff")) return;
                CitySwag.getDesignManager().remove(design, player);
                openStaff(player, filter, safePage);
            });
        }

        for (int s = 45; s < 54; s++) {
            gui.set(s, SwagGui.item(Material.GRAY_STAINED_GLASS_PANE, " "), null);
        }

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>← Back to Clothing Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        if (safePage > 0) {
            gui.set(48, SwagGui.item(Material.ARROW, "<yellow>Previous Page"), e -> {
                clickSound(player);
                openStaff(player, filter, safePage - 1);
            });
        }

        gui.set(49, SwagGui.item(Material.COMPASS,
                "<gold>Filter: <white>" + (normFilter == null ? "All Designs" : Text.escape(filter.trim())),
                "<yellow>Left-Click <gray>to filter by Designer, Brand, Name, or ID",
                "<yellow>Right-Click <gray>to clear filter"), event -> {
            clickSound(player);
            if (event.getClick() == ClickType.RIGHT && normFilter != null) {
                openStaff(player, null, 0);
            } else {
                SwagDialogs.openStaffSearch(player, normFilter == null ? null : filter.trim(), safePage);
            }
        });

        if (safePage < maxPage) {
            gui.set(50, SwagGui.item(Material.ARROW, "<yellow>Next Page"), e -> {
                clickSound(player);
                openStaff(player, filter, safePage + 1);
            });
        }

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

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
