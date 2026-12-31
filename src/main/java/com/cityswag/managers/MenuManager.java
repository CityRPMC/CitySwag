package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.PublishForm;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.menus.SwagDialogs;
import com.cityswag.menus.SwagGui;
import com.cityswag.painting.PaintSession;
import com.cityswag.tailoring.GarmentItem;
import com.cityswag.tailoring.Infusion;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.tailoring.TailorSession;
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
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Native GUI manager handling the Loom Clothing Atelier, Starter Preset Picker,
 * Multi-Slot Saved Drafts, Outfit Layer Picker, Blueprint Publishing,
 * Phase 3 1-Click Tailoring Bench, Infusion Retrofitting, Steam Repair,
 * Public Lookbook, and Staff Moderation.
 */
public class MenuManager extends Manager implements Listener {

    /** Locates a specific CitySwag garment in a player's worn armor or main storage slots. */
    public record LocatedGarment(boolean worn, EquipmentSlot armorSlot, int storageIndex, String garmentUuid) {
        public ItemStack resolve(Player player) {
            PlayerInventory inv = player.getInventory();
            ItemStack stack = worn ? inv.getItem(armorSlot) : inv.getStorageContents()[storageIndex];
            if (!GarmentItem.isGarment(stack)) return null;
            if (garmentUuid != null) {
                String curUuid = GarmentItem.getGarmentUuid(stack);
                if (curUuid != null && !garmentUuid.equals(curUuid)) return null;
            }
            return stack;
        }

        public void writeBack(Player player, ItemStack updated) {
            PlayerInventory inv = player.getInventory();
            if (worn) {
                inv.setItem(armorSlot, updated);
            } else {
                ItemStack[] storage = inv.getStorageContents();
                storage[storageIndex] = updated;
                inv.setStorageContents(storage);
            }
        }
    }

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

    private boolean hasNearbyLoomOrBypass(Player player) {
        if (player.hasPermission("cityswag.command.template")) return true;
        if (CitySwag.getPaintManager().getNearbyRememberedLoom(player) != null) return true;
        Text.send(player, "loom-required");
        return false;
    }

    // ---- 1. Loom Clothing Atelier Hub (Design Studio + Tailoring & Care) ----

    public void openAtelier(Player player) {
        String title = Configuration.getGuis().getString("atelier.title", "<dark_gray>Clothing Atelier");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        boolean canDesign = player.hasPermission("cityswag.design");
        int draftCount = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).size();
        int maxDrafts = CitySwag.getPaintManager().getMaxDraftSlots(player);
        int tailorableCount = CitySwag.getTailorManager().listTailorableDesigns(player).size();

        if (canDesign) {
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
                    "<gray>or register a finished blueprint.",
                    "",
                    "<yellow>Click to view your drafts"), e -> {
                clickSound(player);
                openDrafts(player);
            });
        }

        gui.set(canDesign ? 15 : 13, SwagGui.leatherItem(Material.LEATHER_CHESTPLATE, 0xD4AC6E,
                "<green><bold>Public Lookbook",
                "<gray>Browse published clothing lines across",
                "<gray>CityRP, filter by Brand, and upvote",
                "<gray>your favorite designs.",
                "",
                "<yellow>Click to open Lookbook"), e -> {
            clickSound(player);
            openLookbook(player, null, false, 0);
        });

        // Row 2: Phase 3 Tailoring, Infusions, Cargo Pockets & Steam Repair
        gui.set(19, SwagGui.item(Material.SHEARS,
                "<gold><bold>Tailor & Patterns <gray>(" + tailorableCount + ")",
                "<gray>1-click tailor physical garments using",
                "<gray>Standard, Refined, or Prime fabrics & dyes,",
                "<gray>or print 16-use Master Patterns.",
                "",
                "<yellow>Click to open Tailoring Catalog"), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openTailorCatalog(player, 0);
        });

        gui.set(21, SwagGui.item(Material.SMITHING_TABLE,
                "<light_purple><bold>Stitch Infusions",
                "<gray>Retrofit Cargo Pockets, Kevlar Padding,",
                "<gray>Fleet Soles, Shock Cushion, Thermal, or",
                "<gray>Hydro Weave into existing garments.",
                "",
                "<yellow>Click to choose a garment"), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openRetrofitPicker(player);
        });

        gui.set(23, SwagGui.item(Material.BUNDLE,
                "<aqua><bold>Worn Cargo Pockets",
                "<gray>Open the concealed interior pockets of",
                "<gray>your currently worn Cargo Shirt & Pants.",
                "<dark_gray>Shortcut: /swag pockets",
                "",
                "<yellow>Click to open Cargo Pockets"), e -> {
            clickSound(player);
            CitySwag.getTailorManager().openWornPockets(player);
        });

        gui.set(25, SwagGui.item(Material.POTION,
                "<aqua><bold>Steam & Press Repair",
                "<gray>Restore worn, creased, or frayed garments",
                "<gray>back to <green>100% Crisp</green> Condition.",
                "",
                "<yellow>Click to steam garments"), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openSteamRepair(player);
        });

        if (player.hasPermission("cityswag.command.staff")) {
            gui.set(27, SwagGui.item(Material.RECOVERY_COMPASS, "<red><bold>Staff Moderation",
                    "<gray>Review or revoke published designs.",
                    "",
                    "<yellow>Click to open Staff Menu"), e -> {
                clickSound(player);
                openStaff(player, null, 0);
            });
        }

        gui.set(31, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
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
                    "<green>Shift + Left-Click <gray>to Publish blueprint",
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
        String title = Configuration.getGuis().getString("publish.title", "<dark_gray>Publish Clothing Blueprint");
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

        gui.set(10, SwagGui.item(Material.NAME_TAG,
                "<aqua><bold>Name: <white>" + Text.escape(form.getName()),
                "<gray>Garment Type: <white>" + form.getDraft().getGarment().title(),
                "",
                "<yellow>Click to edit in dialog"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        List<String> brandLore = new ArrayList<>();
        if (form.isCorporate()) {
            brandLore.add("<gray>Publishing under CityCorp business:");
            brandLore.add("<gold>● " + Text.escape(form.getBrandName()) + " <dark_gray>(Corp #" + form.getCorpId() + ")");
            brandLore.add("<gray>Employees granted <white>Tailor Garments</white> in");
            brandLore.add("<gray>/corp roles can tailor this blueprint.");
        } else {
            brandLore.add("<gray>Publishing as an <white>Independent</white> designer.");
            brandLore.add("<gray>Only you (or Master Pattern holders) can tailor copies.");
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

        gui.set(12, SwagGui.item(Material.BOOK,
                "<yellow><bold>Collection: <white>" + Text.escape(form.getCollection()),
                "<gray>Groups matching pieces together in the",
                "<gray>Lookbook and 4-piece Collection Synergy (+10%).",
                "",
                "<yellow>Click to edit in dialog"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        String edTitle = form.isLimitedEdition()
                ? (form.getMaxEditions() + " Copies (Hand-Tailored Only)")
                : "Unlimited (Master Pattern & Factory Eligible)";
        gui.set(13, SwagGui.item(Material.AMETHYST_SHARD,
                "<light_purple><bold>Editions: <white>" + edTitle,
                "<gray>Limited Editions stamp <white>#1 of N</white> on each",
                "<gray>piece and cannot print Master Patterns.",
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
        pubLore.add("<dark_gray>Tailor copies (including #1) at any Loom.");
        pubLore.add("");
        pubLore.add(covOk
                ? "<green>Click to register blueprint!"
                : "<red>Paint more of the garment before publishing.");

        gui.set(16, SwagGui.item(covOk ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                covOk ? "<green><bold>Confirm & Register Blueprint" : "<red><bold>More Coverage Needed",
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

    // ---- 6. Phase 3 Tailoring Catalog & 1-Click Tailoring Bench ----

    public void openTailorCatalog(Player player, int page) {
        TailorManager tm = CitySwag.getTailorManager();
        List<Design> list = tm.listTailorableDesigns(player);

        int perPage = 45;
        int maxPage = Math.max(0, (list.size() - 1) / perPage);
        int safePage = Math.clamp(page, 0, maxPage);

        String rawTitle = Configuration.getGuis().getString("tailor-list.title", "<dark_gray>Tailoring Catalog · Page %page%")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (list.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK, "<yellow>No Tailorable Blueprints",
                    "<gray>You can tailor blueprints when:",
                    "<white>• <gray>You published an Independent design",
                    "<white>• <gray>Your /corp role has <gold>Tailor Garments</gold> (or Owner)",
                    "<white>• <gray>You hold a <gold>Master Pattern</gold> in your inventory"), null);
        }

        int start = safePage * perPage;
        for (int i = 0; i < perPage && (start + i) < list.size(); i++) {
            Design design = list.get(start + i);
            boolean direct = tm.canTailorDirectly(player, design);
            int patSlot = direct ? -1 : tm.findHeldPatternSlot(player, design);
            int patUses = patSlot >= 0 ? GarmentItem.getPatternUses(player.getInventory().getStorageContents()[patSlot]) : 0;

            String editionInfo = design.isLimitedEdition()
                    ? ("<light_purple>Limited · " + design.getMintedCount() + "/" + design.getMaxEditions()
                            + (design.isSoldOut() ? " <red>(SOLD OUT)" : ""))
                    : ("<gray>Unlimited · " + design.getMintedCount() + " tailored");

            List<String> lore = new ArrayList<>();
            lore.add("<gold>" + Text.escape(design.getBrandName()) + " <dark_gray>· <aqua>" + Text.escape(design.getCollection()));
            lore.add("<gray>Slot: <white>" + design.getType().title() + " <dark_gray>· " + editionInfo);
            lore.add(direct
                    ? "<green>✔ Direct Brand Authorization"
                    : ("<gold>✦ Held Master Pattern (" + patUses + " runs left)"));
            lore.add("");
            lore.add(design.isSoldOut()
                    ? "<red>Sold Out — Limited Edition cap reached"
                    : "<yellow>Click to open 1-Click Tailoring Bench");

            gui.set(i, SwagGui.leatherItem(
                    design.getType().leatherMaterial,
                    design.getDominantRgb(),
                    "<white><bold>" + Text.escape(design.getName()),
                    lore
            ), e -> {
                if (design.isSoldOut()) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    return;
                }
                clickSound(player);
                openTailorBench(player, tm.getOrCreateSession(player, design));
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
                openTailorCatalog(player, safePage - 1);
            });
        }
        if (safePage < maxPage) {
            gui.set(50, SwagGui.item(Material.ARROW, "<yellow>Next Page"), e -> {
                clickSound(player);
                openTailorCatalog(player, safePage + 1);
            });
        }
        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    public void openTailorBench(Player player, TailorSession session) {
        TailorManager tm = CitySwag.getTailorManager();
        Design design = session.getDesign();
        QualityTier tier = session.getTier();

        String rawTitle = Configuration.getGuis().getString("tailor-bench.title", "<dark_gray>Tailor — %name%")
                .replace("%name%", Text.escape(design.getName()));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        boolean direct = tm.canTailorDirectly(player, design);
        int patSlot = direct ? -1 : tm.findHeldPatternSlot(player, design);
        int patUses = patSlot >= 0 ? GarmentItem.getPatternUses(player.getInventory().getStorageContents()[patSlot]) : 0;

        // Slot 10: Preview of Resulting Garment
        int nextEdition = design.getMintedCount() + 1;
        String nextEdLabel = design.isLimitedEdition()
                ? ("#" + nextEdition + " of " + design.getMaxEditions())
                : ("#" + nextEdition + " (Unlimited)");

        List<String> previewLore = new ArrayList<>();
        previewLore.add("<gold>" + Text.escape(design.getBrandName()) + " <dark_gray>· <aqua>" + Text.escape(design.getCollection()));
        previewLore.add("<gray>Next Copy: <white>" + nextEdLabel);
        previewLore.add("<gray>Quality: " + tier.badge(tier.qualityScore()) + " <dark_gray>(" + tier.maxConditionHits() + " hit durability)");
        previewLore.add(direct
                ? "<green>● Brand Tailor Access"
                : (patSlot >= 0 ? "<gold>● Using Master Pattern (" + patUses + " runs left)" : "<red>● No Pattern Held"));
        if (!session.getSelectedInfusions().isEmpty()) {
            previewLore.add("");
            for (String infId : session.getSelectedInfusions()) {
                Infusion inf = tm.getInfusions().get(infId);
                if (inf != null) previewLore.add(inf.badgeLine(tier, 0));
            }
        }

        gui.set(10, SwagGui.leatherItem(
                design.getType().leatherMaterial,
                design.getDominantRgb(),
                "<white><bold>" + Text.escape(design.getName()),
                previewLore
        ), null);

        // Slot 12: 1-Click Quality Tier & Fabric Option Selector
        List<NexoHook.IngredientSpec> fabricOpts = tier.fabricOptions(tm.slotFabricCount(design.getType()));
        NexoHook.IngredientSpec activeFabric = tm.selectedFabricSpec(design, tier, session.getFabricOptionIndex());
        List<String> tierLore = new ArrayList<>();
        tierLore.add("<gray>Quality Score: " + tier.badge(tier.qualityScore()));
        tierLore.add("<gray>Durability: <white>" + tier.maxConditionHits() + " combat hits <gray>before 0%");
        tierLore.add("<gray>Selected Fabric: <white>" + activeFabric.amount() + "x " + activeFabric.displayName());
        if (fabricOpts.size() > 1) {
            tierLore.add("<dark_gray>Alternatives available (" + fabricOpts.size() + " fabrics)");
        }
        if (!tier.extraIngredients().isEmpty()) {
            String extras = String.join(", ", tier.extraIngredients().stream()
                    .map(s -> s.amount() + "x " + s.displayName()).toList());
            tierLore.add("<gray>Pigment/Boosters: <gold>" + extras);
        }
        tierLore.add("");
        tierLore.add("<yellow>Left-Click <gray>to cycle Tier (Standard → Refined → Prime)");
        if (fabricOpts.size() > 1) {
            tierLore.add("<yellow>Right-Click <gray>to switch fabric option");
        }

        gui.set(12, SwagGui.item(activeFabric.iconMaterial(),
                tier.colorTag() + "<bold>Fabric Tier: " + tier.displayName(),
                tierLore), event -> {
            clickSound(player);
            if (event.getClick() == ClickType.RIGHT && fabricOpts.size() > 1) {
                session.setFabricOptionIndex(session.getFabricOptionIndex() + 1);
            } else {
                session.cycleTier();
            }
            openTailorBench(player, session);
        });

        // Slot 14: Live Ingredient & Proportional Dye Breakdown
        List<NexoHook.IngredientSpec> required = tm.computeTailorIngredients(session);
        List<String> missing = NexoHook.findMissing(player, required);
        List<String> reqLore = new ArrayList<>();
        reqLore.add("<gray>Proportional CIE L*a*b* dyes + fabrics:");
        for (NexoHook.IngredientSpec spec : required) {
            int have = NexoHook.countInStorage(player, spec);
            boolean ok = have >= spec.amount();
            reqLore.add((ok ? "<green>✔ " : "<red>✘ ") + "<white>" + spec.amount() + "x " + Text.escape(spec.displayName())
                    + " <dark_gray>(" + have + " in inv)");
        }
        if (tier.fee() > 0) {
            reqLore.add("<gold>$ <white>Tailoring Fee: <gold>" + VaultHook.format(tier.fee()));
        }

        gui.set(14, SwagGui.item(Material.CRAFTING_TABLE,
                "<aqua><bold>Required Materials",
                reqLore), null);

        // Slot 16: 1-Click Tailor Button
        boolean authOk = direct || patSlot >= 0;
        boolean canCraft = authOk && !design.isSoldOut() && missing.isEmpty();
        List<String> craftLore = new ArrayList<>(reqLore);
        craftLore.add("");
        if (design.isSoldOut()) {
            craftLore.add("<red>Limited Edition is sold out.");
        } else if (!authOk) {
            craftLore.add("<red>Master Pattern exhausted.");
        } else if (!missing.isEmpty()) {
            craftLore.add("<red>Gather missing materials to tailor.");
        } else {
            craftLore.add("<green>Click to tailor 1x " + Text.escape(design.getName()) + "!");
        }

        gui.set(16, SwagGui.item(canCraft ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                canCraft ? "<green><bold>Tailor Garment (1-Click)" : "<red><bold>Missing Materials",
                craftLore), e -> {
            if (tm.tailorGarment(player, session)) {
                openTailorBench(player, session);
            }
        });

        // Row 3 (Slots 28..34): Optional Functional Infusions (up to maxInfusions)
        int maxInf = tm.getMaxInfusionsPerGarment();
        List<Infusion> compatible = tm.getCompatibleInfusions(design.getType());
        int[] infSlots = {28, 29, 30, 31, 32, 33, 34};
        for (int i = 0; i < compatible.size() && i < infSlots.length; i++) {
            Infusion inf = compatible.get(i);
            boolean chosen = session.getSelectedInfusions().contains(inf.getId());
            List<String> infLore = new ArrayList<>();
            infLore.add("<gray>" + Text.escape(inf.describeForTier(tier)));
            infLore.add("");
            infLore.add("<gray>Additional Reagents:");
            for (NexoHook.IngredientSpec sp : inf.getIngredients()) {
                int have = NexoHook.countInStorage(player, sp);
                infLore.add((have >= sp.amount() ? "<green>✔ " : "<yellow>• ")
                        + "<white>" + sp.amount() + "x " + Text.escape(sp.displayName()) + " <dark_gray>(" + have + ")");
            }
            infLore.add("");
            infLore.add(chosen
                    ? "<green>● Selected (" + session.getSelectedInfusions().size() + "/" + maxInf + ") — Click to remove"
                    : "<yellow>Click to include infusion (max " + maxInf + ")");

            gui.set(infSlots[i], SwagGui.withGlint(SwagGui.item(
                    inf.getIcon(),
                    (chosen ? "<light_purple><bold>✦ " : "<white><bold>") + Text.escape(inf.getName()),
                    infLore
            ), chosen), e -> {
                clickSound(player);
                session.toggleInfusion(inf.getId(), maxInf);
                openTailorBench(player, session);
            });
        }

        // Bottom Bar: Back (45), Print 16-Use Master Pattern (49), Close (53)
        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>← Back to Tailoring Catalog"), e -> {
            clickSound(player);
            openTailorCatalog(player, 0);
        });

        int patMaxUses = Math.max(1, Configuration.getTailoring().getInt("master-pattern.uses", 16));
        List<NexoHook.IngredientSpec> patReqs = NexoHook.parseList(
                Configuration.getTailoring().getStringList("master-pattern.ingredients"));
        if (design.isLimitedEdition()) {
            gui.set(49, SwagGui.item(Material.GRAY_DYE,
                    "<gray>Master Pattern Unavailable",
                    "<dark_gray>Limited Edition designs are hand-tailored",
                    "<dark_gray>only and cannot print Master Patterns."), null);
        } else if (!tm.canPrintPattern(player, design)) {
            gui.set(49, SwagGui.item(Material.GRAY_DYE,
                    "<gray>Print " + patMaxUses + "-Use Master Pattern <red>(Locked)",
                    "<gray>Requires Corp Owner or the",
                    "<gold>Print Master Patterns</gold> <gray>role in /corp."), null);
        } else {
            List<String> patLore = new ArrayList<>();
            patLore.add("<gray>Prints a physical <white>" + patMaxUses + "-run</white> pattern cartridge.");
            patLore.add("<gray>Hold at any Loom to tailor copies, or load");
            patLore.add("<gray>into an automated Garment Factory.");
            patLore.add("");
            for (NexoHook.IngredientSpec sp : patReqs) {
                int have = NexoHook.countInStorage(player, sp);
                patLore.add((have >= sp.amount() ? "<green>✔ " : "<red>✘ ")
                        + "<white>" + sp.amount() + "x " + Text.escape(sp.displayName()) + " <dark_gray>(" + have + ")");
            }
            patLore.add("");
            patLore.add("<yellow>Click to print Master Pattern");

            gui.set(49, SwagGui.item(Material.FLOW_BANNER_PATTERN,
                    "<gold><bold>Print " + patMaxUses + "-Use Master Pattern",
                    patLore), e -> {
                if (tm.printMasterPattern(player, design)) {
                    openTailorBench(player, session);
                }
            });
        }

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 7. Stitch Infusions (Retrofit Existing Garments at a Loom) ----

    private List<LocatedGarment> findPlayerGarments(Player player) {
        List<LocatedGarment> out = new ArrayList<>();
        PlayerInventory inv = player.getInventory();
        EquipmentSlot[] armorOrder = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot eq : armorOrder) {
            ItemStack piece = inv.getItem(eq);
            if (GarmentItem.isGarment(piece)) {
                out.add(new LocatedGarment(true, eq, -1, GarmentItem.getGarmentUuid(piece)));
            }
        }
        ItemStack[] storage = inv.getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            if (GarmentItem.isGarment(storage[i])) {
                out.add(new LocatedGarment(false, null, i, GarmentItem.getGarmentUuid(storage[i])));
            }
        }
        return out;
    }

    public void openRetrofitPicker(Player player) {
        TailorManager tm = CitySwag.getTailorManager();
        int maxInf = tm.getMaxInfusionsPerGarment();

        String title = Configuration.getGuis().getString("retrofit.title", "<dark_gray>Stitch Infusions (Retrofit)");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        List<LocatedGarment> eligible = findPlayerGarments(player).stream()
                .filter(loc -> {
                    ItemStack st = loc.resolve(player);
                    return st != null && GarmentItem.getInfusionIds(st).size() < maxInf;
                })
                .toList();

        if (eligible.isEmpty()) {
            gui.set(13, SwagGui.item(Material.KNOWLEDGE_BOOK, "<gray>No Eligible Garments Found",
                    "<gray>Carry or wear a CitySwag garment with",
                    "<gray>fewer than <white>" + maxInf + " infusions</white> to stitch upgrades."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < eligible.size() && i < slots.length; i++) {
            LocatedGarment loc = eligible.get(i);
            ItemStack st = loc.resolve(player);
            if (st == null) continue;

            ItemStack icon = st.clone();
            List<String> curInf = GarmentItem.getInfusionIds(st);
            QualityTier tier = GarmentItem.getQualityTier(st);
            gui.set(slots[i], SwagGui.leatherItem(
                    st.getType(),
                    icon.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm
                            ? lm.getColor().asRGB() : 0xA06540,
                    (loc.worn() ? "<gold>[Worn] " : "") + "<white><bold>" + Text.escape(GarmentItem.getDesignName(st)),
                    "<gray>Quality: " + tier.badge(GarmentItem.getQualityScore(st)),
                    "<gray>Infusion Slots: <light_purple>" + curInf.size() + "/" + maxInf,
                    "",
                    "<yellow>Click to choose an infusion to stitch"
            ), e -> {
                clickSound(player);
                openRetrofitBench(player, loc);
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>← Back to Clothing Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    public void openRetrofitBench(Player player, LocatedGarment located) {
        ItemStack target = located.resolve(player);
        TailorManager tm = CitySwag.getTailorManager();
        int maxInf = tm.getMaxInfusionsPerGarment();

        if (target == null || GarmentItem.getInfusionIds(target).size() >= maxInf) {
            openRetrofitPicker(player);
            return;
        }

        QualityTier tier = GarmentItem.getQualityTier(target);
        Garment slot = tm.resolveGarmentSlot(target);
        List<String> existing = GarmentItem.getInfusionIds(target);

        SwagGui gui = new SwagGui(4, Text.mini("<dark_gray>Infuse — " + Text.escape(GarmentItem.getDesignName(target))));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        List<Infusion> compatible = tm.getCompatibleInfusions(slot);
        int[] infSlots = {10, 11, 12, 13, 14, 15, 16};
        for (int i = 0; i < compatible.size() && i < infSlots.length; i++) {
            Infusion inf = compatible.get(i);
            boolean already = existing.contains(inf.getId());
            List<String> missing = NexoHook.findMissing(player, inf.getIngredients());

            List<String> lore = new ArrayList<>();
            lore.add("<gray>" + Text.escape(inf.describeForTier(tier)));
            lore.add("");
            for (NexoHook.IngredientSpec sp : inf.getIngredients()) {
                int have = NexoHook.countInStorage(player, sp);
                lore.add((have >= sp.amount() ? "<green>✔ " : "<red>✘ ")
                        + "<white>" + sp.amount() + "x " + Text.escape(sp.displayName()) + " <dark_gray>(" + have + ")");
            }
            lore.add("");
            lore.add(already
                    ? "<green>● Already stitched into this garment"
                    : (missing.isEmpty() ? "<yellow>Click to permanently stitch infusion!" : "<red>Missing reagents"));

            gui.set(infSlots[i], SwagGui.withGlint(SwagGui.item(
                    inf.getIcon(),
                    (already ? "<green><bold>✔ " : "<light_purple><bold>✦ ") + Text.escape(inf.getName()),
                    lore
            ), already), e -> {
                if (already) return;
                ItemStack live = located.resolve(player);
                if (live == null) {
                    openRetrofitPicker(player);
                    return;
                }
                if (tm.retrofitInfusion(player, live, inf)) {
                    located.writeBack(player, live);
                    if (GarmentItem.getInfusionIds(live).size() >= maxInf) {
                        openRetrofitPicker(player);
                    } else {
                        openRetrofitBench(player, located);
                    }
                }
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>← Back to Garment List"), e -> {
            clickSound(player);
            openRetrofitPicker(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 8. Steam & Press Repair Menu ----

    public void openSteamRepair(Player player) {
        String title = Configuration.getGuis().getString("steam.title", "<dark_gray>Steam & Press Repair");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        List<NexoHook.IngredientSpec> cost = NexoHook.parseList(
                Configuration.getTailoring().getStringList("steam-repair.ingredients"));

        List<LocatedGarment> wornOrDamaged = findPlayerGarments(player).stream()
                .filter(loc -> {
                    ItemStack st = loc.resolve(player);
                    return st != null && GarmentItem.getConditionHits(st) > 0;
                })
                .toList();

        if (wornOrDamaged.isEmpty()) {
            gui.set(13, SwagGui.item(Material.EMERALD, "<green>All Garments Are 100% Crisp!",
                    "<gray>None of the CitySwag garments you are",
                    "<gray>wearing or carrying need Steam Repair."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < wornOrDamaged.size() && i < slots.length; i++) {
            LocatedGarment loc = wornOrDamaged.get(i);
            ItemStack st = loc.resolve(player);
            if (st == null) continue;

            int pct = GarmentItem.getConditionPercent(st);
            int rgb = st.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm
                    ? lm.getColor().asRGB() : 0xA06540;

            List<String> lore = new ArrayList<>();
            lore.add("<gray>Current Condition: " + GarmentItem.formatConditionBadge(pct));
            lore.add("");
            lore.add("<gray>Steam Cost:");
            for (NexoHook.IngredientSpec sp : cost) {
                int have = NexoHook.countInStorage(player, sp);
                lore.add((have >= sp.amount() ? "<green>✔ " : "<red>✘ ")
                        + "<white>" + sp.amount() + "x " + Text.escape(sp.displayName()) + " <dark_gray>(" + have + ")");
            }
            lore.add("");
            lore.add("<aqua>Click to Steam Repair to <green>100% Crisp</green>!");

            gui.set(slots[i], SwagGui.leatherItem(
                    st.getType(),
                    rgb,
                    (loc.worn() ? "<gold>[Worn] " : "") + "<white><bold>" + Text.escape(GarmentItem.getDesignName(st)),
                    lore
            ), e -> {
                ItemStack live = loc.resolve(player);
                if (live == null) {
                    openSteamRepair(player);
                    return;
                }
                if (CitySwag.getTailorManager().steamRepair(player, live)) {
                    loc.writeBack(player, live);
                    openSteamRepair(player);
                }
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>← Back to Clothing Atelier"), e -> {
            clickSound(player);
            openAtelier(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 9. Public Lookbook (/swag designs, /swag lookbook) ----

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
                    : ("<gray>Unlimited · " + design.getMintedCount() + " tailored");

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

    // ---- 10. Staff Moderation Menu (/swag staff) ----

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
