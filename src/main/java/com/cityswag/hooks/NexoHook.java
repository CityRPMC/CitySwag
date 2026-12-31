package com.cityswag.hooks;

import com.cityswag.CitySwag;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Compile-decoupled bridge to Nexo + hybrid Vanilla/Nexo IngredientSpec matcher and consumer.
 * Guarantees vanilla material matching never accidentally consumes custom Nexo items (e.g. banknotes)
 * or CitySwag garments/patterns.
 */
public final class NexoHook {

    private static final NamespacedKey NEXO_ID_KEY = new NamespacedKey("nexo", "id");

    private NexoHook() {}

    public static boolean isAvailable() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("Nexo");
        return plugin != null && plugin.isEnabled();
    }

    /** Returns the Nexo custom item ID if {@code stack} is a Nexo item, or null if vanilla. */
    public static String getNexoId(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) return null;
        if (stack.hasItemMeta()) {
            String pdcId = stack.getItemMeta().getPersistentDataContainer().get(NEXO_ID_KEY, PersistentDataType.STRING);
            if (pdcId != null && !pdcId.isBlank()) return pdcId;
        }
        if (!isAvailable()) return null;
        try {
            Class<?> api = Class.forName("com.nexomc.nexo.api.NexoItems");
            Method m = api.getMethod("idFromItem", ItemStack.class);
            Object res = m.invoke(null, stack);
            return res instanceof String s && !s.isBlank() ? s : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Builds a 1x Nexo ItemStack by ID, or returns null if Nexo is absent / ID unknown. */
    public static ItemStack buildNexoItem(String nexoId) {
        if (!isAvailable() || nexoId == null || nexoId.isBlank()) return null;
        try {
            Class<?> api = Class.forName("com.nexomc.nexo.api.NexoItems");
            Object builder = api.getMethod("itemFromId", String.class).invoke(null, nexoId);
            if (builder == null) return null;
            Object built = builder.getClass().getMethod("build").invoke(builder);
            return built instanceof ItemStack stack ? stack.clone() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isCitySwagItem(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        CitySwag plugin = CitySwag.getInstance();
        if (plugin == null) return false;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        return pdc.has(new NamespacedKey(plugin, "design_id"), PersistentDataType.STRING)
                || pdc.has(new NamespacedKey(plugin, "pattern_design_id"), PersistentDataType.STRING);
    }

    /**
     * Represents a single required ingredient: either {@code vanillaMaterial} (when {@code nexoId == null})
     * or {@code nexo:<nexoId>}, with a positive {@code amount}.
     */
    public record IngredientSpec(Material vanillaMaterial, String nexoId, int amount) {

        /**
         * Parses specs like:
         * - "LEATHER" (amount 1)
         * - "RABBIT_HIDE:4" (amount 4)
         * - "nexo:cotton_bolt" (amount 1)
         * - "nexo:kevlar_sheet:2" (amount 2)
         */
        public static IngredientSpec parse(String raw, int defaultAmount) {
            if (raw == null || raw.isBlank()) return null;
            String trimmed = raw.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("nexo:")) {
                String rest = trimmed.substring(5);
                int colon = rest.lastIndexOf(':');
                String id = rest;
                int amt = defaultAmount;
                if (colon > 0) {
                    try {
                        amt = Integer.parseInt(rest.substring(colon + 1).trim());
                        id = rest.substring(0, colon).trim();
                    } catch (NumberFormatException ignored) {}
                }
                return id.isEmpty() ? null : new IngredientSpec(null, id, Math.max(1, amt));
            }

            int colon = trimmed.indexOf(':');
            String matName = colon > 0 ? trimmed.substring(0, colon).trim() : trimmed;
            int amt = defaultAmount;
            if (colon > 0) {
                try {
                    amt = Integer.parseInt(trimmed.substring(colon + 1).trim());
                } catch (NumberFormatException ignored) {}
            }
            Material mat = Material.matchMaterial(matName.toUpperCase(Locale.ROOT));
            return mat == null ? null : new IngredientSpec(mat, null, Math.max(1, amt));
        }

        public IngredientSpec withAmount(int newAmount) {
            return new IngredientSpec(vanillaMaterial, nexoId, Math.max(1, newAmount));
        }

        public boolean matches(ItemStack stack) {
            if (stack == null || stack.getType().isAir() || isCitySwagItem(stack)) return false;
            String stackNexo = getNexoId(stack);
            if (nexoId != null) {
                return nexoId.equalsIgnoreCase(stackNexo);
            }
            // Vanilla ingredient: must match Bukkit Material AND not be a custom Nexo item
            if (stackNexo != null) return false;
            return stack.getType() == vanillaMaterial;
        }

        public String displayName() {
            if (nexoId != null) {
                ItemStack sample = buildNexoItem(nexoId);
                if (sample != null && sample.hasItemMeta()) {
                    ItemMeta meta = sample.getItemMeta();
                    if (meta.hasItemName()) {
                        return PlainTextComponentSerializer.plainText().serialize(meta.itemName());
                    }
                    if (meta.hasDisplayName() && meta.displayName() != null) {
                        return PlainTextComponentSerializer.plainText().serialize(meta.displayName());
                    }
                }
                return prettyId(nexoId);
            }
            if (vanillaMaterial == Material.POTION) return "Water Bottle";
            return prettyId(vanillaMaterial.name());
        }

        public Material iconMaterial() {
            if (nexoId != null) {
                ItemStack sample = buildNexoItem(nexoId);
                if (sample != null && !sample.getType().isAir()) return sample.getType();
                return Material.PAPER;
            }
            return vanillaMaterial;
        }

        private static String prettyId(String raw) {
            String[] parts = raw.toLowerCase(Locale.ROOT).replace('-', '_').split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }

    public static List<IngredientSpec> parseList(List<String> rawList) {
        if (rawList == null || rawList.isEmpty()) return List.of();
        List<IngredientSpec> out = new ArrayList<>();
        for (String line : rawList) {
            IngredientSpec spec = IngredientSpec.parse(line, 1);
            if (spec != null) out.add(spec);
        }
        return out;
    }

    /** Counts how many matching items exist in {@code player}'s main storage contents (slots 0..35). */
    public static int countInStorage(Player player, IngredientSpec spec) {
        if (spec == null) return 0;
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (spec.matches(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    /** Returns missing summary strings (e.g. "3x Leather", "2x Red Dye") or empty list if all satisfied. */
    public static List<String> findMissing(Player player, List<IngredientSpec> required) {
        List<IngredientSpec> merged = mergeSpecs(required);
        List<String> missing = new ArrayList<>();
        for (IngredientSpec spec : merged) {
            int have = countInStorage(player, spec);
            if (have < spec.amount()) {
                missing.add((spec.amount() - have) + "x " + spec.displayName());
            }
        }
        return missing;
    }

    /**
     * Atomically verifies and consumes {@code required} from {@code player}'s storage slots.
     * Any consumed {@link Material#POTION} returns an empty {@link Material#GLASS_BOTTLE}.
     */
    public static boolean consume(Player player, List<IngredientSpec> required) {
        List<IngredientSpec> merged = mergeSpecs(required);
        for (IngredientSpec spec : merged) {
            if (countInStorage(player, spec) < spec.amount()) {
                return false;
            }
        }
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int bottlesToReturn = 0;

        for (IngredientSpec spec : merged) {
            int remaining = spec.amount();
            for (int i = 0; i < contents.length && remaining > 0; i++) {
                ItemStack stack = contents[i];
                if (!spec.matches(stack)) continue;
                int take = Math.min(remaining, stack.getAmount());
                if (spec.nexoId() == null && spec.vanillaMaterial() == Material.POTION) {
                    bottlesToReturn += take;
                }
                remaining -= take;
                if (stack.getAmount() <= take) {
                    contents[i] = null;
                } else {
                    stack.setAmount(stack.getAmount() - take);
                }
            }
        }
        inv.setStorageContents(contents);

        if (bottlesToReturn > 0) {
            inv.addItem(new ItemStack(Material.GLASS_BOTTLE, bottlesToReturn)).values()
                    .forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
        return true;
    }

    /** Combines duplicate specs of the exact same item so count checks can never double-spend one stack. */
    public static List<IngredientSpec> mergeSpecs(List<IngredientSpec> input) {
        List<IngredientSpec> merged = new ArrayList<>();
        for (IngredientSpec spec : input) {
            if (spec == null || spec.amount() <= 0) continue;
            int found = -1;
            for (int i = 0; i < merged.size(); i++) {
                IngredientSpec cur = merged.get(i);
                boolean same = (spec.nexoId() != null)
                        ? spec.nexoId().equalsIgnoreCase(cur.nexoId())
                        : (cur.nexoId() == null && cur.vanillaMaterial() == spec.vanillaMaterial());
                if (same) {
                    found = i;
                    break;
                }
            }
            if (found >= 0) {
                IngredientSpec prev = merged.get(found);
                merged.set(found, prev.withAmount(prev.amount() + spec.amount()));
            } else {
                merged.add(spec);
            }
        }
        return merged;
    }
}
