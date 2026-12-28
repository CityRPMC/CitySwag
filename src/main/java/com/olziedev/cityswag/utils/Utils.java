package com.olziedev.cityswag.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

public class Utils {

    public static Component mini(String text) {
        return MiniMessage.miniMessage().deserialize(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    /** Sends lang.key. Replacements come in pairs and are escaped, so player text can't add formatting. */
    public static void send(CommandSender sender, String key, String... replacements) {
        String message = Configuration.getConfig().getString("lang." + key, "");
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            message = message.replace(replacements[i], MiniMessage.miniMessage().escapeTags(replacements[i + 1]));
        }
        if (!message.isBlank()) sender.sendMessage(mini(message));
    }

    public static String color(String text) {
        return text == null ? "" : ChatColor.translateAlternateColorCodes('&', text);
    }
}
