package com.cityswag.menus;

import com.cityswag.CitySwag;
import com.cityswag.designs.Draft;
import com.cityswag.designs.PublishForm;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.painting.PaintSession;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Native Paper 26.2+ Minecraft Dialog forms replacing all legacy chat text prompts.
 * Immune to chat plugins (RoseChat / FreedomChat / CommandPrompter) and always navigates cleanly.
 */
public final class SwagDialogs {

    private static final ClickCallback.Options ONE_SHOT = ClickCallback.Options.builder()
            .uses(1)
            .lifetime(Duration.ofMinutes(15))
            .build();

    private SwagDialogs() {}

    /** Opens a dialog cleanly on the next server tick after closing any open Chest GUI. */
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

    // ---- 1. Studio #HEX Custom Brush Color Dialog ----

    public static void openHexColor(Player player, PaintSession session, String initialInput, String errorNotice) {
        session.setDialogOpen(true);
        String currentHex = Text.toHex(session.getBrush().getColor());
        String prefill = clamp((initialInput == null || initialInput.isBlank()) ? currentHex : initialInput, 7);

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 240));
        }
        bodies.add(DialogBody.plainMessage(Text.mini(
                "<gray>Active color: <color:" + currentHex.toLowerCase() + ">■</color> <white>" + currentHex
                        + "</white>\n<gray>Enter any 6-digit RGB hex value (e.g. <white>#E63946</white>)."), 240));

        List<DialogInput> inputs = List.of(
                DialogInput.text("hex_color", Text.mini("<white>Hex Color (#RRGGBB)"))
                        .width(200)
                        .maxLength(7)
                        .initial(prefill)
                        .build()
        );

        ActionButton apply = actionBtn("<green>Apply Color", "<gray>Select this custom brush color", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("hex_color");
            Integer argb = Text.parseHexArgb(raw == null ? "" : raw.trim());
            if (argb == null) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
                openHexColor(player, session, raw, "Invalid hex color. Use 6 hex digits like #E63946.");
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

        ActionButton back = actionBtn("<gray>← Back to Studio", "<gray>Return to your 3-map canvas", 120, (view, aud) -> {
            session.setDialogOpen(false);
            if (player.isOnline()) {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            }
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold><bold>Custom Brush Color"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(apply, back)));

        present(player, dialog);
    }

    // ---- 2. Edit Saved Draft (Name + Outfit Collection in One Dialog) ----

    public static void openEditDraft(Player player, Draft draft, String errorNotice) {
        int maxName = Configuration.getConfig().getInt("settings.max-name-length", 32);
        int covPct = (int) Math.round(draft.getPainting().uvCoverage() * 100);

        ItemStack previewIcon = SwagGui.leatherItem(
                draft.getGarment().leatherMaterial,
                draft.getPainting().dominantRgb(),
                "<white><bold>" + Text.escape(draft.getName())
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 240));
        }
        bodies.add(DialogBody.item(previewIcon)
                .description(DialogBody.plainMessage(Text.mini(
                        "<gray>Slot: <white>" + draft.getGarment().title()
                                + " <dark_gray>(" + covPct + "% painted)"), 200))
                .showTooltip(false)
                .build());

        List<DialogInput> inputs = List.of(
                DialogInput.text("draft_name", Text.mini("<white>Draft Name"))
                        .width(220)
                        .maxLength(maxName)
                        .initial(clamp(draft.getName(), maxName))
                        .build(),
                DialogInput.text("collection", Text.mini("<aqua>Outfit Collection <gray>(groups 4-piece sets)"))
                        .width(220)
                        .maxLength(24)
                        .initial(clamp(draft.getCollection(), 24))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save Draft", "<gray>Save name & collection", 125, (view, aud) -> {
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
                openEditDraft(player, live, "Draft name must be 1–" + maxName + " characters.");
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

        ActionButton back = actionBtn("<yellow>← Back to Drafts", "<gray>Discard changes and return", 125, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua><bold>Edit Clothing Draft"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    // ---- 3. Confirm Draft Deletion Dialog ----

    public static void openConfirmDeleteDraft(Player player, Draft draft) {
        ItemStack icon = SwagGui.leatherItem(
                draft.getGarment().leatherMaterial,
                draft.getPainting().dominantRgb(),
                "<white><bold>" + Text.escape(draft.getName())
        );

        List<DialogBody> bodies = List.of(
                DialogBody.item(icon)
                        .description(DialogBody.plainMessage(Text.mini(
                                "<white><bold>" + Text.escape(draft.getName()) + "</bold>\n<gray>"
                                        + draft.getGarment().title() + " · " + Text.escape(draft.getCollection())), 200))
                        .showTooltip(false)
                        .build(),
                DialogBody.plainMessage(Text.mini("<red>Delete this draft permanently? This cannot be undone."), 240)
        );

        ActionButton confirm = actionBtn("<red>Delete Draft", "<red>Permanently delete this draft", 125, (view, aud) -> {
            if (!player.isOnline()) return;
            CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), draft.getId());
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.8f);
            Text.send(player, "draft-deleted", "%name%", draft.getName());
            CitySwag.getMenuManager().openDrafts(player);
        });

        ActionButton back = actionBtn("<yellow>← Keep Draft", "<gray>Return to My Drafts", 125, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openDrafts(player);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<red><bold>Delete Clothing Draft?"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build())
                .type(DialogType.confirmation(confirm, back)));

        present(player, dialog);
    }

    // ---- 4. Publish Blueprint Details Dialog (Name, Brand, Collection, Edition Cap) ----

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
                Text.mini("<white>Independent <gray>(Personal Designer)"),
                activeCorpId == 0L
        ));
        for (CityCorpHook.CorpSummary corp : corps) {
            brandOptions.add(SingleOptionDialogInput.OptionEntry.create(
                    String.valueOf(corp.id()),
                    Text.mini("<gold>" + Text.escape(corp.name()) + " <dark_gray>(Corp #" + corp.id() + ")"),
                    activeCorpId == corp.id()
            ));
        }

        ItemStack icon = SwagGui.leatherItem(
                form.getDraft().getGarment().leatherMaterial,
                form.getDraft().getPainting().dominantRgb(),
                "<white><bold>" + Text.escape(form.getName())
        );

        List<DialogBody> bodies = new ArrayList<>();
        if (errorNotice != null) {
            bodies.add(DialogBody.plainMessage(Text.mini("<red>" + Text.escape(errorNotice)), 250));
        }
        bodies.add(DialogBody.item(icon)
                .description(DialogBody.plainMessage(Text.mini(
                        "<gray>Garment: <white>" + form.getDraft().getGarment().title()
                                + " <dark_gray>· <gray>Coverage: <white>" + covPct + "%"), 210))
                .showTooltip(false)
                .build());

        List<DialogInput> inputs = List.of(
                DialogInput.text("design_name", Text.mini("<white>Garment Name"))
                        .width(240)
                        .maxLength(maxName)
                        .initial(clamp(form.getName(), maxName))
                        .build(),
                DialogInput.singleOption("brand", Text.mini("<gold>Brand"), brandOptions)
                        .width(240)
                        .build(),
                DialogInput.text("collection", Text.mini("<aqua>Collection / Season"))
                        .width(240)
                        .maxLength(24)
                        .initial(clamp(form.getCollection(), 24))
                        .build(),
                DialogInput.text("max_editions", Text.mini("<light_purple>Edition Cap <gray>(0 = Unlimited, 1–" + maxCap + " = Limited)"))
                        .width(240)
                        .maxLength(6)
                        .initial(String.valueOf(Math.max(0, form.getMaxEditions())))
                        .build()
        );

        ActionButton save = actionBtn("<green>Save Details", "<gray>Apply changes and return to Publish menu", 130, (view, aud) -> {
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
                        "Garment name must be 1–" + maxName + " characters.");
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
                        "Edition cap must be a whole number from 0 (Unlimited) to " + maxCap + ".");
                return;
            }
            form.setMaxEditions(parsedEditions);

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
            CitySwag.getMenuManager().openPublish(player, form, onBack, backLabel);
        });

        ActionButton back = actionBtn("<yellow>← Back", "<gray>Return to Publish menu", 130, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openPublish(player, form, onBack, backLabel);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold><bold>Edit Blueprint Details"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(save, back)));

        present(player, dialog);
    }

    // ---- 5. Lookbook Search / Filter Dialog ----

    public static void openLookbookSearch(Player player, String currentFilter, boolean sortByVotes, int currentPage) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Search by <white>Brand</white>, <white>Designer</white>, <white>Collection</white>, or <white>Garment Name</white>.\n"
                                + "<dark_gray>Leave blank to show all published designs."), 240)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.text("search_query", Text.mini("<white>Search Lookbook"))
                        .width(230)
                        .maxLength(32)
                        .initial(clamp(currentFilter == null ? "" : currentFilter, 32))
                        .build()
        );

        ActionButton search = actionBtn("<aqua>Search", "<gray>Filter Lookbook results", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("search_query");
            String nextFilter = (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("all")) ? null : raw.trim();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            CitySwag.getMenuManager().openLookbook(player, nextFilter, sortByVotes, 0);
        });

        ActionButton back = actionBtn("<yellow>← Back to Lookbook", "<gray>Return without changing filter", 140, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openLookbook(player, currentFilter, sortByVotes, currentPage);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<aqua><bold>Search Public Lookbook"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(search, back)));

        present(player, dialog);
    }

    // ---- 6. Staff Moderation Search / Filter Dialog ----

    public static void openStaffSearch(Player player, String currentFilter, int currentPage) {
        List<DialogBody> bodies = List.of(
                DialogBody.plainMessage(Text.mini(
                        "<gray>Filter by <white>Designer</white>, <white>Brand</white>, <white>Name</white>, or <white>Design ID</white>.\n"
                                + "<dark_gray>Leave blank to show all active designs."), 240)
        );

        List<DialogInput> inputs = List.of(
                DialogInput.text("search_query", Text.mini("<white>Search Filter"))
                        .width(230)
                        .maxLength(32)
                        .initial(clamp(currentFilter == null ? "" : currentFilter, 32))
                        .build()
        );

        ActionButton search = actionBtn("<gold>Apply Filter", "<gray>Filter moderation list", 120, (view, aud) -> {
            if (!player.isOnline()) return;
            String raw = view.getText("search_query");
            String nextFilter = (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("all")) ? null : raw.trim();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            CitySwag.getMenuManager().openStaff(player, nextFilter, 0);
        });

        ActionButton back = actionBtn("<yellow>← Back to Staff Menu", "<gray>Return without changing filter", 145, (view, aud) -> {
            if (!player.isOnline()) return;
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            CitySwag.getMenuManager().openStaff(player, currentFilter, currentPage);
        });

        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Text.mini("<gold><bold>Filter Staff Moderation"))
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .inputs(inputs)
                        .build())
                .type(DialogType.confirmation(search, back)));

        present(player, dialog);
    }
}
