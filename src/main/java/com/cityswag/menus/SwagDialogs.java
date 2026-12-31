package com.cityswag.menus;

import com.cityswag.CitySwag;
import com.cityswag.designs.Draft;
import com.cityswag.designs.PublishForm;
import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.painting.PaintSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Paper 26.2+ dialogs for hex colors, draft editing, publishing, search filters,
 * factory setup, and the interactive /swag guide.
 */
public final class SwagDialogs {

    private static final ClickCallback.Options ONE_SHOT = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private SwagDialogs() {}

    private static void present(Player player, Dialog dialog) {
        Bukkit.getScheduler().runTask(CitySwag.getInstance(), () -> {
            if (!player.isOnline()) return;
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof SwagGui) {
                player.closeInventory();
            }
            player.showDialog(dialog);
        });
    }

    private static ActionButton actionBtn(String miniLabel, String miniTooltip, int width,
                                          io.papermc.paper.registry.data.dialog.action.DialogActionCallback callback) {
        ActionButton.Builder builder = ActionButton.builder(Text.mini(miniLabel)).width(width);
        if (miniTooltip != null && !miniTooltip.isBlank()) {
            builder.tooltip(Text.mini(miniTooltip));
        }
        builder.action(DialogAction.customClick((view, audience) ->
                Bukkit.getScheduler().runTask(CitySwag.getInstance(), () -> callback.accept(view, audience)), ONE_SHOT));
        return builder.build();
    }

    private static String clamp(String value, int maxLen) {
        if (value == null) return "";
        return value.length() > maxLen ? value.substring(0, maxLen) : value;
    }

    // ---- 1. Custom Hex Color ----

    public static void openHexColor(Player player, PaintSession session, String initialInput, String errorNotice) {
        session.setDialogOpen(true);
        String currentHex = Text.toHex(session.getBrush().getColor());
        String prefill = clamp((initialInput == null || initialInput.isBlank()) ? currentHex : initialInput, 7);

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 240));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Current: <color:" + currentHex.toLowerCase() + ">■</color> <white>" + currentHex
                        + "</white>\n<gray>Enter a 6-digit hex code like <white>#E63946</white>."), 240));

        List<DialogInput> inputs = List.of(
                DialogInput.text("hex_color", Text.mini("<white>Hex Color"))
                        .width(200)
                        .maxLength(7)
                        .initial(prefill)
                        .build()
        );

        ActionButton apply = actionBtn("<green>Apply", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("hex_color");
            Integer argb = Text.parseHexArgb(raw == null ? "" : raw.trim());
            if (argb == null) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openHexColor(player, session, raw, "Use 6 hex digits (example: #E63946).");
                return;
            }
            session.setDialogOpen(false);
            PaintSession live = CitySwag.getPaintManager().getSession(player.getUniqueId());
            if (live != null) {
                live.setDialogOpen(false);
                live.getBrush().selectCustomColor(argb);
                live.draw();
            }
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
            Text.send(player, "hex-picked", "%hex%", Text.toHex(argb));
        });

        ActionButton back = actionBtn("<gray>Back", "", 115, (view, aud) -> {
            session.setDialogOpen(false);
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            }
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Custom Color"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(apply, back)));

        present(player, dialog);
    }

    // ---- 2. Edit Draft ----

    public static void openEditDraft(Player player, Draft draft, String errorNotice) {
        int maxName = Configuration.getConfig().getInt("settings.max-name-length", 32);
        int covPct = (int) Math.round(draft.getPainting().uvCoverage() * 100);

        ItemStack previewIcon = SwagGui.leatherItem(
                draft.getGarment().leatherMaterial,
                draft.getPainting().dominantRgb(),
                "<white>" + Text.escape(draft.getName())
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 240));
        }
        bodies.add(DialogBody.item(previewIcon)
                .description(DialogBody.plainMessage(Text.mini(
                        "<gray>" + draft.getGarment().title() + " <dark_gray>(" + covPct + "% painted)"), 200))
                .showTooltip(false)
                .build());

        List<DialogInput> inputs = List.of(
                DialogInput.text("draft_name", Text.mini("<white>Name"))
                        .width(220)
                        .maxLength(maxName)
                        .initial(clamp(draft.getName(), maxName))
                        .build(),
                DialogInput.text("collection", Text.mini("<aqua>Collection"))
                        .width(220)
                        .maxLength(24)
                        .initial(clamp(draft.getCollection(), 24))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            Draft live = CitySwag.getDatabaseManager().getDraft(player.getUniqueId(), draft.getId());
            if (live == null) {
                CitySwag.getMenuManager().openDrafts(player);
                return;
            }
            String rawName = view.getText("draft_name");
            String cleanName = rawName == null ? "" : rawName.trim();
            if (cleanName.isEmpty() || cleanName.length() > maxName) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openEditDraft(player, live, "Name must be 1-" + maxName + " characters.");
                return;
            }
            String rawColl = view.getText("collection");
            String cleanColl = (rawColl == null || rawColl.isBlank()) ? "Core" : clamp(rawColl.trim(), 24);

            live.setName(cleanName);
            live.setCollection(cleanColl);
            CitySwag.getDatabaseManager().saveDraft(live);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua>Edit Draft"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    // ---- 3. Delete Draft ----

    public static void openConfirmDeleteDraft(Player player, Draft draft) {
        ItemStack icon = SwagGui.leatherItem(
                draft.getGarment().leatherMaterial,
                draft.getPainting().dominantRgb(),
                "<white>" + Text.escape(draft.getName())
        );

        List<DialogBody> bodies = List.of(
                DialogBody.item(icon)
                        .description(DialogBody.plainMessage(Text.mini(
                                "<white>" + Text.escape(draft.getName()) + "\n<gray>"
                                        + draft.getGarment().title() + " / " + Text.escape(draft.getCollection())), 200))
                        .showTooltip(false)
                        .build(),
                DialogBody.plainMessage(Text.mini("<red>Delete this draft? This can't be undone."), 240)
        );

        ActionButton confirm = actionBtn("<red>Delete", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), draft.getId());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.8f);
            Text.send(player, "draft-deleted", "%name%", draft.getName());
            CitySwag.getMenuManager().openDrafts(player);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<red>Delete Draft?"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build())
                .type(DialogType.confirmation(confirm, back)));

        present(player, dialog);
    }

    // ---- 4. Publish Design Details ----

    public static void openPublishDetails(Player player, PublishForm form, Runnable onBack, String backLabel, String errorNotice) {
        int maxName = Configuration.getConfig().getInt("settings.max-name-length", 32);
        int maxCap = Configuration.getConfig().getInt("settings.publishing.max-limited-editions", 500);
        int covPct = (int) Math.round(form.getDraft().getPainting().uvCoverage() * 100);

        List<CityCorpHook.CorpSummary> corps = CityCorpHook.getPlayerCorporations(player.getUniqueId());
        long candidateCorpId = form.getCorpId();
        boolean foundCorp = candidateCorpId > 0 && corps.stream().anyMatch(c -> c.id() == candidateCorpId);
        if (!foundCorp) {
            form.setCorpId(0L);
            form.setBrandName("Independent");
        }
        long activeCorpId = foundCorp ? candidateCorpId : 0L;

        List<SingleOptionDialogInput.OptionEntry> brandOptions = new ArrayList<>();
        brandOptions.add(SingleOptionDialogInput.OptionEntry.create(
                "0",
                Text.mini("<white>Independent"),
                activeCorpId == 0L
        ));
        for (CityCorpHook.CorpSummary corp : corps) {
            brandOptions.add(SingleOptionDialogInput.OptionEntry.create(
                    String.valueOf(corp.id()),
                    Text.mini("<gold>" + Text.escape(corp.name())),
                    activeCorpId == corp.id()
            ));
        }

        ItemStack icon = SwagGui.leatherItem(
                form.getDraft().getGarment().leatherMaterial,
                form.getDraft().getPainting().dominantRgb(),
                "<white>" + Text.escape(form.getName())
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 250));
        }
        bodies.add(DialogBody.item(icon)
                .description(DialogBody.plainMessage(Text.mini(
                        "<gray>" + form.getDraft().getGarment().title()
                                + " <dark_gray>(" + covPct + "% painted)"), 210))
                .showTooltip(false)
                .build());

        List<DialogInput> inputs = List.of(
                DialogInput.text("design_name", Text.mini("<white>Name"))
                        .width(240)
                        .maxLength(maxName)
                        .initial(clamp(form.getName(), maxName))
                        .build(),
                DialogInput.singleOption("brand", Text.mini("<gold>Brand"), brandOptions)
                        .width(240)
                        .build(),
                DialogInput.text("collection", Text.mini("<aqua>Collection"))
                        .width(240)
                        .maxLength(24)
                        .initial(clamp(form.getCollection(), 24))
                        .build(),
                DialogInput.text("max_editions", Text.mini("<light_purple>Max Copies <gray>(0 = Unlimited, 1-" + maxCap + ")"))
                        .width(240)
                        .maxLength(6)
                        .initial(String.valueOf(Math.max(0, form.getMaxEditions())))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;

            String rawName = view.getText("design_name");
            String cleanName = rawName == null ? "" : rawName.trim();

            String rawColl = view.getText("collection");
            String cleanColl = (rawColl == null || rawColl.isBlank()) ? "Core" : clamp(rawColl.trim(), 24);
            form.setCollection(cleanColl);

            String brandRaw = view.getText("brand");
            long chosenCorpId = 0L;
            try {
                if (brandRaw != null) chosenCorpId = Long.parseLong(brandRaw.trim());
            } catch (NumberFormatException ignored) {}

            if (chosenCorpId > 0) {
                long targetId = chosenCorpId;
                CityCorpHook.CorpSummary matched = corps.stream().filter(c -> c.id() == targetId).findFirst().orElse(null);
                if (matched != null) {
                    form.setCorpId(matched.id());
                    form.setBrandName(matched.name());
                } else {
                    form.setCorpId(0L);
                    form.setBrandName("Independent");
                }
            } else {
                form.setCorpId(0L);
                form.setBrandName("Independent");
            }

            if (cleanName.isEmpty() || cleanName.length() > maxName) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openPublishDetails(player, form, onBack, backLabel,
                        "Name must be 1-" + maxName + " characters.");
                return;
            }
            form.setName(cleanName);

            String rawEditions = view.getText("max_editions");
            int parsedEditions;
            try {
                parsedEditions = (rawEditions == null || rawEditions.isBlank()) ? 0 : Integer.parseInt(rawEditions.trim());
            } catch (NumberFormatException ex) {
                parsedEditions = -1;
            }
            if (parsedEditions < 0 || parsedEditions > maxCap) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openPublishDetails(player, form, onBack, backLabel,
                        "Enter a whole number from 0 to " + maxCap + ".");
                return;
            }
            form.setMaxEditions(parsedEditions);

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openPublish(player, form, onBack, backLabel);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openPublish(player, form, onBack, backLabel);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Design Details"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    // ---- 5. Lookbook Search ----

    public static void openLookbookSearch(Player player, String currentFilter, boolean sortByVotes, int currentPage) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Search by name, brand, collection, or designer.\n"
                                + "<dark_gray>Leave blank to show everything."), 240)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.text("search_query", Text.mini("<white>Search"))
                        .width(230)
                        .maxLength(32)
                        .initial(clamp(currentFilter == null ? "" : currentFilter, 32))
                        .build()
        );

        ActionButton search = actionBtn("<aqua>Search", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("search_query");
            String nextFilter = (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("all")) ? null : raw.trim();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            CitySwag.getMenuManager().openLookbook(player, nextFilter, sortByVotes, 0);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openLookbook(player, currentFilter, sortByVotes, currentPage);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua>Search Lookbook"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(search, back)));

        present(player, dialog);
    }

    // ---- 6. Staff Search ----

    public static void openStaffSearch(Player player, String currentFilter, int currentPage) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Filter by designer, brand, name, or ID.\n"
                                + "<dark_gray>Leave blank to show all."), 240)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.text("search_query", Text.mini("<white>Filter"))
                        .width(230)
                        .maxLength(32)
                        .initial(clamp(currentFilter == null ? "" : currentFilter, 32))
                        .build()
        );

        ActionButton search = actionBtn("<gold>Search", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("search_query");
            String nextFilter = (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("all")) ? null : raw.trim();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            CitySwag.getMenuManager().openStaff(player, nextFilter, 0);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openStaff(player, currentFilter, currentPage);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Filter Designs"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(search, back)));

        present(player, dialog);
    }

    // ---- 7. Factory Setup & Removal Confirmation Dialogs ----

    public static void openFactorySetup(Player player, Block loom) {
        var fm = CitySwag.getFactoryManager();
        List<NexoHook.IngredientSpec> cost = fm.getSetupIngredients();
        StringBuilder costText = new StringBuilder();
        for (NexoHook.IngredientSpec sp : cost) {
            int have = NexoHook.countInStorage(player, sp);
            if (!costText.isEmpty()) costText.append("\n");
            costText.append(have >= sp.amount() ? "<green>" : "<red>")
                    .append(have).append("/").append(sp.amount())
                    .append(" <white>").append(Text.escape(sp.displayName()));
        }

        List<CityCorpHook.CorpSummary> allowedCorps = CityCorpHook.getPlayerCorporations(player.getUniqueId()).stream()
                .filter(c -> CityCorpHook.hasRolePermission(c.id(), player.getUniqueId(),
                        CityCorpHook.PERM_MANAGE_FACTORIES))
                .toList();

        List<SingleOptionDialogInput.OptionEntry> ownerOpts = new ArrayList<>();
        int soloCount = fm.countBySoloPlayer(player.getUniqueId());
        int soloMax = Configuration.getFactories().getInt("limits.max-per-player", 2);
        ownerOpts.add(SingleOptionDialogInput.OptionEntry.create(
                "0",
                Text.mini("<white>Personal <gray>(" + soloCount + "/" + soloMax + ")"),
                true
        ));
        int corpMax = Configuration.getFactories().getInt("limits.max-per-corp", 6);
        for (CityCorpHook.CorpSummary c : allowedCorps) {
            int cnt = fm.countByCorp(c.id());
            ownerOpts.add(SingleOptionDialogInput.OptionEntry.create(
                    String.valueOf(c.id()),
                    Text.mini("<gold>" + Text.escape(c.name()) + " <gray>(" + cnt + "/" + corpMax + ")"),
                    false
            ));
        }

        List<DialogBody> bodies = List.of(
                DialogBody.item(new ItemStack(Material.LOOM))
                        .description(DialogBody.plainMessage(Text.mini(
                                "<gray>Location: <white>" + loom.getX() + ", " + loom.getY() + ", " + loom.getZ()
                                        + "\n<gray>Setup Cost:\n" + costText), 210))
                        .showTooltip(false)
                        .build()
        );

        List<DialogInput> inputs = List.of(
                DialogInput.singleOption("owner", Text.mini("<gold>Owner"), ownerOpts)
                        .width(230)
                        .build()
        );

        ActionButton create = actionBtn("<green>Create Factory", "", 125, (view, aud) -> {
            if (!player.isOnline()) return;
            long corpId = 0L;
            try {
                String raw = view.getText("owner");
                if (raw != null) corpId = Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {}

            FactoryLine created = fm.registerFactory(player, loom, corpId);
            if (created != null) {
                CitySwag.getMenuManager().openFactory(player, created);
            } else {
                CitySwag.getMenuManager().openAtelier(player);
            }
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openAtelier(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Set Up Factory"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(create, back)));

        present(player, dialog);
    }

    public static void openConfirmRemoveFactory(Player player, FactoryLine line) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Owner: <gold>" + Text.escape(line.getBrandName())
                                + "\n<gray>Location: <white>" + line.getLoomX() + ", " + line.getLoomY() + ", " + line.getLoomZ()
                                + "\n\n<red>Remove this factory registration? Your barrels and items stay in place."), 250)
        );

        ActionButton remove = actionBtn("<red>Remove", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getFactoryManager().unregisterFactory(line);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.85f);
            Text.send(player, "factory-removed");
        });

        ActionButton back = actionBtn("<yellow>Back", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openFactory(player, line);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<red>Remove Factory?"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build())
                .type(DialogType.confirmation(remove, back)));

        present(player, dialog);
    }

    // ---- 8. Paper 26.2 Native Dialog Guide (/swag guide) ----

    public static void openGuide(Player player) {
        List<Dialog> pages = List.of(
                guidePage(player, "<gold>1. Painting", "<gold>Painting Clothes (Artists)",
                        "<white>1. Open the Menu</white>\n"
                                + "<gray>Artists can Sneak + Right-Click any Loom to design and craft clothes (normal right-click still opens vanilla banner patterns).</gray>\n\n"
                                + "<white>2. Pick a Template</white>\n"
                                + "<gray>Choose a starter shape (Beanie, Cap, T-Shirt, Hoodie, Jeans, Sneakers) or a blank canvas.</gray>\n\n"
                                + "<white>3. Paint on the 3-Map Canvas</white>\n"
                                + "<gray>Hold right-click on the center map to paint. Use the right map to pick colors, enter a <white>#HEX</white> code, mirror both sides (<white>SYM</white>), or undo strokes.</gray>\n\n"
                                + "<white>4. Preview Your Outfit</white>\n"
                                + "<gray>Click <white>LAYERS</white> on the left map to preview other items with your draft, or <white>TEST FIT</white> to see it on a real armor stand.</gray>"),

                guidePage(player, "<aqua>2. Publishing", "<aqua>Publishing & Brands",
                        "<white>1. Coverage Requirement</white>\n"
                                + "<gray>Paint at least 15% of the item, then click <white>MAKE</white> on the palette map (or Shift + Left-Click a saved draft).</gray>\n\n"
                                + "<white>2. Personal vs Company Brands</white>\n"
                                + "<gray>Publish as <white>Independent</white> (only you can craft it) or pick a <gold>/corp</gold> company you work for so authorized employees can craft it.</gray>\n\n"
                                + "<white>3. Collections & Copy Limits</white>\n"
                                + "<gray>Give matching hats, shirts, pants, and boots the same <white>Collection</white> name for a +10% 4-piece set bonus. Set <white>Max Copies</white> to 0 for Unlimited (shop & factory ready) or 1+ for numbered Limited Editions.</gray>"),

                guidePage(player, "<green>3. Crafting", "<green>Crafting & Quality",
                        "<white>1. Crafting at a Loom</white>\n"
                                + "<gray>Publishing saves your design. Open <white>Tailor</white> at any Loom to craft physical copies using fabric, string, and dyes matched to your painted colors.</gray>\n\n"
                                + "<white>2. Quality Tiers</white>\n"
                                + "<gray>- <white>Standard (45)</white>: Leather (150 hit durability)\n"
                                + "- <aqua>Refined (72)</aqua>: Rabbit Hide or White Wool (300 hits)\n"
                                + "- <gold>Prime (95)</gold>: Phantom Membrane or Turtle Scute + Honeycomb & Glow Ink (500 hits)</gray>\n\n"
                                + "<white>3. 16-Use Patterns & /corp Roles</white>\n"
                                + "<gray>Company owners can grant <gold>Tailor Garments</gold> and <gold>Print Patterns</gold> in <white>/corp</white> roles. Patterns work for Unlimited designs at a Loom or inside Factories.</gray>"),

                guidePage(player, "<light_purple>4. Upgrades", "<light_purple>Upgrades & Pockets",
                        "<white>1. Adding Upgrades (Max 2)</white>\n"
                                + "<gray>Select up to 2 upgrades while crafting, or add them later in <white>Add Upgrades</white>:</gray>\n"
                                + "<gray>- <white>Cargo Pockets</white> (Shirt/Pants): 3 / 6 / 9 extra slots\n"
                                + "- <white>Kevlar Lining</white>: +0.5 to +1.5 Armor, bullet/blast & bleeding protection\n"
                                + "- <white>Running Soles</white> (Pants/Boots): +2% to +5% Walk Speed\n"
                                + "- <white>Padded Soles</white> (Pants/Boots): -10% to -25% Fall Damage & broken leg protection\n"
                                + "- <white>Thermal Lining</white>: -15% to -30% Fire & Freeze Damage\n"
                                + "- <white>Waterproof Lining</white>: +15% to +35% Swim Speed & Air\n"
                                + "- <white>Filtered Mask</white> (Hat): -25% to -65% airborne illness & spice fume risk</gray>\n\n"
                                + "<white>2. Pocket Rules</white>\n"
                                + "<gray>Open worn pockets with <white>/swag pockets</white>. Empty your pockets before taking clothes off. Dying in a drop-items zone spills pocket items onto the ground. Police frisks and pickpockets can reach worn clothes and pockets.</gray>"),

                guidePage(player, "<yellow>5. Repairs", "<yellow>Condition & Repairs",
                        "<white>1. Condition Never Breaks Items</white>\n"
                                + "<gray>Custom clothes are Unbreakable and never disappear. Combat, fall, and fire hits slowly lower Condition.</gray>\n\n"
                                + "<white>2. Low Condition</white>\n"
                                + "<gray>Below <yellow>50%</yellow>, upgrade stats run at half strength. At <red>0%</red>, stats pause and pockets only let you take items out until repaired.</gray>\n\n"
                                + "<white>3. Repairing at a Loom</white>\n"
                                + "<gray>Open <white>Repair Clothes</white> at any Loom (<white>/swag repair</white>) with <white>2x String</white> and <white>1x Water Bottle</white> (returns your empty bottle) to restore 100%.</gray>"),

                guidePage(player, "<gold>6. Factories", "<gold>Factories & Shops",
                        "<white>1. Building a Factory</white>\n"
                                + "<gray>Place two Barrels on opposite sides of a Loom: <white>[Barrel] [Loom] [Barrel]</white>. Sneak + Right-Click the Loom and click <gold>Set Up Factory</gold> (costs <white>2x Advanced Spare Parts</white> from Minetorio).</gray>\n\n"
                                + "<white>2. Running Batches</white>\n"
                                + "<gray>Right-click the Factory Loom to pick Quality, Upgrades, Barrel direction, and press Start. Load a <white>16-Use Pattern</white> and materials into the Input Barrel (hoppers work on both barrels).</gray>\n\n"
                                + "<white>3. Maintenance & Retail Shops</white>\n"
                                + "<gray>Every 32 crafted items, click <white>Tune Up</white> (<white>1x Advanced Spare Parts + 4x String</white>). Unlimited clothes stack cleanly in <gold>/corp</gold> ChestShops.</gray>")
        );

        ActionButton closeBtn = actionBtn("<gray>Close", "", 130, (v, a) -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            }
        });

        Dialog guide = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>CitySwag Guide"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(Text.mini(
                                "<gray>Pick a section below to see how clothing design, crafting, pockets, and factories work."), 260)))
                        .build())
                .type(DialogType.dialogList(RegistrySet.valueSet(RegistryKey.DIALOG, pages))
                        .columns(2)
                        .buttonWidth(135)
                        .exitAction(closeBtn)
                        .build()));

        present(player, guide);
    }

    private static Dialog guidePage(Player player, String buttonLabel, String pageTitle, String bodyMini) {
        ActionButton backBtn = actionBtn("<yellow>Back to Guide", "", 140, (v, a) -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
                openGuide(player);
            }
        });
        return Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini(pageTitle))
                        .externalTitle(Text.mini(buttonLabel))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(List.of(DialogBody.plainMessage(Text.mini(bodyMini), 280)))
                        .build())
                .type(DialogType.notice(backBtn)));
    }
}
