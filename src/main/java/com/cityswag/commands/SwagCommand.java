package com.cityswag.commands;

import com.cityswag.CitySwag;
import com.cityswag.designs.Garment;
import com.cityswag.factory.FactoryLine;
import com.cityswag.mannequin.Mannequin;
import com.cityswag.menus.SwagDialogs;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Command router and tab-completer for /swag (/cityswag).
 */
public class SwagCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBS = List.of(
            "menu", "guide", "sync", "jewelry", "melt", "bag", "drafts", "layers", "presets", "template", "paint",
            "make", "tailor", "upgrades", "pockets", "closet", "inspect",
            "repair", "factory", "mannequin", "lookbook", "designs", "staff", "reload"
    );

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p
                    && !p.hasPermission("cityswag.use")
                    && !p.hasPermission("cityswag.design")
                    && p.hasPermission("cityswag.command.guide")) {
                SwagDialogs.openGuide(p);
                return true;
            }
            boolean canDesign = sender.hasPermission("cityswag.design");
            boolean canStaff = sender.hasPermission("cityswag.command.staff");
            for (String line : Configuration.getConfig().getStringList("lang.help")) {
                if (!canStaff && line.contains("/swag staff")) continue;
                if (!canDesign && (line.contains("/swag drafts")
                        || line.contains("/swag tailor")
                        || line.contains("/swag factory")
                        || line.contains("/swag mannequin")
                        || line.contains("/swag make"))) {
                    continue;
                }
                sender.sendMessage(Text.mini(line));
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("cityswag.command.reload")) {
                    Text.send(sender, "no-permission");
                    return true;
                }
                CitySwag.getInstance().reload();
                CitySwag.getDesignManager().refreshUnsyncedBundle();
                Text.send(sender, "reloaded");
            }
            case "atelier", "menu" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                CitySwag.getMenuManager().openAtelier(player);
            }
            case "guide", "handbook" -> {
                Player player = requirePlayer(sender, "cityswag.command.guide");
                if (player == null) return true;
                SwagDialogs.openGuide(player);
            }
            case "sync", "textures", "loadpack" -> {
                if (!(sender instanceof Player player)) {
                    Text.send(sender, "player-only");
                    return true;
                }
                if (!player.hasPermission("cityswag.command.sync")
                        && !player.hasPermission("cityswag.use")
                        && !player.hasPermission("cityswag.design")) {
                    Text.send(player, "no-permission");
                    return true;
                }
                CitySwag.getDesignManager().checkNexoCompiledPackMtime();
                var temp = CitySwag.getTempPackServer();
                if (temp == null || !temp.isRunning()) {
                    Text.send(player, "sync-unavailable");
                    return true;
                }
                if (!temp.hasUnsyncedBundle()) {
                    Text.send(player, "sync-up-to-date");
                    return true;
                }
                if (temp.syncPlayerUnsyncedPack(player, true)) {
                    Text.send(player, "sync-loaded");
                } else {
                    Text.send(player, "sync-unavailable");
                }
            }
            case "drafts" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                CitySwag.getMenuManager().openDrafts(player);
            }
            case "layers" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                var session = CitySwag.getPaintManager().getSession(player.getUniqueId());
                if (session == null) {
                    Text.send(player, "not-painting");
                    return true;
                }
                CitySwag.getMenuManager().openOutfitLayers(player, session);
            }
            case "presets" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                CitySwag.getMenuManager().openPresets(player);
            }
            case "template", "paint" -> {
                Player player = requirePlayer(sender, "cityswag.command.template");
                if (player == null) return true;
                if (args.length < 2) {
                    CitySwag.getMenuManager().openPresets(player);
                    return true;
                }
                Garment garment = Garment.fromId(args[1]);
                if (garment == null) {
                    String types = Arrays.stream(Garment.values()).map(Garment::id).collect(Collectors.joining(", "));
                    Text.send(player, "unknown-type", "%types%", types);
                    return true;
                }
                CitySwag.getPaintManager().openOrStartByType(player, garment, true);
            }
            case "make", "publish" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                String initialName = args.length > 1
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim()
                        : null;
                if (initialName != null) {
                    int max = Configuration.getConfig().getInt("settings.max-name-length", 32);
                    if (initialName.length() > max) {
                        Text.send(player, "name-too-long", "%max%", String.valueOf(max));
                        return true;
                    }
                }
                CitySwag.getPaintManager().beginPublishFlow(player, initialName);
            }
            case "tailor" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null || !requireLoomIfNotAdmin(player)) return true;
                CitySwag.getMenuManager().openTailorCatalog(player, 0);
            }
            case "infuse", "retrofit", "upgrades", "upgrade" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null || !requireLoomIfNotAdmin(player)) return true;
                CitySwag.getMenuManager().openRetrofitPicker(player);
            }
            case "pockets", "pocket", "bag", "backpack" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                CitySwag.getTailorManager().openWornPockets(player);
            }
            case "jewelry", "accessories", "accessory", "acc" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                CitySwag.getMenuManager().openAccessories(player);
            }
            case "melt", "meltdown", "salvage" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null || !requireLoomIfNotAdmin(player)) return true;
                CitySwag.getMenuManager().openMeltPicker(player);
            }
            case "closet", "wardrobe" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                CitySwag.getMenuManager().openCloset(player);
            }
            case "inspect", "fit" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                handleInspectCommand(player, args);
            }
            case "steam", "repair" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null || !requireLoomIfNotAdmin(player)) return true;
                CitySwag.getMenuManager().openSteamRepair(player);
            }
            case "factory", "factories" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                handleFactoryCommand(player, args);
            }
            case "mannequin", "mannequins" -> {
                Player player = requirePlayer(sender, "cityswag.design");
                if (player == null) return true;
                handleMannequinCommand(player, args);
            }
            case "designs", "lookbook" -> {
                Player player = requireUseOrDesign(sender);
                if (player == null) return true;
                String filter = args.length >= 2
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim()
                        : null;
                CitySwag.getMenuManager().openLookbook(player, filter, false, 0);
            }
            case "staff" -> {
                Player player = requirePlayer(sender, "cityswag.command.staff");
                if (player == null) return true;
                String filter = args.length >= 2
                        ? String.join(" ", Arrays.copyOfRange(args, 1, args.length)).trim()
                        : null;
                CitySwag.getMenuManager().openStaff(player, filter, 0);
            }
            default -> Configuration.getConfig().getStringList("lang.help")
                    .forEach(line -> sender.sendMessage(Text.mini(line)));
        }
        return true;
    }

    private static void handleFactoryCommand(Player player, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
            CitySwag.getMenuManager().openFactoryList(player);
            return;
        }
        Block target = player.getTargetBlockExact(5);
        if (target == null || (target.getType() != Material.LOOM && target.getType() != Material.BARREL)) {
            target = CitySwag.getPaintManager().getNearbyRememberedLoom(player);
        }
        if (target != null) {
            FactoryLine existing = CitySwag.getFactoryManager().getFactoryAt(target);
            if (existing != null) {
                if (!CitySwag.getFactoryManager().canAccess(player, existing)) {
                    Text.send(player, "factory-protected", "%brand%", existing.getBrandName());
                    return;
                }
                CitySwag.getMenuManager().openFactory(player, existing);
                return;
            }
            if (target.getType() == Material.LOOM
                    && CitySwag.getFactoryManager().detectUnregisteredLayout(target) != null) {
                CitySwag.getPaintManager().setRememberedLoom(player, target);
                SwagDialogs.openFactorySetup(player, target);
                return;
            }
        }
        CitySwag.getMenuManager().openFactoryList(player);
    }

    private static void handleInspectCommand(Player viewer, String[] args) {
        if (args.length >= 2) {
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                target = Bukkit.getPlayer(args[1]);
            }
            if (target == null || !target.isOnline()) {
                Text.send(viewer, "inspect-not-found", "%player%", args[1]);
                return;
            }
            CitySwag.getMenuManager().openInspectFit(viewer, target);
            return;
        }
        Entity lookedAt = viewer.getTargetEntity(8);
        if (lookedAt instanceof Player targetPlayer) {
            CitySwag.getMenuManager().openInspectFit(viewer, targetPlayer);
        } else {
            CitySwag.getMenuManager().openInspectFit(viewer, viewer);
        }
    }

    private static void handleMannequinCommand(Player player, String[] args) {
        if (args.length >= 2 && args[1].equalsIgnoreCase("list")) {
            CitySwag.getMenuManager().openMannequinList(player);
            return;
        }
        ArmorStand stand = CitySwag.getMannequinManager().findTargetArmorStand(player);
        if (stand != null) {
            Mannequin existing = CitySwag.getMannequinManager().getMannequin(stand.getUniqueId());
            if (existing != null) {
                if (CitySwag.getMannequinManager().canManage(player, existing)) {
                    CitySwag.getMenuManager().openMannequinEditor(player, existing);
                } else {
                    CitySwag.getMenuManager().openMannequinShowcase(player, existing);
                }
            } else {
                SwagDialogs.openMannequinSetup(player, stand);
            }
            return;
        }
        CitySwag.getMenuManager().openMannequinList(player);
    }

    private static boolean requireLoomIfNotAdmin(Player player) {
        if (player.hasPermission("cityswag.command.template")) return true;
        if (CitySwag.getPaintManager().getNearbyRememberedLoom(player) == null) {
            Text.send(player, "loom-required");
            return false;
        }
        return true;
    }

    private static Player requireUseOrDesign(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            Text.send(sender, "player-only");
            return null;
        }
        if (!player.hasPermission("cityswag.use") && !player.hasPermission("cityswag.design")) {
            Text.send(sender, "no-permission");
            return null;
        }
        return player;
    }

    private static Player requirePlayer(CommandSender sender, String permission) {
        if (!(sender instanceof Player player)) {
            Text.send(sender, "player-only");
            return null;
        }
        if (permission != null && !player.hasPermission(permission)) {
            Text.send(sender, "no-permission");
            return null;
        }
        return player;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return SUBS.stream()
                    .filter(s -> s.startsWith(prefix))
                    .filter(s -> hasSubPermission(sender, s))
                    .toList();
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if ((sub.equals("template") || sub.equals("paint")) && sender.hasPermission("cityswag.command.template")) {
                return Arrays.stream(Garment.values()).map(Garment::id)
                        .filter(id -> id.startsWith(prefix)).toList();
            }
            if ((sub.equals("factory") || sub.equals("mannequin")) && sender.hasPermission("cityswag.design")) {
                return List.of("list").stream().filter(s -> s.startsWith(prefix)).toList();
            }
            if (sub.equals("designs") || sub.equals("lookbook") || sub.equals("inspect") || sub.equals("fit")
                    || (sub.equals("staff") && sender.hasPermission("cityswag.command.staff"))) {
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
            }
        }
        return List.of();
    }

    private static boolean hasSubPermission(CommandSender sender, String sub) {
        return switch (sub) {
            case "guide", "handbook" -> sender.hasPermission("cityswag.command.guide");
            case "sync", "textures", "loadpack" ->
                    sender.hasPermission("cityswag.command.sync")
                            || sender.hasPermission("cityswag.use")
                            || sender.hasPermission("cityswag.design");
            case "template", "paint" -> sender.hasPermission("cityswag.command.template");
            case "staff" -> sender.hasPermission("cityswag.command.staff");
            case "reload" -> sender.hasPermission("cityswag.command.reload");
            case "atelier", "menu", "jewelry", "accessories", "accessory", "acc",
                 "melt", "meltdown", "salvage",
                 "bag", "backpack", "pockets", "closet", "wardrobe", "inspect", "fit",
                 "steam", "repair", "lookbook", "designs" ->
                    sender.hasPermission("cityswag.use") || sender.hasPermission("cityswag.design");
            default -> sender.hasPermission("cityswag.design");
        };
    }
}
