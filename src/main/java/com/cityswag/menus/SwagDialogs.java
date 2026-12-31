package com.cityswag.menus;

import com.cityswag.CitySwag;
import com.cityswag.closet.ClosetOutfit;
import com.cityswag.designs.Draft;
import com.cityswag.designs.PublishForm;
import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.NexoHook;
import com.cityswag.mannequin.Mannequin;
import com.cityswag.painting.ColorwayShifter;
import com.cityswag.painting.PaintSession;
import com.cityswag.painting.Painting;
import com.cityswag.tailoring.TailorSession;
import com.cityswag.hooks.MarriageMasterHook;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.tailoring.GarmentItem;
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
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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

    // ---- 2b. Clone Draft Colorway (1-Click Ramp Shift) ----

    public static void openCloneColorway(Player player, Draft source, String errorNotice) {
        int maxSlots = CitySwag.getPaintManager().getMaxDraftSlots(player);
        int usedSlots = CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).size();
        if (usedSlots >= maxSlots) {
            Text.send(player, "draft-limit", "%max%", String.valueOf(maxSlots));
            CitySwag.getMenuManager().openDrafts(player);
            return;
        }

        int maxName = Configuration.getConfig().getInt("settings.max-name-length", 32);
        List<SingleOptionDialogInput.OptionEntry> swatchEntries = new ArrayList<>();
        boolean first = true;
        for (ColorwayShifter.SwatchPreset sp : ColorwayShifter.PRESET_COLORWAYS) {
            String hex = String.format("#%06X", sp.rgb() & 0xFFFFFF);
            swatchEntries.add(SingleOptionDialogInput.OptionEntry.create(
                    sp.id(),
                    Text.mini("<color:" + hex.toLowerCase() + ">■</color> <white>" + Text.escape(sp.label())),
                    first
            ));
            first = false;
        }

        List<SingleOptionDialogInput.OptionEntry> modeEntries = List.of(
                SingleOptionDialogInput.OptionEntry.create("primary",
                        Text.mini("<green>Main Color Only <gray>(keeps logos & trim)"), true),
                SingleOptionDialogInput.OptionEntry.create("all",
                        Text.mini("<aqua>All Painted Colors"), false)
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 250));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Create a new colorway copy of <white>" + Text.escape(source.getName())
                        + "</white> in collection <aqua>" + Text.escape(source.getCollection())
                        + "</aqua> while keeping all shading intact."), 250));

        List<DialogInput> inputs = List.of(
                DialogInput.text("new_name", Text.mini("<white>New Draft Name"))
                        .width(220)
                        .maxLength(maxName)
                        .initial(clamp(source.getName() + " (Alt)", maxName))
                        .build(),
                DialogInput.singleOption("preset_swatch", Text.mini("<gold>Preset Colorway"), swatchEntries)
                        .width(220)
                        .build(),
                DialogInput.text("custom_hex", Text.mini("<gray>Optional Custom #HEX (overrides preset)"))
                        .width(220)
                        .maxLength(7)
                        .initial("")
                        .build(),
                DialogInput.singleOption("shift_mode", Text.mini("<aqua>Recolor Mode"), modeEntries)
                        .width(220)
                        .build()
        );

        ActionButton create = actionBtn("<green>Create Colorway", "", 130, (view, aud) -> {
            if (!player.isOnline()) return;
            Draft live = CitySwag.getDatabaseManager().getDraft(player.getUniqueId(), source.getId());
            if (live == null) {
                CitySwag.getMenuManager().openDrafts(player);
                return;
            }
            if (CitySwag.getDatabaseManager().getDrafts(player.getUniqueId()).size()
                    >= CitySwag.getPaintManager().getMaxDraftSlots(player)) {
                Text.send(player, "draft-limit", "%max%",
                        String.valueOf(CitySwag.getPaintManager().getMaxDraftSlots(player)));
                CitySwag.getMenuManager().openDrafts(player);
                return;
            }

            String rawName = view.getText("new_name");
            String cleanName = rawName == null ? "" : rawName.trim();
            if (cleanName.isEmpty() || cleanName.length() > maxName) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openCloneColorway(player, live, "Name must be 1-" + maxName + " characters.");
                return;
            }

            int targetRgb = ColorwayShifter.PRESET_COLORWAYS.getFirst().rgb();
            String chosenPreset = view.getText("preset_swatch");
            if (chosenPreset != null) {
                for (ColorwayShifter.SwatchPreset sp : ColorwayShifter.PRESET_COLORWAYS) {
                    if (sp.id().equalsIgnoreCase(chosenPreset)) {
                        targetRgb = sp.rgb();
                        break;
                    }
                }
            }

            String rawHex = view.getText("custom_hex");
            if (rawHex != null && !rawHex.trim().isEmpty()) {
                Integer parsed = Text.parseHexArgb(rawHex.trim());
                if (parsed == null) {
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                    openCloneColorway(player, live, "Custom #HEX must be 6 hex digits (example: #1D3557).");
                    return;
                }
                targetRgb = parsed & 0xFFFFFF;
            }

            boolean primaryOnly = !"all".equalsIgnoreCase(view.getText("shift_mode"));
            Painting shifted = ColorwayShifter.createColorway(live.getPainting(), targetRgb, primaryOnly);
            Draft cloned = new Draft(
                    UUID.randomUUID().toString(),
                    player.getUniqueId(),
                    cleanName,
                    live.getCollection(),
                    live.getGarment(),
                    shifted,
                    System.currentTimeMillis()
            );
            CitySwag.getDatabaseManager().saveDraft(cloned);
            player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.85f, 1.2f);
            Text.send(player, "colorway-created", "%name%", cleanName);
            CitySwag.getMenuManager().openDrafts(player);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 110, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Clone Colorway"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(create, back)));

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

    // ---- 7b. Wardrobe Closet Rename & Storefront Mannequin Dialogs ----

    public static void openRenameClosetOutfit(Player player, int slotIdx, String currentName, String errorNotice) {
        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 230));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Set a label for Closet Slot #" + (slotIdx + 1) + "."), 230));

        List<DialogInput> inputs = List.of(
                DialogInput.text("outfit_name", Text.mini("<white>Outfit Name"))
                        .width(210)
                        .maxLength(28)
                        .initial(clamp(currentName, 28))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("outfit_name");
            String clean = raw == null ? "" : raw.trim();
            if (clean.isEmpty() || clean.length() > 28) {
                openRenameClosetOutfit(player, slotIdx, currentName, "Name must be 1-28 characters.");
                return;
            }
            ClosetOutfit outfit = CitySwag.getDatabaseManager().getClosetOutfit(player.getUniqueId(), slotIdx);
            if (outfit == null) {
                outfit = new ClosetOutfit(player.getUniqueId(), slotIdx, clean, null, System.currentTimeMillis());
            } else {
                outfit.setName(clean);
                outfit.setUpdatedAt(System.currentTimeMillis());
            }
            CitySwag.getDatabaseManager().saveClosetOutfit(outfit);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openCloset(player);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMenuManager().openCloset(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua>Rename Outfit"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    public static void openMannequinSetup(Player player, ArmorStand stand) {
        List<SingleOptionDialogInput.OptionEntry> ownerOpts = new ArrayList<>();
        ownerOpts.add(SingleOptionDialogInput.OptionEntry.create(
                "0", Text.mini("<white>Personal <gray>(" + Text.escape(player.getName()) + ")"), true));

        if (CityCorpHook.isAvailable()) {
            for (CityCorpHook.CorpSummary c : CityCorpHook.getPlayerCorporations(player.getUniqueId())) {
                if (CityCorpHook.hasRolePermission(c.id(), player.getUniqueId(),
                        CityCorpHook.PERM_MANAGE_FACTORIES)) {
                    ownerOpts.add(SingleOptionDialogInput.OptionEntry.create(
                            String.valueOf(c.id()),
                            Text.mini("<gold>" + Text.escape(c.name()) + " <gray>(/corp)"),
                            false
                    ));
                }
            }
        }

        int maxChunk = Configuration.getMannequins().getInt("mannequins.max-per-chunk", 4);
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Register this Armor Stand as a non-ticking Storefront Mannequin (max "
                                + maxChunk + " per chunk).\n\n"
                                + "<gray>Customers can right-click it to preview your outfit in 3D and jump to your brand in the Lookbook."), 250)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.text("title", Text.mini("<white>Display Title"))
                        .width(220)
                        .maxLength(36)
                        .initial(clamp(player.getName() + " Showcase", 36))
                        .build(),
                DialogInput.singleOption("owner", Text.mini("<gold>Owner"), ownerOpts)
                        .width(220)
                        .build()
        );

        ActionButton create = actionBtn("<green>Register Mannequin", "", 135, (view, aud) -> {
            if (!player.isOnline()) return;
            long corpId = 0L;
            try {
                String raw = view.getText("owner");
                if (raw != null) corpId = Long.parseLong(raw.trim());
            } catch (NumberFormatException ignored) {}
            String title = view.getText("title");
            Mannequin created = CitySwag.getMannequinManager().registerMannequin(player, stand, corpId, title);
            if (created != null) {
                CitySwag.getMenuManager().openMannequinEditor(player, created);
            }
        });

        ActionButton cancel = actionBtn("<yellow>Cancel", "", 105, (view, aud) -> {
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            }
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Set Up Mannequin"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(create, cancel)));

        present(player, dialog);
    }

    public static void openRenameMannequin(Player player, Mannequin m) {
        List<DialogInput> inputs = List.of(
                DialogInput.text("title", Text.mini("<white>Display Title"))
                        .width(220)
                        .maxLength(36)
                        .initial(clamp(m.getTitle(), 36))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("title");
            String clean = (raw == null || raw.isBlank()) ? (m.getBrandName() + " Display") : clamp(raw.trim(), 36);
            m.setTitle(clean);
            CitySwag.getDatabaseManager().saveMannequin(m);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openMannequinEditor(player, m);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMenuManager().openMannequinEditor(player, m);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua>Rename Mannequin"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    public static void openConfirmRemoveMannequin(Player player, Mannequin m) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Display: <white>" + Text.escape(m.getTitle())
                                + "\n<gray>Brand: <gold>" + Text.escape(m.getBrandName())
                                + "\n\n<red>Unregister this mannequin? All clothes on it will be returned to you and the Armor Stand stays in place."), 250)
        );

        ActionButton remove = actionBtn("<red>Remove", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMannequinManager().unregisterMannequin(player, m);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.85f);
            Text.send(player, "mannequin-removed");
        });

        ActionButton back = actionBtn("<yellow>Back", "", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMenuManager().openMannequinEditor(player, m);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<red>Remove Mannequin?"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build())
                .type(DialogType.confirmation(remove, back)));

        present(player, dialog);
    }

    // ---- 7c. Custom Jewelry Engraving & Matched Wedding Ring Pair Dialogs ----

    public static void openJewelryEngraving(Player player, TailorSession session, String errorNotice) {
        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 240));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Add a custom 1-line engraving to this piece (up to 36 characters).\n"
                        + "<dark_gray>Leave blank to craft without an engraving."), 240));

        List<DialogInput> inputs = List.of(
                DialogInput.text("engraving_line", Text.mini("<yellow>Engraving"))
                        .width(230)
                        .maxLength(36)
                        .initial(clamp(session.getEngravingText() == null ? "" : session.getEngravingText(), 36))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("engraving_line");
            String clean = (raw == null || raw.isBlank()) ? null : clamp(raw.trim(), 36);
            session.setEngravingText(clean);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openTailorBench(player, session);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMenuManager().openTailorBench(player, session);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Custom Engraving"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    public static void openWeddingRingSetup(Player player, TailorSession session, String errorNotice) {
        List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
        online.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        List<SingleOptionDialogInput.OptionEntry> optsA = new ArrayList<>();
        List<SingleOptionDialogInput.OptionEntry> optsB = new ArrayList<>();
        UUID curA = session.getWeddingPartnerAUuid();
        UUID curB = session.getWeddingPartnerBUuid();

        for (int i = 0; i < online.size(); i++) {
            Player p = online.get(i);
            boolean selA = curA != null ? curA.equals(p.getUniqueId()) : (i == 0);
            boolean selB = curB != null ? curB.equals(p.getUniqueId()) : (i == Math.min(1, online.size() - 1));
            optsA.add(SingleOptionDialogInput.OptionEntry.create(
                    p.getUniqueId().toString(), Text.mini("<white>" + Text.escape(p.getName())), selA));
            optsB.add(SingleOptionDialogInput.OptionEntry.create(
                    p.getUniqueId().toString(), Text.mini("<white>" + Text.escape(p.getName())), selB));
        }

        List<SingleOptionDialogInput.OptionEntry> modeOpts = List.of(
                SingleOptionDialogInput.OptionEntry.create("pair",
                        Text.mini("<gold>Matched Wedding Ring Pair <gray>(crafts 2 rings)"), true),
                SingleOptionDialogInput.OptionEntry.create("single",
                        Text.mini("<gray>Standard Single Ring"), false)
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 250));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Crafts two matched wedding bands (costs 2x per-ring material). Each player can protect 1 Primary Wedding Ring on death in <white>/swag jewelry</white> while married. If partners divorce, you keep the ring, but wedding protection ends."), 250));

        List<DialogInput> inputs = new ArrayList<>();
        inputs.add(DialogInput.singleOption("ring_mode", Text.mini("<gold>Mode"), modeOpts).width(230).build());
        if (!optsA.isEmpty()) {
            inputs.add(DialogInput.singleOption("partner_a", Text.mini("<white>Partner 1"), optsA).width(230).build());
            inputs.add(DialogInput.singleOption("partner_b", Text.mini("<white>Partner 2"), optsB).width(230).build());
        }

        ActionButton save = actionBtn("<green>Apply", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            String mode = view.getText("ring_mode");
            if ("single".equalsIgnoreCase(mode)) {
                session.clearWeddingRingMode();
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.15f);
                CitySwag.getMenuManager().openTailorBench(player, session);
                return;
            }
            String rawA = view.getText("partner_a");
            String rawB = view.getText("partner_b");
            Player pA = null;
            Player pB = null;
            try {
                if (rawA != null) pA = Bukkit.getPlayer(UUID.fromString(rawA));
                if (rawB != null) pB = Bukkit.getPlayer(UUID.fromString(rawB));
            } catch (Exception ignored) {}

            if (pA == null || pB == null || pA.getUniqueId().equals(pB.getUniqueId())) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openWeddingRingSetup(player, session, "Pick two different online players.");
                return;
            }

            boolean requireMM = Configuration.getJewelry() == null
                    || Configuration.getJewelry().getBoolean("wedding-rings.require-marriage-master-when-installed", true);
            if (requireMM && MarriageMasterHook.isAvailable()
                    && !MarriageMasterHook.areMarried(pA.getUniqueId(), pB.getUniqueId())) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openWeddingRingSetup(player, session, pA.getName() + " and " + pB.getName() + " aren't married on the server.");
                return;
            }

            session.setWeddingPair(pA.getUniqueId(), pA.getName(), pB.getUniqueId(), pB.getName());
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.85f, 1.25f);
            CitySwag.getMenuManager().openTailorBench(player, session);
        });

        ActionButton back = actionBtn("<yellow>Back", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getMenuManager().openTailorBench(player, session);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Wedding Ring Pair"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    public static void openConfirmMeltJewelry(
            Player player,
            int storageSlot,
            ItemStack previewIcon,
            String designId,
            String garmentUuid,
            int investedUnits,
            int refundUnits,
            JewelryMaterial mat
    ) {
        int stacksNeeded = JewelryMaterial.stacksRequiredForUnits(refundUnits);
        String name = GarmentItem.getDesignName(previewIcon);

        List<DialogBody> bodies = List.of(
                DialogBody.item(previewIcon)
                        .description(DialogBody.plainMessage(Text.mini(
                                "<white>" + Text.escape(name)
                                        + "\n<gray>Invested: <white>" + investedUnits + "x " + Text.escape(mat.getUnitLabel())
                                        + "\n<gray>85% Return: <green>" + refundUnits + "x " + Text.escape(mat.getUnitLabel())
                                        + " <dark_gray>(" + stacksNeeded + (stacksNeeded == 1 ? " slot" : " slots") + ")"), 220))
                        .showTooltip(false)
                        .build(),
                DialogBody.plainMessage(Text.mini(
                        "<red>Melt this jewelry piece permanently? You will receive "
                                + refundUnits + "x " + Text.escape(mat.getUnitLabel()) + " and cannot undo this."), 250)
        );

        ActionButton confirm = actionBtn("<gold>Melt (85%)", "", 125, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getTailorManager().meltDownJewelry(player, storageSlot, designId, garmentUuid, investedUnits);
            CitySwag.getMenuManager().openMeltPicker(player);
        });

        ActionButton back = actionBtn("<yellow>Cancel", "", 115, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openMeltPicker(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold>Melt Down Jewelry?"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build())
                .type(DialogType.confirmation(confirm, back)));

        present(player, dialog);
    }

    // ---- 8. Paper 26.2 Native Dialog Guide (/swag guide) ----

    public static void openGuide(Player player) {
        List<Dialog> pages = List.of(
                guidePage(player, "<gold>1. Painting", "<gold>Painting Clothes, Jewelry & Bags (Artists)",
                        "<white>1. Open the Menu</white>\n"
                                + "<gray>Artists can Sneak + Right-Click any Loom to design and craft items (normal right-click still opens vanilla banner patterns).</gray>\n\n"
                                + "<white>2. Pick a Category & Template</white>\n"
                                + "<gray>Switch tabs between <white>Clothes</white> (Hats, Shirts, Pants, Boots), <light_purple>Jewelry</light_purple> (Eyewear, Neck, Wrist, Rings, Pins), and <gold>Bags</gold> (Backpacks, Duffels, Briefcases).</gray>\n\n"
                                + "<white>3. Paint on the 3-Map Canvas</white>\n"
                                + "<gray>Hold right-click on the center map to paint. Jewelry and Bags use a zoomed 16x16 pixel grid for fine detail.</gray>\n\n"
                                + "<white>4. Preview & Colorways</white>\n"
                                + "<gray>Click <white>LAYERS</white> or <white>TEST FIT</white> on the left map to preview in 3D. In <white>Saved Drafts</white>, press <white>Q</white> on any draft to clone a new colorway in one click.</gray>"),

                guidePage(player, "<aqua>2. Publishing", "<aqua>Publishing & Brands",
                        "<white>1. Coverage Requirement</white>\n"
                                + "<gray>Paint at least 15% of the item, then click <white>MAKE</white> on the palette map (or Shift + Left-Click a saved draft).</gray>\n\n"
                                + "<white>2. Personal vs Company Brands</white>\n"
                                + "<gray>Publish as <white>Independent</white> (only you can craft it) or pick a <gold>/corp</gold> company you work for so authorized employees can craft it.</gray>\n\n"
                                + "<white>3. Set Bonuses & Copy Limits</white>\n"
                                + "<gray>Matching <white>Brand + Collection</white> clothes give +10% stats at 4 pieces (matching jewelry can fill in for 1 clothing slot, or boost 4 clothes + jewelry to <gold>+15%</gold>). Set <white>Max Copies</white> to 0 for Unlimited or 1+ for Limited Editions.</gray>"),

                guidePage(player, "<green>3. Crafting", "<green>Crafting & Quality",
                        "<white>1. Crafting at a Loom</white>\n"
                                + "<gray>Open <white>Tailor</white> at any Loom to craft physical copies. Clothes and Bags use fabric, string, and dyes; stat Jewelry (<white>Eyewear, Neck, Wrist, Ring</white>) uses 8 to 1,728 blocks of Copper, Lapis, Gold, Emerald, or Diamond (or Azalite Ingots). Pins use <white>2x Iron Ingot + 1x Dye</white>.</gray>\n\n"
                                + "<white>2. Clothing & Bag Quality Tiers</white>\n"
                                + "<gray>- <white>Standard (45)</white>: Leather (6-slot Bag)\n"
                                + "- <aqua>Refined (72)</aqua>: Rabbit Hide or White Wool (9-slot Bag)\n"
                                + "- <gold>Prime (95)</gold>: Phantom Membrane or Turtle Scute (18-slot Bag)</gray>\n\n"
                                + "<white>3. 16-Use Patterns & /corp Roles</white>\n"
                                + "<gray>Company owners can grant <gold>Tailor Garments</gold> and <gold>Print Patterns</gold> in <white>/corp</white> roles. Patterns work for Unlimited clothes, jewelry, and bags at a Loom or inside Factories.</gray>"),

                guidePage(player, "<light_purple>4. Upgrades", "<light_purple>Upgrades & Pockets",
                        "<white>1. Clothing Upgrades (Max 2)</white>\n"
                                + "<gray>Select up to 2 upgrades while crafting clothes, or add them later in <white>Add Upgrades</white>:</gray>\n"
                                + "<gray>- <white>Cargo Pockets</white> (Shirt/Pants): 3 / 6 / 9 extra slots\n"
                                + "- <white>Kevlar Lining</white>: +0.5 to +1.5 Armor, bullet/blast & bleeding protection\n"
                                + "- <white>Running Soles</white> (Pants/Boots): +2% to +5% Walk Speed\n"
                                + "- <white>Padded Soles</white> (Pants/Boots): -10% to -25% Fall Damage & leg protection\n"
                                + "- <white>Thermal Lining</white>: -15% to -30% Fire & Freeze Damage\n"
                                + "- <white>Waterproof Lining</white>: +15% to +35% Swim Speed & Air\n"
                                + "- <white>Filtered Mask</white> (Hat): -25% to -65% airborne illness & spice fume risk</gray>\n\n"
                                + "<white>2. Pocket & Bag Rules</white>\n"
                                + "<gray>Open worn pockets and bags with <white>/swag pockets</white> (or <white>/swag bag</white>). Empty them before unequipping. Dying in a drop-items zone spills contents onto the ground.</gray>"),

                guidePage(player, "<yellow>5. Repairs", "<yellow>Condition & Repairs",
                        "<white>1. Condition Never Breaks Items</white>\n"
                                + "<gray>Custom clothes and bags never break or disappear. Combat, fall, and fire hits slowly lower clothing Condition (solid metal jewelry does not lose Condition).</gray>\n\n"
                                + "<white>2. Low Condition</white>\n"
                                + "<gray>Below <yellow>50%</yellow>, upgrade stats run at half strength. At <red>0%</red>, stats pause and pockets only let you take items out until repaired.</gray>\n\n"
                                + "<white>3. Repairing at a Loom</white>\n"
                                + "<gray>Open <white>Repair Clothes</white> at any Loom (<white>/swag repair</white>) with <white>2x String</white> and <white>1x Water Bottle</white> (returns your empty bottle) to restore 100%.</gray>"),

                guidePage(player, "<gold>6. Factories", "<gold>Factories & Shops",
                        "<white>1. Building a Factory</white>\n"
                                + "<gray>Place two Barrels on opposite sides of a Loom: <white>[Barrel] [Loom] [Barrel]</white>. Sneak + Right-Click the Loom and click <gold>Set Up Factory</gold> (costs <white>2x Advanced Spare Parts</white> from Minetorio).</gray>\n\n"
                                + "<white>2. Running Batches & Minetorio Power</white>\n"
                                + "<gray>Right-click the Factory Loom to pick Quality, Upgrades, Jewelry Material (8 / 16 / 32 max), and press Start. Placing an authorized <aqua>Minetorio Battery</aqua> next to the Loom runs the factory <white>1.5x faster</white> with <white>50% less Tune-Up wear</white>.</gray>\n\n"
                                + "<white>3. Maintenance & Retail Shops</white>\n"
                                + "<gray>Every 32 wear points, click <white>Tune Up</white> (<white>1x Advanced Spare Parts + 4x String</white>). Unlimited items stack cleanly in <gold>/corp</gold> ChestShops.</gray>"),

                guidePage(player, "<aqua>7. Closet & Shops", "<aqua>Closet, Inspect & Mannequins",
                        "<white>1. Wardrobe Closet (/swag closet)</white>\n"
                                + "<gray>Save up to 5 empty-pocketed outfits (clothes, jewelry, and bags) in your Closet. View them anywhere, and stand near a Loom outside combat to swap in one click.</gray>\n\n"
                                + "<white>2. Inspect Player Outfits (/swag inspect)</white>\n"
                                + "<gray>Look at any player and run <white>/swag inspect</white> to view their clothes, equipped jewelry & bag, set bonus, and jump straight to that brand in the Lookbook.</gray>\n\n"
                                + "<white>3. Storefront Mannequins (/swag mannequin)</white>\n"
                                + "<gray>Artists can look at an empty Armor Stand and run <white>/swag mannequin</white> to create a shop display (max 4 per chunk). Customers right-click it to preview the outfit on themselves.</gray>"),

                guidePage(player, "<light_purple>8. Jewelry & Bags", "<light_purple>Jewelry Materials, Melting & Bags",
                        "<white>1. 6 Jewelry Materials (8 to 1,728 Milestones)</white>\n"
                                + "<gray>Craft Eyewear, Neck, Wrist, and Rings from <white>Copper, Lapis, Gold, Emerald, Diamond</white> blocks, or <white>Azalite Ingots</white> across 7 strict milestones (<white>8, 16, 32, 64, 256, 576, 1,728</white>). Artists can add more ore step-by-step in <white>Add Upgrades</white>. Duplicate materials give <white>100% / 25% / 10%</white> stats, and wearing over 64 weight units slows walk speed (up to -18%).</gray>\n\n"
                                + "<white>2. Material Perks & 85% Melting (/swag melt)</white>\n"
                                + "<gray>- <white>Copper</white>: Factory speed, CityMines bonus ore & repair speed\n"
                                + "- <white>Lapis</white>: Gun recoil reduction, flash shield, steady timing & XP\n"
                                + "- <white>Gold</white>: Boosts worn clothing upgrades, lowers wear & PvP trophy chance\n"
                                + "- <white>Emerald</white>: +0.5 to +4.0 Luck & LiteFish sale bonus\n"
                                + "- <white>Diamond</white>: Armor Toughness, bullet/blast, bleed/crash & wear resist\n"
                                + "- <white>Azalite</white>: +0.25 to +2.0 Hearts, bullet/headshot resist, mine bonus & 0.6x light weight\n"
                                + "Use <white>/swag melt</white> at a Loom to melt unequipped jewelry for <white>85%</white> back (rounded down).</gray>\n\n"
                                + "<white>3. Primary Wedding Ring & Wearable Bags</white>\n"
                                + "<gray>You can protect <white>1 Primary Wedding Ring</white> on death in <white>/swag jewelry</white> while actively married (if you divorce, you keep the ring, but wedding protection ends). Wearable Bags add <white>6 / 9 / 18</white> slots in <white>/swag pockets</white>.</gray>")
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
                                "<gray>Pick a section below to see how clothing, jewelry, wearable bags, pockets, and factories work."), 260)))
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
