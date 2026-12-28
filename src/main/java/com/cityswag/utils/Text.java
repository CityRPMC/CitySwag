package com.cityswag.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;

import java.util.List;

public final class Text {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private Text() {}

    public static Component mini(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        return MINI.deserialize(raw).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String escape(String plain) {
        return plain == null ? "" : MINI.escapeTags(plain);
    }

    public static void send(CommandSender sender, String langKey, String... replacements) {
        String template = Configuration.getConfig().getString("lang." + langKey, "");
        if (template.isBlank()) {
            return;
        }
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            template = template.replace(replacements[i], escape(replacements[i + 1]));
        }
        sender.sendMessage(mini(template));
    }

    public static List<Component> miniList(List<String> lines, String... replacements) {
        return lines.stream().map(line -> {
            String out = line;
            for (int i = 0; i + 1 < replacements.length; i += 2) {
                out = out.replace(replacements[i], escape(replacements[i + 1]));
            }
            return mini(out);
        }).toList();
    }

    public static String toHex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    /** Parses #RRGGBB or RRGGBB into 0xFFRRGGBB, or returns null if invalid. */
    public static Integer parseHexArgb(String input) {
        if (input == null) return null;
        String clean = input.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        if (clean.length() != 6) return null;
        try {
            return 0xFF000000 | Integer.parseInt(clean, 16);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
