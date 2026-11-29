package com.cityswag.command;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.FactoryMachine;
import com.cityswag.studio.PaletteUtil;
import com.cityswag.studio.StudioSession;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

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
            if (sender instanceof Player player) {
                plugin.getMenuManager().openMainHub(player);
            } else {
                sendHelp(sender, label);
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> sendHelp(sender, label);
            case "guide" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                if (args.length >= 2) {
                    plugin.getGuideManager().openChapter(player, args[1]);
                } else {
                    plugin.getGuideManager().open(player);
                }
            }
            case "easel" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                if (!player.hasPermission("cityswag.draw")) return noPerm(player);
                player.getInventory().addItem(plugin.getItemFactory().createEaselItem());
                player.sendMessage(Component.text("Received a Design Easel. Place it on a wall to begin.", NamedTextColor.GREEN));
            }
            case "drafts", "blueprints", "bp" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                plugin.getMenuManager().openDraftsMenu(player);
            }
            case "lookbook", "catalog" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                plugin.getMenuManager().openLookbook(player, 0, true);
            }
            case "moderate", "mod" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                if (!player.hasPermission("cityswag.moderator") && !player.hasPermission("cityswag.admin")) return noPerm(player);
                plugin.getMenuManager().openModerationMenu(player, 0);
            }
            case "pockets", "pocket" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                plugin.getEffectManager().openCargoPockets(player);
            }
            case "preview" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                StudioSession session = plugin.getStudioManager().getSession(player.getUniqueId());
                if (session == null) {
                    player.sendMessage(Component.text("Open a draft on a Design Easel first.", NamedTextColor.YELLOW));
                    return true;
                }
                String url = plugin.getWebPreviewServer().createPreviewUrl(session.getDesign());
                if (url == null) {
                    player.sendMessage(Component.text("Web preview is disabled on this server.", NamedTextColor.RED));
                } else {
                    player.sendMessage(Component.text("Web 3D Preview: ", NamedTextColor.GRAY)
                            .append(Component.text(url, NamedTextColor.AQUA)
                                    .decorate(TextDecoration.UNDERLINED)
                                    .clickEvent(ClickEvent.openUrl(url))));
                }
            }
            case "colors" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                handleColors(player, label, args);
            }
            case "brand" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                handleBrand(player, label, args);
            }
            case "factory" -> {
                if (!(sender instanceof Player player)) return playersOnly(sender);
                handleFactory(player, label, args);
            }
            case "sync" -> {
                if (!sender.hasPermission("cityswag.admin")) return noPerm(sender);
                int exported = plugin.getNexoPackExporter().exportAllApproved();
                plugin.getNexoPackExporter().triggerSync();
                sender.sendMessage(Component.text("Exported " + exported + " approved designs and triggered Nexo pack sync.", NamedTextColor.GREEN));
            }
            case "revoke" -> {
                if (!sender.hasPermission("cityswag.admin")) return noPerm(sender);
                if (args.length < 2) {
                    sender.sendMessage(Component.text("Usage: /" + label + " revoke <design_id>", NamedTextColor.RED));
                    return true;
                }
                ClothingDesign design = plugin.getDatabaseManager().getDesign(args[1]);
                if (design == null) {
                    sender.sendMessage(Component.text("Design not found: " + args[1], NamedTextColor.RED));
                    return true;
                }
                design.setStatus(com.cityswag.model.DesignStatus.REVOKED);
                plugin.getDatabaseManager().saveDesign(design);
                plugin.getNexoPackExporter().deleteDesignAssets(design);
                plugin.getEffectManager().refreshAllOnline();
                sender.sendMessage(Component.text("Revoked '" + design.getName() + "' (" + design.getId() + ").", NamedTextColor.YELLOW));
            }
            case "reload" -> {
                if (!sender.hasPermission("cityswag.admin")) return noPerm(sender);
                plugin.reloadAllConfigs();
                sender.sendMessage(Component.text("Reloaded CitySwag configuration and infusions.", NamedTextColor.GREEN));
            }
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleColors(Player player, String label, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            Map<String, Integer> saved = plugin.getDatabaseManager().getSavedColors(player.getUniqueId());
            if (saved.isEmpty()) {
                player.sendMessage(Component.text("No saved colors. Use /" + label + " colors set #HEX <name>.", NamedTextColor.GRAY));
                return;
            }
            player.sendMessage(Component.text("Saved Brand Colors:", NamedTextColor.GOLD));
            saved.forEach((name, rgb) -> player.sendMessage(
                    Component.text(" · " + name + " (" + PaletteUtil.toHex(rgb) + ")", TextColor.color(rgb))));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("set") && args.length >= 4) {
            int max = plugin.getConfig().getInt("studio.max-saved-colors", 18);
            Map<String, Integer> cur = plugin.getDatabaseManager().getSavedColors(player.getUniqueId());
            String name = args[3].toLowerCase(Locale.ROOT);
            if (!cur.containsKey(name) && cur.size() >= max) {
                player.sendMessage(Component.text("Saved palette full (" + max + " colors max).", NamedTextColor.RED));
                return;
            }
            int rgb = PaletteUtil.parseHex(args[2]);
            if (rgb < 0) {
                player.sendMessage(Component.text("Invalid hex format. Example: /" + label + " colors set #FF55AA coral", NamedTextColor.RED));
                return;
            }
            plugin.getDatabaseManager().saveColorSwatch(player.getUniqueId(), name, rgb);
            player.sendMessage(Component.text("Saved color '" + name + "' as " + PaletteUtil.toHex(rgb) + ".", TextColor.color(rgb)));
        } else if (action.equals("remove") && args.length >= 3) {
            if (plugin.getDatabaseManager().removeColorSwatch(player.getUniqueId(), args[2])) {
                player.sendMessage(Component.text("Removed saved color '" + args[2] + "'.", NamedTextColor.YELLOW));
            } else {
                player.sendMessage(Component.text("No saved color named '" + args[2] + "'.", NamedTextColor.RED));
            }
        } else {
            player.sendMessage(Component.text("Usage: /" + label + " colors <set #HEX name | remove name | list>", NamedTextColor.GRAY));
        }
    }

    private void handleBrand(Player player, String label, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            Set<UUID> team = plugin.getDatabaseManager().getBrandTeam(player.getUniqueId());
            if (team.isEmpty()) {
                player.sendMessage(Component.text("No trusted brand members. Use /" + label + " brand trust <player>.", NamedTextColor.GRAY));
                return;
            }
            List<String> names = new ArrayList<>();
            for (UUID u : team) {
                OfflinePlayer op = Bukkit.getOfflinePlayer(u);
                names.add(op.getName() != null ? op.getName() : u.toString().substring(0, 8));
            }
            player.sendMessage(Component.text("Trusted Brand Team: " + String.join(", ", names), NamedTextColor.GOLD));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (action.equals("trust") && args.length >= 3) {
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                player.sendMessage(Component.text("That player must be online to add them.", NamedTextColor.RED));
                return;
            }
            if (target.getUniqueId().equals(player.getUniqueId())) {
                player.sendMessage(Component.text("You already own your designs.", NamedTextColor.GRAY));
                return;
            }
            plugin.getDatabaseManager().addBrandTrust(player.getUniqueId(), target.getUniqueId());
            player.sendMessage(Component.text("Added " + target.getName() + " to your brand team.", NamedTextColor.GREEN));
            target.sendMessage(Component.text(player.getName() + " granted you tailoring and factory access to their designs.", NamedTextColor.GREEN));
        } else if (action.equals("untrust") && args.length >= 3) {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[2]);
            if (plugin.getDatabaseManager().removeBrandTrust(player.getUniqueId(), target.getUniqueId())) {
                player.sendMessage(Component.text("Removed " + args[2] + " from your brand team.", NamedTextColor.YELLOW));
            } else {
                player.sendMessage(Component.text(args[2] + " was not on your brand team.", NamedTextColor.RED));
            }
        } else {
            player.sendMessage(Component.text("Usage: /" + label + " brand <trust|untrust|list> [player]", NamedTextColor.GRAY));
        }
    }

    private void handleFactory(Player player, String label, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Component.text("Usage: /" + label + " factory <add|remove|status>", NamedTextColor.GRAY));
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "add" -> {
                if (!player.hasPermission("cityswag.factory.create") && !player.hasPermission("cityswag.admin")) {
                    noPerm(player);
                    return;
                }
                Block target = player.getTargetBlockExact(6);
                String err = plugin.getFactoryManager().registerMachine(player, target);
                if (err != null) {
                    player.sendMessage(Component.text(err, NamedTextColor.RED));
                } else {
                    player.sendMessage(Component.text("Registered garment factory line. Right-click the Loom to calibrate.", NamedTextColor.GREEN));
                }
            }
            case "remove" -> {
                if (!player.hasPermission("cityswag.factory.create") && !player.hasPermission("cityswag.admin")) {
                    noPerm(player);
                    return;
                }
                Block target = player.getTargetBlockExact(6);
                String err = plugin.getFactoryManager().removeMachine(player, target);
                if (err != null) {
                    player.sendMessage(Component.text(err, NamedTextColor.RED));
                } else {
                    player.sendMessage(Component.text("Removed factory registration. Blocks and barrel items were kept.", NamedTextColor.YELLOW));
                }
            }
            case "status" -> {
                List<FactoryMachine> owned = plugin.getDatabaseManager().getAllFactories().stream()
                        .filter(m -> m.getOwnerUuid().equals(player.getUniqueId())
                                || plugin.getDatabaseManager().isBrandTrusted(m.getOwnerUuid(), player.getUniqueId())
                                || player.hasPermission("cityswag.admin"))
                        .toList();
                if (owned.isEmpty()) {
                    player.sendMessage(Component.text("No registered factory lines.", NamedTextColor.GRAY));
                    return;
                }
                player.sendMessage(Component.text("Factory Lines (" + owned.size() + "):", NamedTextColor.GOLD));
                for (FactoryMachine m : owned) {
                    String state = m.isProcessing() ? "Running" : ("Idle · " + m.getCalibratedBatchesRemaining() + " runs left");
                    player.sendMessage(Component.text(" · " + m.getKey() + " — " + state + " (" + m.getCalibrationScore() + "% cal)", NamedTextColor.GRAY));
                }
            }
            default -> player.sendMessage(Component.text("Usage: /" + label + " factory <add|remove|status>", NamedTextColor.GRAY));
        }
    }

    private boolean playersOnly(CommandSender sender) {
        sender.sendMessage(Component.text("This command can only be used in-game.", NamedTextColor.RED));
        return true;
    }

    private boolean noPerm(CommandSender sender) {
        sender.sendMessage(Component.text("You don't have permission to do that.", NamedTextColor.RED));
        return true;
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(Component.text("CitySwag Commands:", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("/" + label, NamedTextColor.AQUA).append(Component.text(" - Open main hub", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " guide", NamedTextColor.AQUA).append(Component.text(" - Open Clothing Handbook", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " easel", NamedTextColor.AQUA).append(Component.text(" - Receive a Design Easel", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " drafts", NamedTextColor.AQUA).append(Component.text(" - Manage saved drafts", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " lookbook", NamedTextColor.AQUA).append(Component.text(" - Browse and rate designs", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " pockets", NamedTextColor.AQUA).append(Component.text(" - Open Cargo Rigging pockets", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " colors <set|remove|list>", NamedTextColor.AQUA).append(Component.text(" - Manage saved #HEX palette", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " brand <trust|untrust|list>", NamedTextColor.AQUA).append(Component.text(" - Share designs with your team", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text("/" + label + " factory <add|remove|status>", NamedTextColor.AQUA).append(Component.text(" - Manage Barrel-Loom-Barrel lines", NamedTextColor.GRAY)));
        if (sender.hasPermission("cityswag.moderator") || sender.hasPermission("cityswag.admin")) {
            sender.sendMessage(Component.text("/" + label + " moderate", NamedTextColor.YELLOW).append(Component.text(" - Review pending submissions", NamedTextColor.GRAY)));
        }
        if (sender.hasPermission("cityswag.admin")) {
            sender.sendMessage(Component.text("/" + label + " sync | revoke <id> | reload", NamedTextColor.YELLOW).append(Component.text(" - Admin controls", NamedTextColor.GRAY)));
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("guide", "easel", "drafts", "lookbook", "pockets", "preview", "colors", "brand", "factory", "help"));
            if (sender.hasPermission("cityswag.moderator") || sender.hasPermission("cityswag.admin")) subs.add("moderate");
            if (sender.hasPermission("cityswag.admin")) subs.addAll(List.of("sync", "revoke", "reload"));
            return filterPrefix(subs, args[0]);
        }
        if (args.length == 2) {
            return switch (args[0].toLowerCase(Locale.ROOT)) {
                case "guide" -> filterPrefix(List.of("start", "studio", "moderation", "dyes", "tailoring", "infusions", "factory", "condition", "commands"), args[1]);
                case "colors" -> filterPrefix(List.of("set", "remove", "list"), args[1]);
                case "brand" -> filterPrefix(List.of("trust", "untrust", "list"), args[1]);
                case "factory" -> filterPrefix(List.of("add", "remove", "status"), args[1]);
                case "revoke" -> sender.hasPermission("cityswag.admin")
                        ? filterPrefix(plugin.getDatabaseManager().getAllDesigns().stream()
                        .filter(d -> !d.isRevoked()).map(ClothingDesign::getId).toList(), args[1])
                        : List.of();
                default -> List.of();
            };
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("brand")
                && (args[1].equalsIgnoreCase("trust") || args[1].equalsIgnoreCase("untrust"))) {
            return filterPrefix(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[2]);
        }
        return List.of();
    }

    private static List<String> filterPrefix(Collection<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String s : options) {
            if (s.toLowerCase(Locale.ROOT).startsWith(p)) out.add(s);
        }
        return out;
    }
}
