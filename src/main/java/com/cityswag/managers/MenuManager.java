package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.closet.ClosetOutfit;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import com.cityswag.designs.PublishForm;
import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.MinetorioPowerHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.mannequin.Mannequin;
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
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * GUI manager for the Loom menu, templates, drafts, preview layers, publishing,
 * tailoring, upgrades, repairs, lookbook, and staff tools.
 */
public class MenuManager extends Manager implements Listener {

    public record LocatedGarment(
            boolean worn,
            EquipmentSlot armorSlot,
            Garment accessorySlot,
            int storageIndex,
            String garmentUuid
    ) {
        public ItemStack resolve(Player player) {
            ItemStack stack;
            if (accessorySlot != null) {
                AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
                stack = acc == null ? null : acc.get(accessorySlot);
            } else {
                PlayerInventory inv = player.getInventory();
                stack = worn ? inv.getItem(armorSlot) : inv.getStorageContents()[storageIndex];
            }
            if (!GarmentItem.isGarment(stack)) return null;
            if (garmentUuid != null) {
                String curUuid = GarmentItem.getGarmentUuid(stack);
                if (curUuid != null && !garmentUuid.equals(curUuid)) return null;
            }
            return stack;
        }

        public void writeBack(Player player, ItemStack updated) {
            if (accessorySlot != null) {
                AccessoryLoadout acc = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
                acc.set(accessorySlot, updated);
                CitySwag.getDatabaseManager().saveAccessoryLoadout(acc);
                return;
            }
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
        } else if (event.getClickedInventory() == event.getView().getBottomInventory()) {
            gui.handleBottomClick(event);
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

    // ---- 1. Main Loom Menu ----

    public void openAtelier(Player player) {
        String title = Configuration.getGuis().getString("atelier.title", "<dark_gray>Clothing Studio");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        boolean canDesign = player.hasPermission("cityswag.design");
        int draftCount = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).size();
        int maxDrafts = CitySwag.getPaintManager().getMaxDraftSlots(player);
        int tailorableCount = CitySwag.getTailorManager().listTailorableDesigns(player).size();

        if (canDesign) {
            gui.set(11, SwagGui.item(Material.BRUSH, "<gold>New Draft",
                    "<gray>Start a new piece from a template",
                    "<gray>or a blank canvas.",
                    "",
                    "<yellow>Click to pick a template"), e -> {
                clickSound(player);
                openPresets(player, () -> openAtelier(player), "Menu");
            });

            gui.set(13, SwagGui.item(Material.WRITABLE_BOOK,
                    "<aqua>Saved Drafts <gray>(" + draftCount + "/" + maxDrafts + ")",
                    "<gray>Keep painting, rename, or publish",
                    "<gray>your saved drafts.",
                    "",
                    "<yellow>Click to open"), e -> {
                clickSound(player);
                openDrafts(player);
            });
        }

        gui.set(canDesign ? 15 : 13, SwagGui.leatherItem(Material.LEATHER_CHESTPLATE, 0xD4AC6E,
                "<green>Lookbook",
                "<gray>Browse published clothes, filter",
                "<gray>by brand, and upvote designs.",
                "",
                "<yellow>Click to open"), e -> {
            clickSound(player);
            openLookbook(player, null, false, 0);
        });

        if (canDesign) {
            gui.set(19, SwagGui.item(Material.SHEARS,
                    "<gold>Tailor <gray>(" + tailorableCount + ")",
                    "<gray>Craft clothes from your designs",
                    "<gray>or print 16-use patterns.",
                    "",
                    "<yellow>Click to open"), e -> {
                if (!hasNearbyLoomOrBypass(player)) return;
                clickSound(player);
                openTailorCatalog(player, 0);
            });

            gui.set(21, SwagGui.item(Material.SMITHING_TABLE,
                    "<aqua>Add Upgrades",
                    "<gray>Add linings to clothes or set",
                    "<gray>more ore into custom jewelry.",
                    "",
                    "<yellow>Click to pick an item"), e -> {
                if (!hasNearbyLoomOrBypass(player)) return;
                clickSound(player);
                openRetrofitPicker(player);
            });
        }

        gui.set(canDesign ? 23 : 20, SwagGui.item(Material.BUNDLE,
                "<aqua>Pockets & Bag",
                "<gray>Open pockets on your worn",
                "<gray>shirt, pants, and wearable bag.",
                "<dark_gray>/swag pockets",
                "",
                "<yellow>Click to open"), e -> {
            clickSound(player);
            CitySwag.getTailorManager().openWornPockets(player);
        });

        gui.set(canDesign ? 22 : 21, SwagGui.item(Material.DIAMOND,
                "<light_purple>Jewelry & Bags",
                "<gray>Equip eyewear, chains, watches,",
                "<gray>rings, pins, and wearable bags.",
                "<dark_gray>/swag jewelry",
                "",
                "<yellow>Click to open"), e -> {
            clickSound(player);
            openAccessories(player);
        });

        gui.set(canDesign ? 24 : 23, SwagGui.item(Material.BLAST_FURNACE,
                "<gold>Melt Jewelry (85%)",
                "<gray>Melt unequipped jewelry back into",
                "<gray>85% of its blocks or ingots.",
                "<dark_gray>/swag melt",
                "",
                "<yellow>Click to open"), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openMeltPicker(player);
        });

        gui.set(canDesign ? 25 : 24, SwagGui.item(Material.POTION,
                "<aqua>Repair Clothes",
                "<gray>Restore worn clothes back",
                "<gray>to 100% condition.",
                "",
                "<yellow>Click to open"), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openSteamRepair(player);
        });

        gui.set(canDesign ? 30 : 22, SwagGui.item(Material.CHEST,
                "<aqua>Wardrobe Closet",
                "<gray>Store and swap up to 5",
                "<gray>saved outfits at a Loom.",
                "<dark_gray>/swag closet",
                "",
                "<yellow>Click to open"), e -> {
            clickSound(player);
            openCloset(player);
        });

        if (canDesign) {
            ArmorStand targetStand = CitySwag.getMannequinManager().findTargetArmorStand(player);
            List<Mannequin> myMannequins = CitySwag.getMannequinManager().listAccessible(player);
            if (targetStand != null && !CitySwag.getMannequinManager().isMannequin(targetStand)) {
                gui.set(32, SwagGui.item(Material.ARMOR_STAND, "<gold>Set Up Mannequin",
                        "<gray>Register the Armor Stand you're",
                        "<gray>looking at as a shop showcase.",
                        "",
                        "<yellow>Click to set up"), e -> {
                    clickSound(player);
                    SwagDialogs.openMannequinSetup(player, targetStand);
                });
            } else if (!myMannequins.isEmpty()) {
                gui.set(32, SwagGui.item(Material.ARMOR_STAND,
                        "<gold>Mannequins <gray>(" + myMannequins.size() + ")",
                        "<gray>View your shop mannequins.",
                        "<dark_gray>/swag mannequin",
                        "",
                        "<yellow>Click to view"), e -> {
                    clickSound(player);
                    openMannequinList(player);
                });
            }
        }

        if (player.hasPermission("cityswag.command.staff")) {
            gui.set(27, SwagGui.item(Material.RECOVERY_COMPASS, "<red>Staff Tools",
                    "<gray>View or remove published designs.",
                    "",
                    "<yellow>Click to open"), e -> {
                clickSound(player);
                openStaff(player, null, 0);
            });
        }

        org.bukkit.block.Block loom = CitySwag.getPaintManager().getNearbyRememberedLoom(player);
        if (canDesign && loom != null && CitySwag.getFactoryManager().detectUnregisteredLayout(loom) != null) {
            gui.set(29, SwagGui.item(Material.PISTON, "<gold>Set Up Factory",
                    "<gray>Turn this [Barrel] [Loom] [Barrel]",
                    "<gray>into an automated clothing factory.",
                    "",
                    "<yellow>Click to set up"), e -> {
                clickSound(player);
                SwagDialogs.openFactorySetup(player, loom);
            });
        } else if (canDesign && !CitySwag.getFactoryManager().listAccessibleFactories(player).isEmpty()) {
            int fCount = CitySwag.getFactoryManager().listAccessibleFactories(player).size();
            gui.set(29, SwagGui.item(Material.LOOM, "<gold>Factories <gray>(" + fCount + ")",
                    "<gray>Check your active clothing factories.",
                    "",
                    "<yellow>Click to view"), e -> {
                clickSound(player);
                openFactoryList(player);
            });
        }

        gui.set(31, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.set(33, SwagGui.item(Material.KNOWLEDGE_BOOK, "<yellow>Guide",
                "<gray>How painting, brands, crafting,",
                "<gray>pockets, and factories work.",
                "",
                "<yellow>Click to open"), e -> {
            clickSound(player);
            SwagDialogs.openGuide(player);
        });

        gui.open(player);
    }

    // ---- 2. Template Picker (Clothes, Jewelry & Bags Tabs) ----

    public void openPresets(Player player) {
        openPresets(player, Garment.Category.CLOTHING, () -> openAtelier(player), "Menu");
    }

    public void openPresets(Player player, Runnable onBack, String backLabel) {
        openPresets(player, Garment.Category.CLOTHING, onBack, backLabel);
    }

    public void openPresets(Player player, Garment.Category activeTab, Runnable onBack, String backLabel) {
        Garment.Category tab = activeTab == null ? Garment.Category.CLOTHING : activeTab;
        String title = Configuration.getGuis().getString("presets.title", "<dark_gray>Pick a Template");
        SwagGui gui = new SwagGui(6, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        // Top Bar Category Tabs (Slots 2, 4, 6)
        gui.set(2, SwagGui.withGlint(SwagGui.leatherItem(Material.LEATHER_CHESTPLATE, 0x3B82F6,
                (tab == Garment.Category.CLOTHING ? "<gold>" : "<white>") + "Clothes",
                "<gray>Hats, Shirts, Pants & Boots",
                "",
                tab == Garment.Category.CLOTHING ? "<green>Selected" : "<yellow>Click to view"),
                tab == Garment.Category.CLOTHING), e -> {
            clickSound(player);
            openPresets(player, Garment.Category.CLOTHING, onBack, backLabel);
        });

        gui.set(4, SwagGui.withGlint(SwagGui.item(Material.DIAMOND,
                (tab == Garment.Category.JEWELRY ? "<light_purple>" : "<white>") + "Jewelry",
                "<gray>Eyewear, Chains, Watches, Rings & Pins",
                "<dark_gray>16x16 pixel canvas",
                "",
                tab == Garment.Category.JEWELRY ? "<green>Selected" : "<yellow>Click to view"),
                tab == Garment.Category.JEWELRY), e -> {
            clickSound(player);
            openPresets(player, Garment.Category.JEWELRY, onBack, backLabel);
        });

        gui.set(6, SwagGui.withGlint(SwagGui.item(Material.BUNDLE,
                (tab == Garment.Category.BAG ? "<gold>" : "<white>") + "Wearable Bags",
                "<gray>Backpacks, Duffel Bags & Briefcases",
                "<dark_gray>16x16 pixel canvas (6/9/18 slots)",
                "",
                tab == Garment.Category.BAG ? "<green>Selected" : "<yellow>Click to view"),
                tab == Garment.Category.BAG), e -> {
            clickSound(player);
            openPresets(player, Garment.Category.BAG, onBack, backLabel);
        });

        List<Garment> rows = switch (tab) {
            case CLOTHING -> Garment.clothingValues();
            case JEWELRY -> Garment.jewelryValues();
            case BAG -> Garment.bagValues();
        };

        for (int r = 0; r < rows.size() && r < 5; r++) {
            Garment g = rows.get(r);
            int rowBase = (tab == Garment.Category.BAG) ? 18 : (r + 1) * 9;
            int labelCol = (rowBase == 45) ? 46 : rowBase + 1;
            int firstPresetCol = (rowBase == 45) ? 48 : rowBase + 3;
            int maxPresetsInRow = (rowBase == 45) ? 4 : 5;

            gui.set(labelCol, SwagGui.item(Material.NAME_TAG, "<gold>" + g.title(),
                    "<gray>Pick a template on the right."), null);

            List<Preset> presets = Preset.forGarment(g);
            for (int i = 0; i < presets.size() && i < maxPresetsInRow; i++) {
                Preset preset = presets.get(i);
                gui.set(firstPresetCol + i, SwagGui.leatherItem(
                        g.leatherMaterial,
                        preset.iconRgb(),
                        "<white>" + preset.title(),
                        List.of(
                                "<gray>" + preset.description(),
                                "<dark_gray>Slot: " + g.title(),
                                "",
                                "<yellow>Click to start painting"
                        )
                ), e -> {
                    player.closeInventory();
                    clickSound(player);
                    boolean canFloat = player.hasPermission("cityswag.command.template");
                    CitySwag.getPaintManager().createAndOpenPreset(player, preset, canFloat);
                });
            }
        }

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to " + backLabel), e -> {
            clickSound(player);
            onBack.run();
        });

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 3. Saved Drafts ----

    public void openDrafts(Player player) {
        List<Draft> drafts = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId());
        int maxDrafts = CitySwag.getPaintManager().getMaxDraftSlots(player);
        String rawTitle = Configuration.getGuis().getString("drafts.title", "<dark_gray>Saved Drafts (%count%/%max%)")
                .replace("%count%", String.valueOf(drafts.size()))
                .replace("%max%", String.valueOf(maxDrafts));

        SwagGui gui = new SwagGui(4, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        if (drafts.isEmpty()) {
            gui.set(13, SwagGui.item(Material.BOOK, "<gray>No Saved Drafts",
                    "<gray>Click <gold>New Draft</gold> below to start one."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < drafts.size() && i < slots.length; i++) {
            Draft draft = drafts.get(i);
            String edited = CitySwag.getDesignManager().formatDate(draft.getUpdatedAt());
            int covPct = (int) Math.round(draft.getPainting().uvCoverage() * 100);
            List<String> lore = List.of(
                    "<gray>Slot: <white>" + draft.getGarment().title() + " <dark_gray>(" + covPct + "% painted)",
                    "<gray>Collection: <aqua>" + Text.escape(draft.getCollection()),
                    "<dark_gray>Edited " + edited,
                    "",
                    "<yellow>Left-Click <gray>to paint",
                    "<aqua>Right-Click <gray>to edit name & collection",
                    "<gold>Press Q (Drop) <gray>to clone a colorway",
                    "<green>Shift + Left-Click <gray>to publish",
                    "<red>Shift + Right-Click <gray>to delete"
            );

            gui.set(slots[i], SwagGui.leatherItem(
                    draft.getGarment().leatherMaterial,
                    draft.getPainting().dominantRgb(),
                    "<white>" + Text.escape(draft.getName()),
                    lore
            ), event -> {
                ClickType click = event.getClick();
                if (click == ClickType.SHIFT_RIGHT) {
                    clickSound(player);
                    SwagDialogs.openConfirmDeleteDraft(player, draft);
                } else if (click == ClickType.DROP || click == ClickType.CONTROL_DROP || click == ClickType.MIDDLE) {
                    clickSound(player);
                    SwagDialogs.openCloneColorway(player, draft, null);
                } else if (click == ClickType.SHIFT_LEFT) {
                    clickSound(player);
                    PublishForm form = CitySwag.getPaintManager().preparePublishForm(player, draft, null);
                    openPublish(player, form, () -> openDrafts(player), "Drafts");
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

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(31, SwagGui.item(Material.BRUSH, "<gold>New Draft",
                "<gray>Start a new piece of clothing."), e -> {
            clickSound(player);
            openPresets(player, () -> openDrafts(player), "Drafts");
        });

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 4. Preview Outfit Layers ----

    public void openOutfitLayers(Player player, PaintSession session) {
        String title = Configuration.getGuis().getString("layers.title", "<dark_gray>Preview Outfit");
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
                        "<gold>Editing: <white>" + Text.escape(session.getDraft().getName()),
                        "<gray>Slot: <white>" + slot.title()
                ), true), null);
                continue;
            }

            String activeKey = session.getOutfitLayerKey(slot);
            boolean bareSelected = (activeKey == null);

            gui.set(rowBase + 1, SwagGui.withGlint(SwagGui.item(
                    bareSelected ? Material.LIME_STAINED_GLASS_PANE : Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "<yellow>None (" + slot.title() + ")",
                    bareSelected ? "<green>Selected" : "<gray>Click to hide " + slot.id()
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
                        "",
                        selected ? "<green>Selected" : "<yellow>Click to preview"
                );
                gui.set(rowBase + 2 + i, SwagGui.withGlint(SwagGui.leatherItem(
                        slot.leatherMaterial,
                        opt.dominantRgb(),
                        "<white>" + Text.escape(opt.label()),
                        lore
                ), selected), e -> {
                    player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.7f, 1.15f);
                    session.setOutfitLayer(slot, opt);
                    openOutfitLayers(player, session);
                });
            }
        }

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Canvas"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.set(47, SwagGui.item(Material.SPONGE, "<yellow>Hide Other Pieces",
                "<gray>Only show the item you are painting."), e -> {
            clickSound(player);
            session.clearOtherLayers();
            openOutfitLayers(player, session);
        });

        gui.set(49, SwagGui.item(Material.EMERALD, "<green>Done"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.set(51, SwagGui.item(Material.ARMOR_STAND, "<aqua>Fill From Latest",
                "<gray>Preview your latest drafts or items",
                "<gray>on the other slots."), e -> {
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

    // ---- 5. Publish Design Menu ----

    public void openPublish(Player player, PublishForm form) {
        boolean hasStudio = CitySwag.getPaintManager().getSession(player.getUniqueId()) != null;
        if (hasStudio) {
            openPublish(player, form, player::closeInventory, "Canvas");
        } else {
            openPublish(player, form, () -> openDrafts(player), "Drafts");
        }
    }

    public void openPublish(Player player, PublishForm form, Runnable onBack, String backLabel) {
        String title = Configuration.getGuis().getString("publish.title", "<dark_gray>Publish Design");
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
                "<aqua>Name: <white>" + Text.escape(form.getName()),
                "<gray>Type: <white>" + form.getDraft().getGarment().title(),
                "",
                "<yellow>Click to edit"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        List<String> brandLore = new ArrayList<>();
        if (form.isCorporate()) {
            brandLore.add("<gray>Company: <gold>" + Text.escape(form.getBrandName()));
            brandLore.add("<gray>Members with <white>Tailor Garments</white>");
            brandLore.add("<gray>in /corp can craft this design.");
        } else {
            brandLore.add("<gray>Personal design.");
            brandLore.add("<gray>Only you (or pattern holders) can craft it.");
        }
        brandLore.add("");
        if (playerCorps.isEmpty()) {
            brandLore.add("<yellow>Click to edit details");
        } else {
            brandLore.add("<yellow>Left-Click <gray>to switch brand");
            brandLore.add("<yellow>Right-Click <gray>to edit details");
        }

        gui.set(11, SwagGui.item(form.isCorporate() ? Material.GOLD_BLOCK : Material.GOLD_INGOT,
                "<gold>Brand: <white>" + Text.escape(form.getBrandName()),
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
                "<yellow>Collection: <white>" + Text.escape(form.getCollection()),
                "<gray>Groups matching 4-piece outfits",
                "<gray>for a +10% set bonus.",
                "",
                "<yellow>Click to edit"), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        String edTitle = form.isLimitedEdition()
                ? (form.getMaxEditions() + " max copies")
                : "Unlimited";
        gui.set(13, SwagGui.item(Material.AMETHYST_SHARD,
                "<light_purple>Copies: <white>" + edTitle,
                "<gray>Limited items track edition numbers",
                "<gray>and can't have patterns printed.",
                "",
                "<yellow>Left-Click <gray>to set max copies",
                "<yellow>Right-Click <gray>for Unlimited"), event -> {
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
        pubLore.add("<gray>Painted: " + (covOk ? "<green>" : "<red>")
                + Math.round(curCov * 100) + "% <dark_gray>(min " + Math.round(minCov * 100) + "%)");
        pubLore.add("<gray>Design Slots: <white>" + activeCount + "/" + maxDesigns);
        if (fee > 0) {
            pubLore.add("<gray>Fee: <gold>" + VaultHook.format(fee));
        }
        pubLore.add("");
        pubLore.add(covOk
                ? "<green>Click to publish"
                : "<red>Paint more of the item first");

        gui.set(16, SwagGui.item(covOk ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                covOk ? "<green>Publish Design" : "<red>Not Enough Painted",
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

        gui.set(18, SwagGui.item(Material.ARROW, "<yellow>Back to " + backLabel), e -> {
            clickSound(player);
            onBack.run();
        });

        gui.set(22, SwagGui.item(Material.WRITABLE_BOOK, "<aqua>Edit Details",
                "<gray>Edit name, brand, collection, and",
                "<gray>copy limit in one form."), e -> {
            clickSound(player);
            SwagDialogs.openPublishDetails(player, form, onBack, backLabel, null);
        });

        gui.set(26, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 6. Tailoring List & Craft Menu ----

    public void openTailorCatalog(Player player, int page) {
        TailorManager tm = CitySwag.getTailorManager();
        List<Design> list = tm.listTailorableDesigns(player);

        int perPage = 45;
        int maxPage = Math.max(0, (list.size() - 1) / perPage);
        int safePage = Math.clamp(page, 0, maxPage);

        String rawTitle = Configuration.getGuis().getString("tailor-list.title", "<dark_gray>Tailoring (%page%)")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (list.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK, "<yellow>No Designs Available",
                    "<gray>Publish a design, get the <gold>Tailor Garments</gold>",
                    "<gray>role in /corp, or carry a <gold>Pattern</gold>."), null);
        }

        int start = safePage * perPage;
        for (int i = 0; i < perPage && (start + i) < list.size(); i++) {
            Design design = list.get(start + i);
            boolean direct = tm.canTailorDirectly(player, design);
            int patSlot = direct ? -1 : tm.findHeldPatternSlot(player, design);
            int patUses = patSlot >= 0 ? GarmentItem.getPatternUses(player.getInventory().getStorageContents()[patSlot]) : 0;

            String editionInfo = design.isLimitedEdition()
                    ? ("<light_purple>" + design.getMintedCount() + "/" + design.getMaxEditions()
                            + (design.isSoldOut() ? " <red>(Sold Out)" : ""))
                    : ("<gray>" + design.getMintedCount() + " crafted");

            List<String> lore = new ArrayList<>();
            lore.add("<gold>" + Text.escape(design.getBrandName()) + " <dark_gray>/ <aqua>" + Text.escape(design.getCollection()));
            lore.add("<gray>" + design.getType().title() + " <dark_gray>| " + editionInfo);
            if (!direct && patSlot >= 0) {
                lore.add("<gold>Using Pattern (" + patUses + " uses left)");
            }
            lore.add("");
            lore.add(design.isSoldOut()
                    ? "<red>Sold out"
                    : "<yellow>Click to craft");

            gui.set(i, SwagGui.designItem(
                    design,
                    "<white>" + Text.escape(design.getName()),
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
        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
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
        Garment slot = design.getType();
        QualityTier tier = session.getTier();

        String rawTitle = Configuration.getGuis().getString("tailor-bench.title", "<dark_gray>Tailor: %name%")
                .replace("%name%", Text.escape(design.getName()));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        boolean direct = tm.canTailorDirectly(player, design);
        int patSlot = direct ? -1 : tm.findHeldPatternSlot(player, design);
        int patUses = patSlot >= 0 ? GarmentItem.getPatternUses(player.getInventory().getStorageContents()[patSlot]) : 0;

        int nextEdition = design.getMintedCount() + 1;
        String nextEdLabel = session.isWeddingRingMode()
                ? "Matched Pair (2x)"
                : (design.isLimitedEdition()
                    ? ("#" + nextEdition + "/" + design.getMaxEditions())
                    : ("#" + nextEdition));

        boolean isPin = (slot == Garment.PIN);
        boolean isStatJewelry = slot.isJewelry() && !isPin;
        int perPieceUnits = isStatJewelry ? tm.effectivePerPieceJewelryUnits(session) : 0;
        JewelryMaterial jMat = session.getJewelryMaterial();

        String tierDisplay;
        if (isPin) {
            tierDisplay = "<white>Cosmetic Pin <dark_gray>(0 weight)";
        } else if (isStatJewelry) {
            tierDisplay = jMat.getColorTag() + jMat.getDisplayName()
                    + " <dark_gray>| <white>" + JewelryMaterial.milestoneTitleForUnits(perPieceUnits);
        } else {
            tierDisplay = tier.badge(tier.qualityScore());
        }

        List<String> previewLore = new ArrayList<>();
        previewLore.add("<gold>" + Text.escape(design.getBrandName()) + " <dark_gray>/ <aqua>" + Text.escape(design.getCollection()));
        previewLore.add("<gray>Slot: <white>" + slot.title() + " <dark_gray>| <gray>Edition: <white>" + nextEdLabel);
        previewLore.add("<gray>" + (slot.isJewelry() ? "Material: " : "Quality: ") + tierDisplay);
        if (!direct) {
            previewLore.add(patSlot >= 0
                    ? "<gold>Pattern: " + patUses + " uses left"
                    : "<red>No pattern left");
        }
        if (slot.isClothing() && !session.getSelectedInfusions().isEmpty()) {
            previewLore.add("");
            for (String infId : session.getSelectedInfusions()) {
                Infusion inf = tm.getInfusions().get(infId);
                if (inf != null) previewLore.add(inf.badgeLine(tier, 0));
            }
        } else if (slot.isBag()) {
            previewLore.add("");
            previewLore.add("<aqua>- Bag Storage <gray>(" + GarmentItem.getBagCapacityForTier(tier) + " slots)");
        } else if (slot.isJewelry()) {
            previewLore.add("");
            if (isPin) {
                previewLore.add("<gray>- Cosmetic Pin (no stats, 0 weight)");
            } else {
                previewLore.addAll(jMat.describePerksAtUnits(perPieceUnits, slot));
                long effWeight = Math.round(perPieceUnits * jMat.density());
                previewLore.add("<dark_gray>Weight: " + effWeight + " units | Melt (85%): "
                        + JewelryMaterial.computeMeltRefund(perPieceUnits) + "x " + jMat.getUnitLabel());
            }
            if (session.isWeddingRingMode()) {
                previewLore.add("<gold>- Wedding Pair: <white>"
                        + Text.escape(session.getWeddingPartnerAName() + " & " + session.getWeddingPartnerBName()));
            }
            if (session.hasEngraving()) {
                previewLore.add("<yellow>\"<white>" + Text.escape(session.getEngravingText()) + "<yellow>\"");
            }
        }

        gui.set(10, SwagGui.designItem(
                design,
                "<white>" + Text.escape(design.getName()),
                previewLore
        ), null);

        // Slot 12: Quality / Jewelry Milestone Amount
        if (isPin) {
            gui.set(12, SwagGui.item(Material.IRON_NUGGET,
                    "<white>Cosmetic Pin",
                    "<gray>Pins are lightweight cosmetics",
                    "<gray>with 0 stats and 0 weight.",
                    "<gray>Cost: <white>2x Iron Ingot + 1x Dye"), null);
        } else if (isStatJewelry) {
            List<String> mileLore = new ArrayList<>();
            mileLore.add("<gray>Material: " + jMat.getColorTag() + jMat.getDisplayName());
            mileLore.add("<gray>Strict Step Milestones:");
            for (int mIdx = 0; mIdx < JewelryMaterial.MILESTONES.length; mIdx++) {
                int mUnits = JewelryMaterial.MILESTONES[mIdx];
                boolean cappedPair = session.isWeddingRingMode() && mUnits > 576;
                boolean active = (mUnits == perPieceUnits);
                String prefix = active ? "<green>> " : "<dark_gray>- ";
                String suffix = cappedPair ? " <dark_gray>(upgrade after pair craft)" : "";
                mileLore.add(prefix + (active ? "<white>" : "<gray>")
                        + JewelryMaterial.MILESTONE_NAMES[mIdx] + " <dark_gray>("
                        + mUnits + "x " + jMat.getUnitLabel() + ")" + suffix);
            }
            mileLore.add("");
            mileLore.add("<yellow>Left-Click <gray>for next milestone");
            mileLore.add("<yellow>Right-Click <gray>for previous milestone");

            gui.set(12, SwagGui.item(jMat.getGuiIcon(),
                    jMat.getColorTag() + "Amount: <white>" + JewelryMaterial.milestoneTitleForUnits(perPieceUnits),
                    mileLore), event -> {
                clickSound(player);
                session.cycleJewelryMilestone(event.getClick() == ClickType.RIGHT);
                openTailorBench(player, session);
            });
        } else {
            List<NexoHook.IngredientSpec> fabricOpts = tier.fabricOptions(tm.slotFabricCount(slot));
            NexoHook.IngredientSpec activeFabric = tm.selectedFabricSpec(design, tier, session.getFabricOptionIndex());
            List<String> tierLore = new ArrayList<>();
            tierLore.add("<gray>Quality: " + tier.badge(tier.qualityScore()));
            tierLore.add("<gray>Durability: <white>" + tier.maxConditionHits() + " hits");
            if (slot.isBag()) {
                tierLore.add("<gray>Bag Storage: <aqua>" + GarmentItem.getBagCapacityForTier(tier) + " slots");
            }
            tierLore.add("<gray>Fabric: <white>" + activeFabric.amount() + "x " + activeFabric.displayName());
            if (!tier.extraIngredients().isEmpty()) {
                String extras = String.join(", ", tier.extraIngredients().stream()
                        .map(s -> s.amount() + "x " + s.displayName()).toList());
                tierLore.add("<gray>Extra: <white>" + extras);
            }
            tierLore.add("");
            tierLore.add("<yellow>Left-Click <gray>to change quality");
            if (fabricOpts.size() > 1) {
                tierLore.add("<yellow>Right-Click <gray>to switch fabric");
            }

            gui.set(12, SwagGui.item(activeFabric.iconMaterial(),
                    tier.colorTag() + "Quality: " + tier.displayName(),
                    tierLore), event -> {
                clickSound(player);
                if (event.getClick() == ClickType.RIGHT && fabricOpts.size() > 1) {
                    session.setFabricOptionIndex(session.getFabricOptionIndex() + 1);
                } else {
                    session.cycleTier();
                }
                openTailorBench(player, session);
            });
        }

        // Slot 14: Material Checklist
        List<NexoHook.IngredientSpec> required = tm.computeTailorIngredients(session);
        List<String> missing = NexoHook.findMissing(player, required);
        List<String> reqLore = new ArrayList<>();
        for (NexoHook.IngredientSpec spec : required) {
            int have = NexoHook.countInStorage(player, spec);
            boolean ok = have >= spec.amount();
            reqLore.add((ok ? "<green>" : "<red>") + have + "/" + spec.amount()
                    + " <white>" + Text.escape(spec.displayName()));
        }
        double fee = tm.sessionCraftFee(session);
        if (fee > 0) {
            reqLore.add("<gray>Cost: <gold>" + VaultHook.format(fee));
        }

        gui.set(14, SwagGui.item(Material.CRAFTING_TABLE,
                "<aqua>Materials",
                reqLore), null);

        // Slot 16: Craft Button
        boolean authOk = direct || patSlot >= 0;
        int copiesNeeded = session.isWeddingRingMode() ? 2 : 1;
        boolean soldOut = design.isSoldOut()
                || (design.isLimitedEdition() && design.getMintedCount() + copiesNeeded > design.getMaxEditions());
        boolean canCraft = authOk && !soldOut && missing.isEmpty();
        List<String> craftLore = new ArrayList<>(reqLore);
        craftLore.add("");
        if (soldOut) {
            craftLore.add("<red>Sold out");
        } else if (!authOk) {
            craftLore.add("<red>No pattern uses left");
        } else if (!missing.isEmpty()) {
            craftLore.add("<red>Missing materials");
        } else {
            craftLore.add(session.isWeddingRingMode()
                    ? "<green>Click to craft matched pair (2 rings)"
                    : "<green>Click to craft");
        }

        gui.set(16, SwagGui.item(canCraft ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                canCraft ? (session.isWeddingRingMode() ? "<green>Craft Ring Pair" : "<green>Craft Item")
                        : "<red>Missing Materials",
                craftLore), e -> {
            if (tm.tailorGarment(player, session)) {
                openTailorBench(player, session);
            }
        });

        // Row 3 (Slots 28..34): Category-Specific Upgrades / Gemstone Settings / Bag Info
        if (slot.isClothing()) {
            int maxInf = tm.getMaxInfusionsPerGarment();
            List<Infusion> compatible = tm.getCompatibleInfusions(slot);
            int[] infSlots = {28, 29, 30, 31, 32, 33, 34};
            for (int i = 0; i < compatible.size() && i < infSlots.length; i++) {
                Infusion inf = compatible.get(i);
                boolean chosen = session.getSelectedInfusions().contains(inf.getId());
                List<String> infLore = new ArrayList<>();
                infLore.add("<gray>" + Text.escape(inf.describeForTier(tier)));
                infLore.add("");
                for (NexoHook.IngredientSpec sp : inf.getIngredients()) {
                    int have = NexoHook.countInStorage(player, sp);
                    infLore.add((have >= sp.amount() ? "<green>" : "<gray>")
                            + have + "/" + sp.amount() + " <white>" + Text.escape(sp.displayName()));
                }
                infLore.add("");
                infLore.add(chosen
                        ? "<green>Selected (" + session.getSelectedInfusions().size() + "/" + maxInf + ") - click to remove"
                        : "<yellow>Click to add (max " + maxInf + ")");

                gui.set(infSlots[i], SwagGui.withGlint(SwagGui.item(
                        inf.getIcon(),
                        (chosen ? "<aqua>" : "<white>") + Text.escape(inf.getName()),
                        infLore
                ), chosen), e -> {
                    clickSound(player);
                    session.toggleInfusion(inf.getId(), maxInf);
                    openTailorBench(player, session);
                });
            }
        } else if (slot.isBag()) {
            int cap = GarmentItem.getBagCapacityForTier(tier);
            gui.set(31, SwagGui.item(Material.BUNDLE,
                    "<gold>Wearable Bag Storage: <aqua>" + cap + " Slots",
                    "<gray>Equip in <white>/swag jewelry</white> and open",
                    "<gray>anytime via <white>/swag pockets</white> or <white>/swag bag</white>.",
                    "",
                    "<gray>Standard: <white>6 slots <dark_gray>| <gray>Refined: <aqua>9 slots <dark_gray>| <gray>Prime: <gold>18 slots"), null);
        } else if (slot.isJewelry()) {
            if (isStatJewelry) {
                JewelryMaterial[] mats = JewelryMaterial.values();
                int[] matSlots = {28, 29, 30, 31, 32, 33};
                int copies = session.isWeddingRingMode() ? 2 : 1;
                for (int i = 0; i < mats.length && i < matSlots.length; i++) {
                    JewelryMaterial candidate = mats[i];
                    boolean chosen = (candidate == jMat);
                    NexoHook.IngredientSpec sp = candidate.ingredientSpec(perPieceUnits * copies);
                    int have = NexoHook.countInStorage(player, sp);

                    List<String> matLore = new ArrayList<>();
                    matLore.addAll(candidate.describePerksAtUnits(perPieceUnits, slot));
                    matLore.add("<dark_gray>Density: " + candidate.density() + "x weight");
                    matLore.add("");
                    matLore.add((have >= sp.amount() ? "<green>" : "<gray>")
                            + have + "/" + sp.amount() + " <white>" + Text.escape(candidate.getUnitLabel()));
                    matLore.add("");
                    matLore.add(chosen ? "<green>Selected Material" : "<yellow>Click to select " + candidate.getDisplayName());

                    gui.set(matSlots[i], SwagGui.withGlint(SwagGui.item(
                            candidate.getGuiIcon(),
                            candidate.getColorTag() + candidate.getDisplayName(),
                            matLore
                    ), chosen), e -> {
                        clickSound(player);
                        session.setJewelryMaterial(candidate);
                        openTailorBench(player, session);
                    });
                }
            }

            // Custom Engraving (Slot 31 for Pins, Slot 34 for Stat Jewelry)
            int engSlot = isPin ? 31 : 34;
            boolean hasEng = session.hasEngraving();
            gui.set(engSlot, SwagGui.withGlint(SwagGui.item(Material.NAME_TAG,
                    hasEng ? "<gold>Engraving Set" : "<yellow>Add Engraving",
                    hasEng
                            ? List.of("<yellow>\"<white>" + Text.escape(session.getEngravingText()) + "<yellow>\"",
                                      "<dark_gray>Hand-crafted only (unique item).",
                                      "",
                                      "<yellow>Left-Click <gray>to edit",
                                      "<red>Right-Click <gray>to clear")
                            : List.of("<gray>Add a custom 1-line inscription",
                                      "<gray>to this jewelry piece.",
                                      "",
                                      "<yellow>Click to set engraving")
            ), hasEng), event -> {
                clickSound(player);
                if (event.getClick() == ClickType.RIGHT && hasEng) {
                    session.setEngravingText(null);
                    openTailorBench(player, session);
                } else {
                    SwagDialogs.openJewelryEngraving(player, session, null);
                }
            });

            // Slot 40: Matched Wedding Ring Pair (FINGER slot only)
            if (slot == Garment.FINGER) {
                boolean wed = session.isWeddingRingMode();
                gui.set(40, SwagGui.withGlint(SwagGui.item(Material.TOTEM_OF_UNDYING,
                        wed ? "<gold>Wedding Ring Pair: Active" : "<gold>Craft Wedding Ring Pair",
                        wed
                                ? List.of("<gray>Partners: <white>"
                                                + Text.escape(session.getWeddingPartnerAName() + " & " + session.getWeddingPartnerBName()),
                                          "<gray>Crafts 2 matched bands (costs 2x material).",
                                          "<gray>Your 1 Primary Wedding Ring stays protected",
                                          "<gray>on death while your marriage is active.",
                                          "",
                                          "<yellow>Left-Click <gray>to change partners",
                                          "<red>Right-Click <gray>for single ring")
                                : List.of("<gray>Craft 2 matched wedding bands for",
                                          "<gray>married partners on the server (2x cost).",
                                          "",
                                          "<yellow>Click to choose partners")
                ), wed), event -> {
                    clickSound(player);
                    if (event.getClick() == ClickType.RIGHT && wed) {
                        session.clearWeddingRingMode();
                        openTailorBench(player, session);
                    } else {
                        SwagDialogs.openWeddingRingSetup(player, session, null);
                    }
                });
            }
        }

        // Bottom Bar
        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Tailoring"), e -> {
            clickSound(player);
            openTailorCatalog(player, 0);
        });

        int patMaxUses = Math.max(1, Configuration.getTailoring().getInt("master-pattern.uses", 16));
        List<NexoHook.IngredientSpec> patReqs = NexoHook.parseList(
                Configuration.getTailoring().getStringList("master-pattern.ingredients"));
        if (design.isLimitedEdition()) {
            gui.set(49, SwagGui.item(Material.GRAY_DYE,
                    "<gray>Pattern Unavailable",
                    "<dark_gray>Limited items can't have patterns printed."), null);
        } else if (!tm.canPrintPattern(player, design)) {
            gui.set(49, SwagGui.item(Material.GRAY_DYE,
                    "<gray>Print Pattern <red>(Locked)",
                    "<gray>Needs Owner or <gold>Print Patterns</gold> in /corp."), null);
        } else {
            List<String> patLore = new ArrayList<>();
            patLore.add("<gray>Prints a " + patMaxUses + "-use pattern item.");
            patLore.add("");
            for (NexoHook.IngredientSpec sp : patReqs) {
                int have = NexoHook.countInStorage(player, sp);
                patLore.add((have >= sp.amount() ? "<green>" : "<red>")
                        + have + "/" + sp.amount() + " <white>" + Text.escape(sp.displayName()));
            }
            patLore.add("");
            patLore.add("<yellow>Click to print");

            gui.set(49, SwagGui.item(Material.FLOW_BANNER_PATTERN,
                    "<gold>Print " + patMaxUses + "-Use Pattern",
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

    // ---- 7. Add Upgrades to Existing Clothes ----

    private List<LocatedGarment> findPlayerGarments(Player player) {
        List<LocatedGarment> out = new ArrayList<>();
        PlayerInventory inv = player.getInventory();
        EquipmentSlot[] armorOrder = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot eq : armorOrder) {
            ItemStack piece = inv.getItem(eq);
            if (GarmentItem.isGarment(piece)) {
                out.add(new LocatedGarment(true, eq, null, -1, GarmentItem.getGarmentUuid(piece)));
            }
        }
        AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(player.getUniqueId());
        if (acc != null) {
            for (Garment accSlot : AccessoryLoadout.SLOTS) {
                ItemStack piece = acc.get(accSlot);
                if (GarmentItem.isGarment(piece)) {
                    out.add(new LocatedGarment(true, null, accSlot, -1, GarmentItem.getGarmentUuid(piece)));
                }
            }
        }
        ItemStack[] storage = inv.getStorageContents();
        for (int i = 0; i < storage.length; i++) {
            if (GarmentItem.isGarment(storage[i])) {
                out.add(new LocatedGarment(false, null, null, i, GarmentItem.getGarmentUuid(storage[i])));
            }
        }
        return out;
    }

    public void openRetrofitPicker(Player player) {
        TailorManager tm = CitySwag.getTailorManager();
        int maxInf = tm.getMaxInfusionsPerGarment();

        String title = Configuration.getGuis().getString("retrofit.title", "<dark_gray>Add Upgrades");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        List<LocatedGarment> eligible = findPlayerGarments(player).stream()
                .filter(loc -> {
                    ItemStack st = loc.resolve(player);
                    if (st == null) return false;
                    if (GarmentItem.isClothingItem(st)) {
                        return GarmentItem.getInfusionIds(st).size() < maxInf;
                    }
                    if (GarmentItem.isStatJewelryItem(st)) {
                        int invUnits = GarmentItem.getJewelryInvestedUnits(st);
                        return invUnits >= 8 && JewelryMaterial.nextMilestoneUnits(invUnits) > invUnits;
                    }
                    return false;
                })
                .toList();

        if (eligible.isEmpty()) {
            gui.set(13, SwagGui.item(Material.KNOWLEDGE_BOOK, "<gray>No Items Found",
                    "<gray>Carry or wear custom clothes with open",
                    "<gray>upgrade slots, or jewelry below 1,728."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < eligible.size() && i < slots.length; i++) {
            LocatedGarment loc = eligible.get(i);
            ItemStack st = loc.resolve(player);
            if (st == null) continue;

            if (GarmentItem.isStatJewelryItem(st)) {
                JewelryMaterial jMat = GarmentItem.getJewelryMaterial(st);
                int curUnits = GarmentItem.getJewelryInvestedUnits(st);
                int nextUnits = JewelryMaterial.nextMilestoneUnits(curUnits);
                int delta = Math.max(1, nextUnits - curUnits);
                NexoHook.IngredientSpec reqSpec = jMat.ingredientSpec(delta);
                int have = NexoHook.countInStorage(player, reqSpec);
                Garment slotType = GarmentItem.getSlotType(st);

                ItemStack card = st.clone();
                card.setAmount(1);
                var meta = card.getItemMeta();
                meta.displayName(Text.mini((loc.worn() ? "<gold>[Equipped] " : "")
                        + "<white>" + Text.escape(GarmentItem.getDesignName(st))));
                List<String> jLore = new ArrayList<>();
                jLore.add("<gray>Current: " + jMat.getColorTag() + jMat.getDisplayName()
                        + " " + JewelryMaterial.milestoneTitleForUnits(curUnits));
                jLore.add("<gray>Next Step: <white>" + JewelryMaterial.milestoneTitleForUnits(nextUnits));
                jLore.add("<gray>Add Ore: " + (have >= delta ? "<green>" : "<red>")
                        + have + "/" + delta + " <white>" + Text.escape(jMat.getUnitLabel()));
                jLore.add("");
                jLore.add("<gray>Next Tier Perks:");
                jLore.addAll(jMat.describePerksAtUnits(nextUnits, slotType));
                jLore.add("");
                jLore.add(have >= delta
                        ? "<yellow>Click to add +" + delta + "x " + Text.escape(jMat.getUnitLabel())
                        : "<red>Missing materials");
                meta.lore(jLore.stream().map(Text::mini).toList());
                card.setItemMeta(meta);

                gui.set(slots[i], card, e -> {
                    if (tm.upgradeJewelryNextMilestone(player, loc)) {
                        openRetrofitPicker(player);
                    }
                });
                continue;
            }

            List<String> curInf = GarmentItem.getInfusionIds(st);
            QualityTier tier = GarmentItem.getQualityTier(st);
            int rgb = st.getItemMeta() instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm
                    ? lm.getColor().asRGB() : 0xA06540;

            gui.set(slots[i], SwagGui.leatherItem(
                    st.getType(),
                    rgb,
                    (loc.worn() ? "<gold>[Worn] " : "") + "<white>" + Text.escape(GarmentItem.getDesignName(st)),
                    "<gray>Quality: " + tier.badge(GarmentItem.getQualityScore(st)),
                    "<gray>Upgrades: <aqua>" + curInf.size() + "/" + maxInf,
                    "",
                    "<yellow>Click to add an upgrade"
            ), e -> {
                clickSound(player);
                openRetrofitBench(player, loc);
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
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

        SwagGui gui = new SwagGui(4, Text.mini("<dark_gray>Upgrade: " + Text.escape(GarmentItem.getDesignName(target))));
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
                lore.add((have >= sp.amount() ? "<green>" : "<red>")
                        + have + "/" + sp.amount() + " <white>" + Text.escape(sp.displayName()));
            }
            lore.add("");
            lore.add(already
                    ? "<green>Already added"
                    : (missing.isEmpty() ? "<yellow>Click to add" : "<red>Missing materials"));

            gui.set(infSlots[i], SwagGui.withGlint(SwagGui.item(
                    inf.getIcon(),
                    (already ? "<green>" : "<aqua>") + Text.escape(inf.getName()),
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

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back"), e -> {
            clickSound(player);
            openRetrofitPicker(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 8. Repair Clothes ----

    public void openSteamRepair(Player player) {
        String title = Configuration.getGuis().getString("steam.title", "<dark_gray>Repair Clothes");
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
            gui.set(13, SwagGui.item(Material.EMERALD, "<green>Nothing Needs Repair",
                    "<gray>All of your clothes are at 100%."), null);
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
            lore.add("<gray>Condition: " + GarmentItem.formatConditionBadge(pct));
            lore.add("");
            for (NexoHook.IngredientSpec sp : cost) {
                int have = NexoHook.countInStorage(player, sp);
                lore.add((have >= sp.amount() ? "<green>" : "<red>")
                        + have + "/" + sp.amount() + " <white>" + Text.escape(sp.displayName()));
            }
            lore.add("");
            lore.add("<yellow>Click to repair to 100%");

            gui.set(slots[i], SwagGui.leatherItem(
                    st.getType(),
                    rgb,
                    (loc.worn() ? "<gold>[Worn] " : "") + "<white>" + Text.escape(GarmentItem.getDesignName(st)),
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

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 8b. Melt Down Unequipped Jewelry (85% Return Rounded Down) ----

    public void openMeltPicker(Player player) {
        String title = Configuration.getGuis().getString("melt.title", "<dark_gray>Melt Jewelry (85%)");
        SwagGui gui = new SwagGui(5, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        gui.set(4, SwagGui.item(Material.BLAST_FURNACE,
                "<gold>Melt Down Jewelry (85% Return)",
                "<gray>Melts unequipped jewelry in your inventory",
                "<gray>and returns <white>85%</white> of its blocks or ingots",
                "<gray>(rounded down). Unequip items in <white>/swag jewelry</white> first."), null);

        ItemStack[] storage = player.getInventory().getStorageContents();
        List<Integer> eligibleSlots = new ArrayList<>();
        for (int s = 0; s < storage.length; s++) {
            ItemStack st = storage[s];
            if (GarmentItem.isStatJewelryItem(st) && GarmentItem.getJewelryInvestedUnits(st) >= 8) {
                eligibleSlots.add(s);
            }
        }

        if (eligibleSlots.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK, "<gray>No Meltable Jewelry in Inventory",
                    "<gray>Unequip stat jewelry (<white>Eyewear, Neck, Wrist, Ring</white>)",
                    "<gray>from <white>/swag jewelry</white> into your inventory first.",
                    "<dark_gray>Cosmetic Pins and free admin copies cannot be melted."), null);
        }

        int[] uiSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
        for (int i = 0; i < eligibleSlots.size() && i < uiSlots.length; i++) {
            int storageSlot = eligibleSlots.get(i);
            ItemStack st = storage[storageSlot];
            JewelryMaterial jMat = GarmentItem.getJewelryMaterial(st);
            if (jMat == null) continue;

            int invested = GarmentItem.getJewelryInvestedUnits(st);
            int refund = JewelryMaterial.computeMeltRefund(invested);
            int stacksNeeded = JewelryMaterial.stacksRequiredForUnits(refund);
            String designId = GarmentItem.getDesignId(st);
            String gUuid = GarmentItem.getGarmentUuid(st);

            ItemStack card = st.clone();
            card.setAmount(1);
            var meta = card.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
            lore.add(Text.mini("<gray>Invested: <white>" + invested + "x " + Text.escape(jMat.getUnitLabel())));
            lore.add(Text.mini("<gray>85% Return: <green>" + refund + "x " + Text.escape(jMat.getUnitLabel())
                    + " <dark_gray>(" + stacksNeeded + (stacksNeeded == 1 ? " slot" : " slots") + ")"));
            if (st.getAmount() > 1) {
                lore.add(Text.mini("<dark_gray>Melts 1 item from stack of " + st.getAmount()));
            }
            if (GarmentItem.isWeddingRing(st)) {
                lore.add(Text.mini("<red>Warning: Melts this Wedding Ring permanently!"));
            }
            lore.add(net.kyori.adventure.text.Component.empty());
            lore.add(Text.mini("<yellow>Click <gray>to confirm 85% melt-down"));
            meta.lore(lore);
            card.setItemMeta(meta);

            gui.set(uiSlots[i], card, e -> {
                clickSound(player);
                SwagDialogs.openConfirmMeltJewelry(player, storageSlot, card, designId, gUuid, invested, refund, jMat);
            });
        }

        gui.set(36, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(40, SwagGui.item(Material.DIAMOND, "<light_purple>Open /swag jewelry"), e -> {
            clickSound(player);
            openAccessories(player);
        });

        gui.set(44, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 9. Lookbook ----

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

        String rawTitle = Configuration.getGuis().getString("lookbook.title", "<dark_gray>Lookbook (%page%)")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (list.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK,
                    normFilter != null ? "<yellow>No Matches" : "<gray>No Designs Yet",
                    normFilter != null
                            ? List.of("<gray>Nothing matched \"" + Text.escape(filter.trim()) + "\".",
                                      "",
                                      "<yellow>Click to clear filter")
                            : List.of("<gray>No designs have been published yet.")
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
            String editionLabel = design.isLimitedEdition()
                    ? ("<light_purple>" + design.getMintedCount() + "/" + design.getMaxEditions()
                            + (design.isSoldOut() ? " <red>(Sold Out)" : ""))
                    : ("<gray>" + design.getMintedCount() + " crafted");

            List<String> lore = new ArrayList<>();
            lore.add("<gold>" + Text.escape(design.getBrandName()) + " <dark_gray>/ <aqua>" + Text.escape(design.getCollection()));
            lore.add("<gray>By <white>" + Text.escape(design.getDesignerName()));
            lore.add("<gray>" + design.getType().title() + " <dark_gray>| " + editionLabel);
            lore.add("<gray>Votes: <yellow>" + design.getUpvotes());
            lore.add("<dark_gray>ID: " + design.getId());
            lore.add("");
            if (!design.getDesignerUuid().equals(player.getUniqueId())) {
                lore.add(voted ? "<yellow>Left-Click <gray>to remove upvote" : "<yellow>Left-Click <gray>to upvote");
            }
            if (!design.isSyncedToNexo()) {
                lore.add("<aqua>Right-Click <gray>to load texture");
            }
            if (canAdminCopy) {
                lore.add("<green>Shift + Left-Click <gray>to spawn copy");
            }

            gui.set(i, SwagGui.withGlint(SwagGui.designItem(
                    design,
                    "<white>" + Text.escape(design.getName()),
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
                    if (temp != null && temp.syncPlayerUnsyncedPack(player, true)) {
                        clickSound(player);
                        Text.send(player, "sync-loaded");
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

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(46, SwagGui.item(Material.HOPPER,
                "<gold>Sort: <white>" + (sortByVotes ? "Most Upvoted" : "Newest"),
                "<yellow>Click to switch"), e -> {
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
                "<aqua>Search: <white>" + (normFilter == null ? "All" : Text.escape(filter.trim())),
                "<yellow>Left-Click <gray>to search",
                "<yellow>Right-Click <gray>to clear"), event -> {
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
            gui.set(52, SwagGui.item(Material.SPYGLASS, "<aqua>Sync New Textures (/swag sync)",
                    "<gray>Loads designs published since",
                    "<gray>the last server restart."), e -> {
                clickSound(player);
                if (temp.syncPlayerUnsyncedPack(player, true)) {
                    Text.send(player, "sync-loaded");
                }
            });
        }

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 10. Staff Menu ----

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

        String rawTitle = Configuration.getGuis().getString("staff.title", "<dark_gray>Staff: Designs (%page%)")
                .replace("%page%", (safePage + 1) + "/" + (maxPage + 1));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));

        if (filtered.isEmpty()) {
            gui.set(22, SwagGui.item(Material.KNOWLEDGE_BOOK,
                    normFilter != null ? "<yellow>No Matches" : "<gray>No Designs",
                    normFilter != null
                            ? List.of("<gray>Nothing matched \"" + Text.escape(filter.trim()) + "\".",
                                      "",
                                      "<yellow>Click to clear filter")
                            : List.of("<gray>No active designs found.")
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

            gui.set(i, SwagGui.designItem(
                    design,
                    "<white>" + Text.escape(design.getName()),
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

        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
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
                "<gold>Filter: <white>" + (normFilter == null ? "All" : Text.escape(filter.trim())),
                "<yellow>Left-Click <gray>to filter",
                "<yellow>Right-Click <gray>to clear"), event -> {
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

    // ---- 11. Automated Garment Factories ----

    public void openFactoryList(Player player) {
        List<FactoryLine> factories = CitySwag.getFactoryManager().listAccessibleFactories(player);
        String title = Configuration.getGuis().getString("factory-list.title", "<dark_gray>Factories");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        if (factories.isEmpty()) {
            gui.set(13, SwagGui.item(Material.LOOM, "<gray>No Factories Registered",
                    "<gray>Place <white>[Barrel] [Loom] [Barrel]</white> in a",
                    "<gray>row, then Sneak + Right-Click the Loom",
                    "<gray>to set up a factory."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int maintLimit = CitySwag.getFactoryManager().getMaintenanceInterval();
        for (int i = 0; i < factories.size() && i < slots.length; i++) {
            FactoryLine line = factories.get(i);
            boolean needsMaint = line.getItemsSinceMaintenance() >= maintLimit;
            Material icon = needsMaint ? Material.ORANGE_DYE : (line.isRunning() ? Material.LIME_DYE : Material.GRAY_DYE);

            gui.set(slots[i], SwagGui.item(
                    icon,
                    "<gold>" + Text.escape(line.getBrandName()) + " Factory",
                    "<gray>Location: <white>" + line.getWorldName() + " (" + line.getLoomX() + ", " + line.getLoomY() + ", " + line.getLoomZ() + ")",
                    "<gray>Status: <white>" + Text.escape(line.getLiveStatus()),
                    "<gray>Quality: " + line.getTier().badge(line.getTier().qualityScore()),
                    "<gray>Tune-Up: <white>" + Math.max(0, maintLimit - line.getItemsSinceMaintenance()) + "/" + maintLimit + " left",
                    "<gray>Total Crafted: <white>" + line.getTotalCrafted(),
                    "",
                    "<yellow>Click to manage"
            ), e -> {
                clickSound(player);
                openFactory(player, line);
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });
        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }


    public void openFactory(Player player, FactoryLine line) {
        FactoryManager fm = CitySwag.getFactoryManager();
        TailorManager tm = CitySwag.getTailorManager();
        QualityTier tier = line.getTier();
        int maintLimit = fm.getMaintenanceInterval();
        boolean needsMaint = line.getItemsSinceMaintenance() >= maintLimit;

        String rawTitle = Configuration.getGuis().getString("factory.title", "<dark_gray>Factory: %brand%")
                .replace("%brand%", Text.escape(line.getBrandName()));
        SwagGui gui = new SwagGui(6, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        int powerCost = Configuration.getJewelry() != null
                ? Math.max(0, Configuration.getJewelry().getInt("minetorio-factory-power.power-per-item", 50)) : 50;
        boolean powerEnabled = Configuration.getJewelry() == null
                || Configuration.getJewelry().getBoolean("minetorio-factory-power.enabled", true);
        boolean minetorioPowered = powerEnabled
                && MinetorioPowerHook.hasAdjacentPower(line.loomBlock(), line.getOwnerUuid(), powerCost);

        // Slot 10: Status & Start/Pause Toggle
        Material statusMat = needsMaint ? Material.ORANGE_TERRACOTTA
                : (line.isRunning() ? Material.LIME_TERRACOTTA : Material.RED_TERRACOTTA);
        String statusHead = needsMaint ? "<gold>Needs Tune-Up"
                : (line.isRunning() ? "<green>Running" : "<red>Paused");

        gui.set(10, SwagGui.item(statusMat, statusHead,
                "<gray>Owner: <gold>" + Text.escape(line.getBrandName()),
                "<gray>Status: <white>" + Text.escape(line.getLiveStatus()),
                "<gray>Speed: <white>" + fm.getCycleSeconds(tier) + "s base"
                        + (minetorioPowered ? " <green>(1.5x Minetorio Overclock)" : ""),
                "<gray>Power: " + (minetorioPowered
                        ? "<green>Minetorio Battery Connected (-50% wear)"
                        : "<dark_gray>Unpowered (place adjacent Battery for 1.5x)"),
                "<gray>Total Crafted: <white>" + line.getTotalCrafted(),
                "",
                line.isRunning() ? "<yellow>Click to pause" : "<green>Click to start"), e -> {
            clickSound(player);
            line.setRunning(!line.isRunning());
            line.setProgressSeconds(0);
            line.setLiveStatus(line.isRunning() ? "Ready" : "Paused");
            CitySwag.getDatabaseManager().saveFactory(line);
            openFactory(player, line);
        });

        // Slot 12: Target Quality & Fabric Option
        List<NexoHook.IngredientSpec> sampleFabrics = tier.fabricOptions(6);
        int fabIdx = Math.floorMod(line.getFabricOptionIndex(), sampleFabrics.size());
        NexoHook.IngredientSpec chosenFab = sampleFabrics.get(fabIdx);

        List<String> tierLore = new ArrayList<>();
        tierLore.add("<gray>Quality: " + tier.badge(tier.qualityScore()));
        tierLore.add("<gray>Cycle Time: <white>" + fm.getCycleSeconds(tier) + "s");
        tierLore.add("<gray>Fabric: <white>" + Text.escape(chosenFab.displayName()));
        if (!tier.extraIngredients().isEmpty()) {
            String ex = String.join(", ", tier.extraIngredients().stream()
                    .map(s -> s.amount() + "x " + s.displayName()).toList());
            tierLore.add("<gray>Extra: <white>" + Text.escape(ex));
        }
        tierLore.add("");
        tierLore.add("<yellow>Left-Click <gray>to change quality");
        if (sampleFabrics.size() > 1) {
            tierLore.add("<yellow>Right-Click <gray>to switch fabric");
        }

        gui.set(12, SwagGui.item(chosenFab.iconMaterial(),
                tier.colorTag() + "Quality: " + tier.displayName(),
                tierLore), event -> {
            clickSound(player);
            if (event.getClick() == ClickType.RIGHT && sampleFabrics.size() > 1) {
                line.setFabricOptionIndex(line.getFabricOptionIndex() + 1);
                line.setProgressSeconds(0);
            } else {
                line.cycleTier();
            }
            CitySwag.getDatabaseManager().saveFactory(line);
            openFactory(player, line);
        });

        // Slot 14: Input / Output Barrel Direction
        org.bukkit.block.Block inB = line.inputBlock();
        org.bukkit.block.Block outB = line.outputBlock();
        String inCoord = inB != null ? (inB.getX() + ", " + inB.getY() + ", " + inB.getZ()) : "?";
        String outCoord = outB != null ? (outB.getX() + ", " + outB.getY() + ", " + outB.getZ()) : "?";

        gui.set(14, SwagGui.item(Material.COMPARATOR, "<aqua>Barrel Direction",
                "<gray>Input Barrel: <white>" + line.getInputFace().name() + " <dark_gray>(" + inCoord + ")",
                "<gray>Output Barrel: <white>" + line.outputFace().name() + " <dark_gray>(" + outCoord + ")",
                "",
                "<gray>Put Patterns & materials in Input.",
                "<gray>Crafted clothes go to Output.",
                "",
                "<yellow>Click to swap Input & Output"), e -> {
            clickSound(player);
            fm.swapDirection(line);
            openFactory(player, line);
        });

        // Slot 16: 1-Click Maintenance (Minetorio Advanced Spare Parts + String)
        org.bukkit.inventory.Inventory inInv = (inB != null && inB.getState() instanceof org.bukkit.block.Barrel barrel)
                ? barrel.getInventory() : null;
        List<NexoHook.IngredientSpec> maintReqs = fm.getMaintenanceIngredients();
        int runsLeft = Math.max(0, maintLimit - line.getItemsSinceMaintenance());

        List<String> maintLore = new ArrayList<>();
        maintLore.add("<gray>Runs Remaining: " + (runsLeft > 0 ? "<green>" : "<red>")
                + runsLeft + "/" + maintLimit);
        maintLore.add("");
        maintLore.add("<gray>Tune-Up Cost (inv or Input Barrel):");
        for (NexoHook.IngredientSpec sp : maintReqs) {
            int have = NexoHook.countInStorage(player, sp) + NexoHook.countInInventory(inInv, sp);
            maintLore.add((have >= sp.amount() ? "<green>" : "<red>")
                    + have + "/" + sp.amount() + " <white>" + Text.escape(sp.displayName()));
        }
        maintLore.add("");
        maintLore.add(line.getItemsSinceMaintenance() == 0
                ? "<green>Machine is at 100%"
                : "<yellow>Click to tune up");

        gui.set(16, SwagGui.item(needsMaint ? Material.ANVIL : Material.NETHERITE_SCRAP,
                needsMaint ? "<gold>Tune Up Required" : "<aqua>Tune Up Machine",
                maintLore), e -> {
            if (fm.performMaintenance(player, line)) {
                openFactory(player, line);
            }
        });

        // Row 3 (Slots 28..33): Target Upgrades (0..2)
        int maxInf = tm.getMaxInfusionsPerGarment();
        List<Infusion> allInfusions = new ArrayList<>(tm.getInfusions().values());
        int[] infSlots = {28, 29, 30, 31, 32, 33};
        for (int i = 0; i < allInfusions.size() && i < infSlots.length; i++) {
            Infusion inf = allInfusions.get(i);
            boolean chosen = line.getInfusionIds().contains(inf.getId());
            List<String> slotsNames = inf.getAllowedSlots().stream().map(Garment::title).toList();

            List<String> infLore = new ArrayList<>();
            infLore.add("<gray>" + Text.escape(inf.describeForTier(tier)));
            infLore.add("<dark_gray>Fits: " + String.join(", ", slotsNames));
            infLore.add("");
            for (NexoHook.IngredientSpec sp : inf.getIngredients()) {
                int have = NexoHook.countInInventory(inInv, sp);
                infLore.add((have >= sp.amount() ? "<green>" : "<gray>")
                        + have + "/" + sp.amount() + " in Input <white>" + Text.escape(sp.displayName()));
            }
            infLore.add("");
            infLore.add(chosen
                    ? "<green>Selected (" + line.getInfusionIds().size() + "/" + maxInf + ") - click to remove"
                    : "<yellow>Click to include (max " + maxInf + ")");

            gui.set(infSlots[i], SwagGui.withGlint(SwagGui.item(
                    inf.getIcon(),
                    (chosen ? "<aqua>" : "<white>") + Text.escape(inf.getName()),
                    infLore
            ), chosen), e -> {
                clickSound(player);
                line.toggleInfusion(inf.getId(), maxInf);
                CitySwag.getDatabaseManager().saveFactory(line);
                openFactory(player, line);
            });
        }

        // Slot 34: Target Jewelry Material (for Unlimited 8 / 16 / 32 Jewelry Patterns)
        JewelryMaterial fMat = line.getJewelryMaterial() == null ? JewelryMaterial.GOLD : line.getJewelryMaterial();
        int fUnits = switch (tier) {
            case STANDARD -> 8;
            case REFINED -> 16;
            case PRIME -> 32;
        };
        NexoHook.IngredientSpec fSpec = fMat.ingredientSpec(fUnits);
        int fHave = NexoHook.countInInventory(inInv, fSpec);
        gui.set(34, SwagGui.item(fMat.getGuiIcon(),
                fMat.getColorTag() + "Jewelry Material: " + fMat.getDisplayName(),
                "<gray>Used when crafting Unlimited stat",
                "<gray>jewelry patterns (<white>8 / 16 / 32</white> max).",
                "<gray>Per Item (" + tier.displayName() + "): "
                        + (fHave >= fUnits ? "<green>" : "<gray>")
                        + fHave + "/" + fUnits + " in Input <white>" + Text.escape(fMat.getUnitLabel()),
                "",
                "<yellow>Click <gray>to switch material"), e -> {
            clickSound(player);
            line.cycleJewelryMaterial();
            CitySwag.getDatabaseManager().saveFactory(line);
            openFactory(player, line);
        });

        // Bottom Bar
        gui.set(45, SwagGui.item(Material.ARROW, "<yellow>Back to Studio Menu",
                "<gray>Open painting, repairs, & lookbook."), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(47, SwagGui.item(Material.COMPASS, "<aqua>All Factories"), e -> {
            clickSound(player);
            openFactoryList(player);
        });

        gui.set(49, SwagGui.item(Material.CLOCK, "<gold>Refresh Status",
                "<gray>Status: <white>" + Text.escape(line.getLiveStatus())), e -> {
            clickSound(player);
            openFactory(player, line);
        });

        gui.set(51, SwagGui.item(Material.RED_STAINED_GLASS_PANE, "<red>Remove Factory",
                "<gray>Unregister this factory Loom."), e -> {
            clickSound(player);
            SwagDialogs.openConfirmRemoveFactory(player, line);
        });

        gui.set(53, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 12. Inspect Player Fit (/swag inspect [player]) ----

    public void openInspectFit(Player viewer, Player target) {
        if (viewer == null || target == null) return;
        String rawTitle = Configuration.getGuis().getString("inspect.title", "<dark_gray>Outfit: %player%")
                .replace("%player%", target.getName());
        SwagGui gui = new SwagGui(5, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        PlayerInventory tInv = target.getInventory();
        EquipmentSlot[] eqOrder = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] labels = {"Hat", "Shirt", "Pants", "Boots"};
        int[] cardSlots = {10, 12, 14, 16};
        int wornClothesCount = 0;

        boolean[] anyUnsynced = {false};
        for (int i = 0; i < eqOrder.length; i++) {
            ItemStack piece = tInv.getItem(eqOrder[i]);
            if (GarmentItem.isGarment(piece)) {
                wornClothesCount++;
                if (placeInspectCard(viewer, gui, cardSlots[i], piece)) anyUnsynced[0] = true;
            } else {
                gui.set(cardSlots[i], SwagGui.item(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "<dark_gray>" + labels[i] + ": None",
                        "<gray>No custom " + labels[i].toLowerCase(Locale.ROOT) + " equipped."), null);
            }
        }

        AccessoryLoadout acc = CitySwag.getDatabaseManager().peekAccessoryLoadout(target.getUniqueId());
        int[] accCardSlots = {28, 29, 30, 32, 33, 34};
        int wornAccCount = 0;
        for (int j = 0; j < AccessoryLoadout.SLOTS.size(); j++) {
            Garment slot = AccessoryLoadout.SLOTS.get(j);
            ItemStack piece = acc != null ? acc.get(slot) : null;
            if (GarmentItem.isGarment(piece)) {
                wornAccCount++;
                if (placeInspectCard(viewer, gui, accCardSlots[j], piece)) anyUnsynced[0] = true;
            } else {
                gui.set(accCardSlots[j], SwagGui.item(Material.GRAY_STAINED_GLASS_PANE,
                        "<dark_gray>" + slot.title() + ": None",
                        "<gray>No custom " + slot.title().toLowerCase(Locale.ROOT) + " equipped."), null);
            }
        }

        TailorManager.SetBonusSnapshot setBonus = CitySwag.getTailorManager().getSetBonusSnapshot(target);
        JewelryMaterial.AggregatedJewelryProfile tProf = CitySwag.getTailorManager().getJewelryProfile(target.getUniqueId());
        String weightLine = tProf.effectiveWeightUnits() > 0
                ? "<gray>Jewelry Weight: <white>" + Math.round(tProf.effectiveWeightUnits()) + " units"
                : "<dark_gray>Jewelry Weight: 0 units";
        if (setBonus.active()) {
            String bonusTitle = setBonus.bonusPercent() >= 15
                    ? "<gold>5-Piece Brand Set Bonus Active"
                    : "<gold>4-Piece Brand Set Bonus Active";
            gui.set(22, SwagGui.withGlint(SwagGui.item(Material.NETHER_STAR,
                    bonusTitle,
                    "<gray>Brand: <gold>" + Text.escape(setBonus.brand()),
                    "<gray>Collection: <aqua>" + Text.escape(setBonus.collection()),
                    "<green>+" + setBonus.bonusPercent() + "% active clothing upgrade stats",
                    weightLine), true), null);
        } else {
            gui.set(22, SwagGui.item(Material.NAME_TAG,
                    "<white>" + Text.escape(target.getName()) + "'s Outfit",
                    "<gray>Clothes: <white>" + wornClothesCount + "/4 <dark_gray>| <gray>Jewelry & Bag: <light_purple>"
                            + wornAccCount + "/6",
                    weightLine), null);
        }

        gui.set(36, SwagGui.item(Material.BOOK, "<green>Open Lookbook"), e -> {
            clickSound(viewer);
            openLookbook(viewer, null, false, 0);
        });

        TempPackServer temp = CitySwag.getTempPackServer();
        if (anyUnsynced[0] && temp != null && temp.hasUnsyncedBundle()) {
            gui.set(40, SwagGui.item(Material.SPYGLASS, "<aqua>Sync New Textures (/swag sync)",
                    "<gray>This outfit includes a design published",
                    "<gray>since the last server restart.",
                    "",
                    "<yellow>Click <gray>to load new textures"), e -> {
                clickSound(viewer);
                if (temp.syncPlayerUnsyncedPack(viewer, true)) {
                    Text.send(viewer, "sync-loaded");
                }
            });
            temp.notifySyncHintIfNeeded(viewer);
        }

        gui.set(44, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(viewer);
            viewer.closeInventory();
        });

        gui.open(viewer);
    }

    private boolean placeInspectCard(Player viewer, SwagGui gui, int slotIdx, ItemStack piece) {
        String brand = GarmentItem.getBrandName(piece);
        Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(piece));
        boolean unsynced = d != null && !d.isSyncedToNexo();
        ItemStack card = piece.clone();
        var meta = card.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = meta.lore() != null
                ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(net.kyori.adventure.text.Component.empty());
        lore.add(Text.mini("<yellow>Click <gray>to view <gold>" + Text.escape(brand) + "</gold> in Lookbook"));
        meta.lore(lore);
        card.setItemMeta(meta);

        gui.set(slotIdx, card, e -> {
            clickSound(viewer);
            openLookbook(viewer, brand, false, 0);
        });
        return unsynced;
    }

    // ---- 12b. Custom Jewelry & Wearable Bags Loadout (/swag jewelry) ----

    public void openAccessories(Player player) {
        TailorManager tm = CitySwag.getTailorManager();
        if (tm.isRestrictedByPolice(player)) {
            Text.send(player, "pockets-cuffed");
            return;
        }
        String title = Configuration.getGuis().getString("accessories.title", "<dark_gray>Jewelry & Bags");
        SwagGui gui = new SwagGui(5, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        AccessoryLoadout loadout = CitySwag.getDatabaseManager().getOrCreateAccessoryLoadout(player.getUniqueId());
        int maxVis = CitySwag.getRiderRenderer() != null ? CitySwag.getRiderRenderer().getMaxVisiblePerPlayer() : 3;
        JewelryMaterial.AggregatedJewelryProfile profile = tm.getJewelryProfile(player.getUniqueId());
        long weightRounded = Math.round(profile.effectiveWeightUnits());
        String speedLine = profile.walkSpeedPenalty() < -0.001
                ? "<red>" + Math.round(profile.walkSpeedPenalty() * 100.0) + "% heavy weight walk speed"
                : "<green>0% slowdown (up to 64 units free)";

        gui.set(4, SwagGui.item(Material.DIAMOND,
                "<light_purple>Equipped Jewelry & Bag",
                "<gray>Click custom jewelry or a bag in your",
                "<gray>inventory below to equip it (max " + maxVis + " in 3D).",
                "<gray>Effective Weight: <white>" + weightRounded + " units <dark_gray>| " + speedLine,
                "<dark_gray>Same material across slots: 100% / 25% / 10%."), null);

        int[] itemSlots = {10, 11, 12, 14, 15, 16};
        int[] toggleSlots = {19, 20, 21, 23, 24, 25};
        Material[] emptyIcons = {
                Material.SPYGLASS, Material.GOLD_INGOT, Material.BUNDLE,
                Material.CLOCK, Material.GOLD_NUGGET, Material.IRON_NUGGET
        };

        for (int i = 0; i < AccessoryLoadout.SLOTS.size(); i++) {
            Garment slot = AccessoryLoadout.SLOTS.get(i);
            ItemStack equipped = loadout.get(slot);

            if (GarmentItem.isGarment(equipped)) {
                if (slot == Garment.FINGER && GarmentItem.isWeddingRing(equipped)) {
                    GarmentItem.refreshLore(equipped, tm.getInfusions());
                }
                ItemStack card = equipped.clone();
                var meta = card.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = meta.lore() != null
                        ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(net.kyori.adventure.text.Component.empty());
                lore.add(Text.mini("<yellow>Left-Click <gray>to unequip"));
                if (slot == Garment.BACK) {
                    lore.add(Text.mini("<aqua>Right-Click <gray>to open bag storage"));
                } else if (slot == Garment.WRIST) {
                    lore.add(Text.mini("<gold>Right-Click <gray>to check watch time ("
                            + TailorManager.formatWorldClock(player.getWorld()) + ")"));
                }
                meta.lore(lore);
                card.setItemMeta(meta);

                gui.set(itemSlots[i], card, e -> {
                    if (e.getClick() == ClickType.RIGHT && slot == Garment.BACK) {
                        clickSound(player);
                        tm.openWornPockets(player);
                    } else if (e.getClick() == ClickType.RIGHT && slot == Garment.WRIST) {
                        clickSound(player);
                        Text.send(player, "watch-time-check", "%time%", TailorManager.formatWorldClock(player.getWorld()));
                    } else if (tm.unequipAccessoryToPlayer(player, slot)) {
                        openAccessories(player);
                    }
                });
            } else {
                gui.set(itemSlots[i], SwagGui.item(emptyIcons[i],
                        "<gray>" + slot.title() + " Slot: Empty",
                        "<gray>Click a custom <white>" + slot.title().toLowerCase(Locale.ROOT) + "</white> in",
                        "<gray>your inventory below to equip it."), null);
            }

            if (slot.supports3dRider) {
                boolean vis = loadout.isVisible3d(slot);
                gui.set(toggleSlots[i], SwagGui.item(
                        vis ? Material.LIME_DYE : Material.GRAY_DYE,
                        vis ? ("<green>3D Visible: " + slot.title()) : ("<gray>3D Hidden: " + slot.title()),
                        "<gray>All equipped perks stay active",
                        "<gray>even while 3D rendering is hidden.",
                        "<dark_gray>Max " + maxVis + " visible 3D pieces at once.",
                        "",
                        vis ? "<yellow>Click to hide 3D model" : "<yellow>Click to show in 3D"
                ), e -> {
                    clickSound(player);
                    tm.toggleAccessory3dVisible(player, slot);
                    openAccessories(player);
                });
            } else if (slot == Garment.FINGER && GarmentItem.isWeddingRing(equipped)) {
                boolean yours = GarmentItem.getWeddingSpouseFor(equipped, player.getUniqueId()) != null;
                boolean married = yours && GarmentItem.isWeddingMarriageStillActive(equipped);
                boolean isPrimary = married && tm.isProtectedPrimaryWeddingRing(player.getUniqueId(), loadout, equipped);
                boolean aura = isPrimary && tm.isSpouseNearbyWithActiveWeddingRing(player);

                if (!yours) {
                    gui.set(toggleSlots[i], SwagGui.item(Material.GRAY_STAINED_GLASS_PANE,
                            "<gray>Unbound Wedding Ring",
                            "<gray>Material perks stay active, but",
                            "<gray>wedding death-protection applies",
                            "<gray>only to the married couple."), null);
                } else if (!married) {
                    gui.set(toggleSlots[i], SwagGui.item(Material.WITHER_ROSE,
                            "<red>Marriage Ended (No Protection)",
                            "<gray>You keep this ring and its stats,",
                            "<gray>but wedding death-protection and",
                            "<gray>the spouse aura have ended."), null);
                } else if (isPrimary) {
                    gui.set(toggleSlots[i], SwagGui.withGlint(SwagGui.item(Material.GOLDEN_APPLE,
                            "<gold>Primary Wedding Ring (Protected)",
                            "<green>Protected from dropping on death.",
                            aura
                                    ? "<gold>Spouse Aura Active: 0% clothing wear!"
                                    : "<gray>Within 20 blocks of spouse: 0% clothing wear.",
                            "<dark_gray>Only 1 wedding ring can be Primary."), true), null);
                } else {
                    gui.set(toggleSlots[i], SwagGui.item(Material.NAME_TAG,
                            "<yellow>Secondary Wedding Ring",
                            "<gray>Not protected on death right now.",
                            "<gray>Players with multiple marriages can",
                            "<gray>protect only 1 Primary Wedding Ring.",
                            "",
                            "<yellow>Click to set as Primary Wedding Ring"), e -> {
                        if (tm.designateEquippedRingAsPrimary(player)) {
                            openAccessories(player);
                        }
                    });
                }
            } else {
                gui.set(toggleSlots[i], SwagGui.item(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "<dark_gray>" + slot.title() + " Display",
                        "<gray>Active perks & shown in <white>/swag inspect</white>."), null);
            }
        }

        gui.set(36, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(38, SwagGui.item(Material.BLAST_FURNACE, "<gold>Melt Jewelry (85%)",
                "<gray>Melt unequipped jewelry in your",
                "<gray>inventory at a Loom (<white>/swag melt</white>)."), e -> {
            if (!hasNearbyLoomOrBypass(player)) return;
            clickSound(player);
            openMeltPicker(player);
        });

        gui.set(40, SwagGui.item(Material.BUNDLE, "<aqua>Open Pockets & Bag",
                "<gray>Access storage on your worn",
                "<gray>shirt, pants, and wearable bag."), e -> {
            clickSound(player);
            tm.openWornPockets(player);
        });

        gui.set(44, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.setBottomClickHandler(e -> {
            int storageSlot = e.getSlot();
            if (storageSlot >= 0 && storageSlot < 36) {
                if (tm.equipAccessoryFromStorage(player, storageSlot)) {
                    openAccessories(player);
                }
            }
        });

        gui.open(player);
    }

    // ---- 13. Wardrobe Closet (/swag closet) ----

    public void openCloset(Player player) {
        String title = Configuration.getGuis().getString("closet.title", "<dark_gray>Wardrobe Closet");
        SwagGui gui = new SwagGui(4, Text.mini(title));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        ClosetManager cm = CitySwag.getClosetManager();
        boolean nearLoom = cm.hasNearbyLoomForSwap(player);
        boolean blockedCombat = cm.isInCombatCooldown(player);

        gui.set(4, SwagGui.item(nearLoom && !blockedCombat ? Material.LOOM : Material.COMPASS,
                nearLoom && !blockedCombat ? "<green>Ready to Swap Outfits" : "<yellow>Browse Mode (Need Nearby Loom)",
                nearLoom && !blockedCombat
                        ? List.of("<gray>Click any slot below to store or", "<gray>swap empty-pocketed outfits.")
                        : List.of("<gray>You can view and rename outfits anywhere.",
                                  "<yellow>Stand near a Loom (outside combat) to swap.")), null);

        int maxSlots = cm.getMaxOutfits();
        int[] uiSlots = {11, 12, 13, 14, 15};
        for (int idx = 0; idx < maxSlots && idx < uiSlots.length; idx++) {
            final int slotIdx = idx;
            ClosetOutfit outfit = CitySwag.getDatabaseManager().getClosetOutfit(player.getUniqueId(), slotIdx);
            String name = outfit != null ? outfit.getName() : ClosetOutfit.defaultName(slotIdx);

            if (outfit == null || outfit.isEmpty()) {
                List<String> lore = List.of(
                        "<gray>Empty outfit slot.",
                        "<gray>Stores your currently worn",
                        "<gray>custom clothes (pockets must be empty).",
                        "",
                        "<yellow>Left-Click <gray>to store current outfit",
                        "<aqua>Right-Click <gray>to rename slot"
                );
                gui.set(uiSlots[idx], SwagGui.item(Material.ARMOR_STAND, "<white>" + Text.escape(name), lore), e -> {
                    if (e.getClick() == ClickType.RIGHT) {
                        clickSound(player);
                        SwagDialogs.openRenameClosetOutfit(player, slotIdx, name, null);
                    } else if (cm.storeCurrentOutfit(player, slotIdx)) {
                        openCloset(player);
                    }
                });
            } else {
                List<String> lore = new ArrayList<>(outfit.summaryLines());
                lore.add("");
                lore.add("<yellow>Left-Click <gray>to swap with worn clothes");
                lore.add("<green>Shift + Left-Click <gray>to withdraw to inventory");
                lore.add("<aqua>Right-Click <gray>to rename outfit");

                Material iconMat = Material.LEATHER_CHESTPLATE;
                int rgb = 0xD4AC6E;
                for (int s = 0; s < 4; s++) {
                    ItemStack p = outfit.getItem(s);
                    if (GarmentItem.isGarment(p)) {
                        iconMat = p.getType();
                        Design d = CitySwag.getDatabaseManager().getDesign(GarmentItem.getDesignId(p));
                        if (d != null) rgb = d.getDominantRgb();
                        break;
                    }
                }

                gui.set(uiSlots[idx], SwagGui.leatherItem(iconMat, rgb,
                        "<gold>" + Text.escape(name) + " <gray>(" + outfit.pieceCount() + " pcs)", lore), e -> {
                    if (e.getClick() == ClickType.RIGHT) {
                        clickSound(player);
                        SwagDialogs.openRenameClosetOutfit(player, slotIdx, name, null);
                    } else if (e.getClick() == ClickType.SHIFT_LEFT) {
                        if (cm.withdrawOutfit(player, slotIdx)) {
                            openCloset(player);
                        }
                    } else {
                        if (cm.swapOutfit(player, slotIdx)) {
                            openCloset(player);
                        }
                    }
                });
            }
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.open(player);
    }

    // ---- 14. Storefront Mannequins (Showcase, Editor & List) ----

    public void openMannequinShowcase(Player viewer, Mannequin m) {
        ArmorStand stand = CitySwag.getMannequinManager().resolveLoadedStand(m);
        String rawTitle = Configuration.getGuis().getString("mannequin-showcase.title", "<dark_gray>Showcase: %title%")
                .replace("%title%", m.getTitle());
        SwagGui gui = new SwagGui(4, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        EquipmentSlot[] eqOrder = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] labels = {"Hat", "Shirt", "Pants", "Boots"};
        int[] cardSlots = {10, 12, 14, 16};
        int count = 0;

        EntityEquipment eq = stand != null ? stand.getEquipment() : null;
        for (int i = 0; i < eqOrder.length; i++) {
            ItemStack piece = eq != null ? eq.getItem(eqOrder[i]) : null;
            if (GarmentItem.isGarment(piece)) {
                count++;
                String brand = GarmentItem.getBrandName(piece);
                ItemStack card = piece.clone();
                var meta = card.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = meta.lore() != null
                        ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(net.kyori.adventure.text.Component.empty());
                lore.add(Text.mini("<yellow>Click <gray>to view <gold>" + Text.escape(brand) + "</gold> in Lookbook"));
                meta.lore(lore);
                card.setItemMeta(meta);

                gui.set(cardSlots[i], card, e -> {
                    clickSound(viewer);
                    openLookbook(viewer, brand, false, 0);
                });
            } else {
                gui.set(cardSlots[i], SwagGui.item(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "<dark_gray>" + labels[i] + ": Empty"), null);
            }
        }

        int trySec = Configuration.getMannequins().getInt("mannequins.try-on-seconds", 12);
        int finalCount = count;
        gui.set(22, SwagGui.withGlint(SwagGui.item(Material.ENDER_EYE,
                "<gold>Try On Preview <gray>(" + trySec + "s)",
                "<gray>Brand: <gold>" + Text.escape(m.getBrandName()),
                "<gray>Preview this outfit on your own",
                "<gray>character in third-person (F5).",
                "",
                finalCount > 0 ? "<yellow>Click to try on" : "<dark_gray>No clothes on display yet"), finalCount > 0), e -> {
            if (stand != null && finalCount > 0) {
                CitySwag.getMannequinManager().startTryOnPreview(viewer, stand);
            }
        });

        gui.set(27, SwagGui.item(Material.BOOK, "<green>Browse Brand in Lookbook",
                "<gray>Filter Lookbook to <gold>" + Text.escape(m.getBrandName())), e -> {
            clickSound(viewer);
            openLookbook(viewer, m.getBrandName(), false, 0);
        });

        if (CitySwag.getMannequinManager().canManage(viewer, m)) {
            gui.set(31, SwagGui.item(Material.SHEARS, "<aqua>Edit Mannequin",
                    "<gray>Change clothes, pose, or title."), e -> {
                clickSound(viewer);
                openMannequinEditor(viewer, m);
            });
        }

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(viewer);
            viewer.closeInventory();
        });

        gui.open(viewer);
    }

    public void openMannequinEditor(Player player, Mannequin m) {
        MannequinManager mm = CitySwag.getMannequinManager();
        if (!mm.canManage(player, m)) {
            openMannequinShowcase(player, m);
            return;
        }
        ArmorStand stand = mm.resolveLoadedStand(m);
        if (stand == null) {
            Text.send(player, "mannequin-unloaded");
            return;
        }

        String rawTitle = Configuration.getGuis().getString("mannequin-edit.title", "<dark_gray>Edit Mannequin")
                .replace("%title%", m.getTitle());
        SwagGui gui = new SwagGui(4, Text.mini(rawTitle));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        gui.set(4, SwagGui.item(Material.NAME_TAG,
                "<gold>" + Text.escape(m.getTitle()),
                "<gray>Brand: <gold>" + Text.escape(m.getBrandName()),
                "<gray>Click any custom clothing item in",
                "<gray>your inventory below to dress it.",
                "",
                "<yellow>Click to rename"), e -> {
            clickSound(player);
            SwagDialogs.openRenameMannequin(player, m);
        });

        EquipmentSlot[] eqOrder = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] labels = {"Hat", "Shirt", "Pants", "Boots"};
        int[] cardSlots = {10, 12, 14, 16};
        EntityEquipment eq = stand.getEquipment();

        for (int i = 0; i < eqOrder.length; i++) {
            final EquipmentSlot eqSlot = eqOrder[i];
            ItemStack piece = eq.getItem(eqSlot);
            if (GarmentItem.isGarment(piece)) {
                ItemStack card = piece.clone();
                var meta = card.getItemMeta();
                List<net.kyori.adventure.text.Component> lore = meta.lore() != null
                        ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(net.kyori.adventure.text.Component.empty());
                lore.add(Text.mini("<yellow>Click <gray>to take off mannequin"));
                meta.lore(lore);
                card.setItemMeta(meta);

                gui.set(cardSlots[i], card, e -> {
                    if (mm.unequipSlotToPlayer(player, m, stand, eqSlot)) {
                        openMannequinEditor(player, m);
                    }
                });
            } else {
                gui.set(cardSlots[i], SwagGui.item(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "<gray>" + labels[i] + " Slot: Empty",
                        "<gray>Click a " + labels[i].toLowerCase(Locale.ROOT) + " in your",
                        "<gray>inventory below to place it here."), null);
            }
        }

        gui.set(22, SwagGui.item(Material.ARMOR_STAND,
                "<aqua>Pose: <white>" + m.getPose().title(),
                "<gray>Non-ticking shop pose.",
                "",
                "<yellow>Click to cycle pose"), e -> {
            clickSound(player);
            m.setPose(m.getPose().next());
            mm.applyStandFlags(stand, m.getPose());
            CitySwag.getDatabaseManager().saveMannequin(m);
            openMannequinEditor(player, m);
        });

        gui.set(27, SwagGui.item(Material.ENDER_EYE, "<green>View Customer Showcase"), e -> {
            clickSound(player);
            openMannequinShowcase(player, m);
        });

        gui.set(31, SwagGui.item(Material.RED_STAINED_GLASS_PANE, "<red>Remove Mannequin",
                "<gray>Returns all clothes on it and",
                "<gray>unregisters this Armor Stand."), e -> {
            clickSound(player);
            SwagDialogs.openConfirmRemoveMannequin(player, m);
        });

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
            clickSound(player);
            player.closeInventory();
        });

        gui.setBottomClickHandler(e -> {
            int storageSlot = e.getSlot();
            if (storageSlot >= 0 && storageSlot < 36) {
                if (mm.equipFromPlayerStorage(player, m, stand, storageSlot)) {
                    openMannequinEditor(player, m);
                }
            }
        });

        gui.open(player);
    }

    public void openMannequinList(Player player) {
        List<Mannequin> list = CitySwag.getMannequinManager().listAccessible(player);
        SwagGui gui = new SwagGui(4, Text.mini("<dark_gray>Storefront Mannequins"));
        gui.fillBorder(Material.GRAY_STAINED_GLASS_PANE);

        if (list.isEmpty()) {
            gui.set(13, SwagGui.item(Material.ARMOR_STAND, "<gray>No Active Mannequins",
                    "<gray>Place an empty Armor Stand, look at it,",
                    "<gray>and run <white>/swag mannequin</white>."), null);
        }

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        for (int i = 0; i < list.size() && i < slots.length; i++) {
            Mannequin m = list.get(i);
            boolean loaded = CitySwag.getMannequinManager().resolveLoadedStand(m) != null;
            List<String> lore = List.of(
                    "<gray>Brand: <gold>" + Text.escape(m.getBrandName()),
                    "<gray>Location: <white>" + Math.round(m.getX()) + ", " + Math.round(m.getY()) + ", " + Math.round(m.getZ())
                            + " <dark_gray>(" + m.getWorldName() + ")",
                    "<gray>Pose: <aqua>" + m.getPose().title(),
                    "",
                    loaded ? "<yellow>Click to edit mannequin" : "<dark_gray>Walk near this shop chunk to edit"
            );
            gui.set(slots[i], SwagGui.item(Material.ARMOR_STAND, "<gold>" + Text.escape(m.getTitle()), lore), e -> {
                if (!loaded) {
                    Text.send(player, "mannequin-unloaded");
                    return;
                }
                clickSound(player);
                openMannequinEditor(player, m);
            });
        }

        gui.set(27, SwagGui.item(Material.ARROW, "<yellow>Back to Menu"), e -> {
            clickSound(player);
            openAtelier(player);
        });

        gui.set(35, SwagGui.item(Material.BARRIER, "<red>Close"), e -> {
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
