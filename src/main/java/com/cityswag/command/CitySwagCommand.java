package com.cityswag.command;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.studio.StudioSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Main /cityswag command (aliases: /swag, /clothes).
 */
public class CitySwagCommand implements CommandExecutor, TabCompleter {
    private final CitySwagPlugin plugin;

    public CitySwagCommand(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "easel" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only players can receive a Design Easel.", NamedTextColor.RED));
                    return true;
                }
                if (!player.hasPermission("cityswag.designer")) {
                    player.sendMessage(Component.text("You don't have permission (cityswag.designer).", NamedTextColor.RED));
                    return true;
                }
                player.getInventory().addItem(plugin.getItemFactory().createEaselItem());
                player.sendMessage(Component.text("Gave you a CitySwag Design Easel! Place it on a wall to start designing.", NamedTextColor.GREEN));
            }
            case "blueprints", "bp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only players can open the Blueprints GUI.", NamedTextColor.RED));
                    return true;
                }
                if (!player.hasPermission("cityswag.designer")) {
                    player.sendMessage(Component.text("You don't have permission (cityswag.designer).", NamedTextColor.RED));
                    return true;
                }
                plugin.getMenuManager().openBlueprintsMenu(player);
            }
            case "preview" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Only players can open a live draft preview.", NamedTextColor.RED));
                    return true;
                }
                StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
                if (session == null) {
                    player.sendMessage(Component.text("You must be in an active easel session to generate a live draft preview.", NamedTextColor.YELLOW));
                    return true;
                }
                String url = plugin.getWebPreviewServer().createPreviewUrl(session.getDesign());
                if (url == null) {
                    player.sendMessage(Component.text("Web Preview Server is disabled in config.yml.", NamedTextColor.RED));
                } else {
                    player.sendMessage(Component.text("Live 3D Web Preview: ", NamedTextColor.GREEN)
                            .append(Component.text(url, NamedTextColor.AQUA)
                                    .decorate(TextDecoration.UNDERLINED)
                                    .clickEvent(ClickEvent.openUrl(url))));
                }
            }
            case "sync" -> {
                if (!sender.hasPermission("cityswag.admin")) {
                    sender.sendMessage(Component.text("You don't have permission (cityswag.admin).", NamedTextColor.RED));
                    return true;
                }
                int exported = plugin.getNexoPackExporter().exportAllPublished();
                plugin.getNexoPackExporter().triggerSync();
                sender.sendMessage(Component.text("Exported " + exported + " published designs and triggered Nexo pack sync!", NamedTextColor.GREEN));
            }
            case "revoke" -> {
                if (!sender.hasPermission("cityswag.admin")) {
                    sender.sendMessage(Component.text("You don't have permission (cityswag.admin).", NamedTextColor.RED));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(Component.text("Usage: /" + label + " revoke <design_id>", NamedTextColor.RED));
                    return true;
                }
                ClothingDesign design = plugin.getDatabaseManager().getDesign(args[1]);
                if (design == null) {
                    sender.sendMessage(Component.text("Design not found: " + args[1], NamedTextColor.RED));
                    return true;
                }
                design.setRevoked(true);
                plugin.getDatabaseManager().saveDesign(design);
                plugin.getNexoPackExporter().deleteDesignAssets(design);
                sender.sendMessage(Component.text("Revoked design '" + design.getName() + "' (" + design.getId() + ") and removed its Nexo pack assets.", NamedTextColor.YELLOW));
            }
            case "reload" -> {
                if (!sender.hasPermission("cityswag.admin")) {
                    sender.sendMessage(Component.text("You don't have permission (cityswag.admin).", NamedTextColor.RED));
                    return true;
                }
                plugin.reloadConfig();
                sender.sendMessage(Component.text("CitySwag configuration reloaded.", NamedTextColor.GREEN));
            }
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(Component.text("=== CitySwag Commands ===", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("/" + label + " easel", NamedTextColor.AQUA)
                .append(Component.text(" — Get a placeable Design Easel", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " blueprints", NamedTextColor.AQUA)
                .append(Component.text(" — Open your saved blueprints & sew copies", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " preview", NamedTextColor.AQUA)
                .append(Component.text(" — Get a live Web 3D Preview link for your active draft", NamedTextColor.GRAY)));
        if (sender.hasPermission("cityswag.admin")) {
            sender.sendMessage(Component.text("/" + label + " sync", NamedTextColor.YELLOW)
                    .append(Component.text(" — Export & trigger Nexo pack reload", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text("/" + label + " revoke <id>", NamedTextColor.YELLOW)
                    .append(Component.text(" — Revoke a design and remove its assets", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text("/" + label + " reload", NamedTextColor.YELLOW)
                    .append(Component.text(" — Reload config.yml", NamedTextColor.GRAY)));
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("easel", "blueprints", "preview"));
            if (sender.hasPermission("cityswag.admin")) {
                subs.addAll(List.of("sync", "revoke", "reload"));
            }
            String prefix = args[0].toLowerCase();
            for (String s : subs) {
                if (s.startsWith(prefix)) out.add(s);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("revoke") && sender.hasPermission("cityswag.admin")) {
            String prefix = args[1].toLowerCase();
            for (ClothingDesign d : plugin.getDatabaseManager().getAllDesigns()) {
                if (!d.isRevoked() && d.getId().toLowerCase().startsWith(prefix)) {
                    out.add(d.getId());
                }
            }
        }
        return out;
    }
}
