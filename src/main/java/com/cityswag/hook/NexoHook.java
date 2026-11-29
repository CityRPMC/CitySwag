package com.cityswag.hook;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Reflective Nexo item hook compatible across Nexo builds without hard compile-time coupling.
 */
public final class NexoHook {
    private final JavaPlugin owner;
    private final Method idFromItem;
    private final Method itemFromId;

    public NexoHook(JavaPlugin owner) {
        this.owner = owner;
        Method foundId = null;
        Method foundBuild = null;
        Plugin nexo = Bukkit.getPluginManager() != null ? Bukkit.getPluginManager().getPlugin("Nexo") : null;
        if (nexo != null && nexo.isEnabled()) {
            try {
                Class<?> api = Class.forName("com.nexomc.nexo.api.NexoItems", true, nexo.getClass().getClassLoader());
                foundId = api.getMethod("idFromItem", ItemStack.class);
                foundBuild = api.getMethod("itemFromId", String.class);
                owner.getLogger().info("Hooked into Nexo item registry.");
            } catch (ReflectiveOperationException e) {
                owner.getLogger().warning("Nexo detected, but NexoItems API signature changed: " + e.getMessage());
            }
        }
        this.idFromItem = foundId;
        this.itemFromId = foundBuild;
    }

    public boolean isAvailable() {
        return idFromItem != null && itemFromId != null;
    }

    public String idFromItem(ItemStack item) {
        if (!isAvailable() || item == null || item.getType().isAir()) return null;
        try {
            Object res = idFromItem.invoke(null, item);
            return res instanceof String s ? normalize(s) : null;
        } catch (IllegalAccessException | InvocationTargetException e) {
            return null;
        }
    }

    public ItemStack build(String id, int amount) {
        if (!isAvailable() || id == null || id.isBlank()) return null;
        try {
            Object builder = itemFromId.invoke(null, normalize(id));
            if (builder == null) return null;
            Method buildMethod = builder.getClass().getMethod("build");
            Object result = buildMethod.invoke(builder);
            if (!(result instanceof ItemStack stack)) return null;
            stack.setAmount(Math.max(1, Math.min(amount, stack.getMaxStackSize())));
            return stack;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public boolean exists(String id) {
        return build(id, 1) != null;
    }

    public String resolveDisplayName(String nexoId, Material fallback) {
        ItemStack sample = build(nexoId, 1);
        if (sample != null) {
            Component itemName = sample.getData(DataComponentTypes.ITEM_NAME);
            if (itemName != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(itemName).trim();
                if (!plain.isEmpty()) return plain;
            }
            if (sample.hasItemMeta() && sample.getItemMeta().displayName() != null) {
                String plain = PlainTextComponentSerializer.plainText().serialize(sample.getItemMeta().displayName()).trim();
                if (!plain.isEmpty()) return plain;
            }
            return formatId(nexoId);
        }
        return fallback != null ? formatMaterial(fallback) : formatId(nexoId);
    }

    public static String formatMaterial(Material mat) {
        return formatId(mat.name());
    }

    public static String formatId(String raw) {
        if (raw == null || raw.isBlank()) return "Unknown";
        String[] parts = raw.toLowerCase(Locale.ROOT).replace('-', '_').split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    public static String normalize(String id) {
        if (id == null) return "";
        String norm = id.trim().toLowerCase(Locale.ROOT);
        return norm.startsWith("nexo:") ? norm.substring(5) : norm;
    }
}
