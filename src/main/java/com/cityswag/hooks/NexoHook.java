package com.cityswag.hooks;

import com.cityswag.CitySwag;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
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
 * Compile-decoupled bridge to Nexo & Minetorio + hybrid Vanilla/Nexo/Minetorio IngredientSpec matcher and consumer.
 * Guarantees vanilla material matching never accidentally consumes custom Nexo items, Minetorio parts,
 * or CitySwag garments/patterns.
 */
public final class NexoHook {

    private static final NamespacedKey NEXO_ID_KEY = new NamespacedKey("nexo", "id");
    private static final NamespacedKey MINETORIO_ITEM_KEY = new NamespacedKey("minetorio", "mt_is_minetorio_item");

    private NexoHook() {}

    public static boolean isAvailable() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("Nexo");
        return plugin != null && plugin.isEnabled();
    }

    /** Returns the Nexo custom item ID if {@code stack} is a Nexo item, or null if not. */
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

    public static boolean isMinetorioItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return false;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        if (pdc.getKeys().contains(MINETORIO_ITEM_KEY)) return true;
        for (NamespacedKey k : pdc.getKeys()) {
            if ("minetorio".equalsIgnoreCase(k.getNamespace())) return true;
        }
        return false;
    }

    public static boolean matchesMinetorioId(ItemStack stack, String minetorioId) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta() || minetorioId == null) return false;
        String clean = minetorioId.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) return false;

        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        NamespacedKey exact = NamespacedKey.fromString("minetorio:" + clean);
        if (exact != null && pdc.getKeys().contains(exact)) return true;
        if (!clean.startsWith("mt_")) {
            NamespacedKey prefixed = NamespacedKey.fromString("minetorio:mt_" + clean);
            if (prefixed != null && pdc.getKeys().contains(prefixed)) return true;
        }

        // Fallback matching display name when mt_is_minetorio_item is present
        if (pdc.getKeys().contains(MINETORIO_ITEM_KEY) && stack.getItemMeta().hasDisplayName()) {
            String plain = PlainTextComponentSerializer.plainText()
                    .serialize(stack.getItemMeta().displayName())
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "_")
                    .replaceAll("^_|_$", "");
            String wanted = clean.startsWith("mt_") ? clean.substring(3) : clean;
            return plain.equals(wanted) || plain.contains(wanted);
        }
        return false;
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

    public static ItemStack buildNexoItem(String nexoId, int amount) {
        ItemStack one = buildNexoItem(nexoId);
        if (one == null) return null;
        one.setAmount(Math.clamp(amount, 1, Math.max(1, one.getMaxStackSize())));
        return one;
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
     * Represents a required ingredient: vanilla {@link Material}, {@code nexo:<id>}, or {@code minetorio:<id>}.
     */
    public record IngredientSpec(Material vanillaMaterial, String nexoId, String minetorioId, int amount) {

        public IngredientSpec(Material vanillaMaterial, String nexoId, int amount) {
            this(vanillaMaterial, nexoId, null, amount);
        }

        /**
         * Parses specs like:
         * - "LEATHER" / "RABBIT_HIDE:4"
         * - "nexo:cotton_bolt" / "nexo:kevlar_sheet:2"
         * - "minetorio:mt_advanced_spare_parts:2"
         */
        public static IngredientSpec parse(String raw, int defaultAmount) {
            if (raw == null || raw.isBlank()) return null;
            String trimmed = raw.trim();
            String lower = trimmed.toLowerCase(Locale.ROOT);

            if (lower.startsWith("nexo:")) {
                ParsedIdAmt p = splitIdAndAmount(trimmed.substring(5), defaultAmount);
                return p.id().isEmpty() ? null : new IngredientSpec(null, p.id(), null, p.amount());
            }
            if (lower.startsWith("minetorio:")) {
                ParsedIdAmt p = splitIdAndAmount(trimmed.substring(10), defaultAmount);
                return p.id().isEmpty() ? null : new IngredientSpec(null, null, p.id(), p.amount());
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
            return mat == null ? null : new IngredientSpec(mat, null, null, Math.max(1, amt));
        }

        private record ParsedIdAmt(String id, int amount) {}

        private static ParsedIdAmt splitIdAndAmount(String rest, int defaultAmount) {
            int colon = rest.lastIndexOf(':');
            String id = rest.trim();
            int amt = defaultAmount;
            if (colon > 0) {
                try {
                    amt = Integer.parseInt(rest.substring(colon + 1).trim());
                    id = rest.substring(0, colon).trim();
                } catch (NumberFormatException ignored) {}
            }
            return new ParsedIdAmt(id, Math.max(1, amt));
        }

        public IngredientSpec withAmount(int newAmount) {
            return new IngredientSpec(vanillaMaterial, nexoId, minetorioId, Math.max(1, newAmount));
        }

        public boolean matches(ItemStack stack) {
            if (stack == null || stack.getType().isAir() || isCitySwagItem(stack)) return false;
            if (minetorioId != null) {
                return matchesMinetorioId(stack, minetorioId);
            }
            String stackNexo = getNexoId(stack);
            if (nexoId != null) {
                return nexoId.equalsIgnoreCase(stackNexo);
            }
            // Vanilla ingredient: must match Bukkit Material AND not be a custom Nexo or Minetorio item
            if (stackNexo != null || isMinetorioItem(stack)) return false;
            return stack.getType() == vanillaMaterial;
        }

        public String displayName() {
            if (minetorioId != null) {
                String clean = minetorioId.toLowerCase(Locale.ROOT);
                if (clean.startsWith("mt_")) clean = clean.substring(3);
                return prettyId(clean);
            }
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
            if (minetorioId != null) {
                return Material.NETHERITE_SCRAP;
            }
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

    public static int countInStorage(Player player, IngredientSpec spec) {
        if (spec == null) return 0;
        return countInStacks(player.getInventory().getStorageContents(), spec);
    }

    public static int countInInventory(Inventory inv, IngredientSpec spec) {
        if (inv == null || spec == null) return 0;
        return countInStacks(inv.getStorageContents(), spec);
    }

    private static int countInStacks(ItemStack[] stacks, IngredientSpec spec) {
        int total = 0;
        for (ItemStack stack : stacks) {
            if (spec.matches(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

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

    public static List<String> findMissingInInventory(Inventory inv, List<IngredientSpec> required) {
        List<IngredientSpec> merged = mergeSpecs(required);
        List<String> missing = new ArrayList<>();
        for (IngredientSpec spec : merged) {
            int have = countInInventory(inv, spec);
            if (have < spec.amount()) {
                missing.add((spec.amount() - have) + "x " + spec.displayName());
            }
        }
        return missing;
    }

    public static boolean consume(Player player, List<IngredientSpec> required) {
        List<IngredientSpec> merged = mergeSpecs(required);
        for (IngredientSpec spec : merged) {
            if (countInStorage(player, spec) < spec.amount()) {
                return false;
            }
        }
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int bottlesToReturn = consumeFromArray(contents, merged);
        inv.setStorageContents(contents);

        if (bottlesToReturn > 0) {
            inv.addItem(new ItemStack(Material.GLASS_BOTTLE, bottlesToReturn)).values()
                    .forEach(leftover -> player.getWorld().dropItemNaturally(player.getLocation(), leftover));
        }
        return true;
    }

    /** Atomically consumes {@code required} from a container {@link Inventory} (e.g. a Factory Input Barrel). */
    public static boolean consumeFromInventory(Inventory inv, Location dropLoc, List<IngredientSpec> required) {
        if (inv == null) return false;
        List<IngredientSpec> merged = mergeSpecs(required);
        for (IngredientSpec spec : merged) {
            if (countInInventory(inv, spec) < spec.amount()) {
                return false;
            }
        }
        ItemStack[] contents = inv.getStorageContents();
        int bottlesToReturn = consumeFromArray(contents, merged);
        inv.setStorageContents(contents);
        if (bottlesToReturn > 0) {
            inv.addItem(new ItemStack(Material.GLASS_BOTTLE, bottlesToReturn)).values()
                    .forEach(leftover -> {
                        if (dropLoc != null && dropLoc.getWorld() != null) {
                            dropLoc.getWorld().dropItemNaturally(dropLoc, leftover);
                        }
                    });
        }
        return true;
    }

    /**
     * Consumes {@code required} across {@code player}'s storage first, pulling any remainder from {@code secondary}
     * (used for 1-click Factory maintenance so parts in either the player's inventory or Input Barrel work).
     */
    public static boolean consumeCombined(Player player, Inventory secondary, List<IngredientSpec> required) {
        List<IngredientSpec> merged = mergeSpecs(required);
        for (IngredientSpec spec : merged) {
            int totalHave = countInStorage(player, spec) + countInInventory(secondary, spec);
            if (totalHave < spec.amount()) return false;
        }

        ItemStack[] pContents = player.getInventory().getStorageContents();
        ItemStack[] sContents = secondary != null ? secondary.getStorageContents() : null;

        for (IngredientSpec spec : merged) {
            int rem = spec.amount();
            for (int i = 0; i < pContents.length && rem > 0; i++) {
                ItemStack st = pContents[i];
                if (!spec.matches(st)) continue;
                int take = Math.min(rem, st.getAmount());
                rem -= take;
                if (st.getAmount() <= take) pContents[i] = null;
                else st.setAmount(st.getAmount() - take);
            }
            if (rem > 0 && sContents != null) {
                for (int i = 0; i < sContents.length && rem > 0; i++) {
                    ItemStack st = sContents[i];
                    if (!spec.matches(st)) continue;
                    int take = Math.min(rem, st.getAmount());
                    rem -= take;
                    if (st.getAmount() <= take) sContents[i] = null;
                    else st.setAmount(st.getAmount() - take);
                }
            }
        }
        player.getInventory().setStorageContents(pContents);
        if (secondary != null && sContents != null) {
            secondary.setStorageContents(sContents);
        }
        return true;
    }

    private static int consumeFromArray(ItemStack[] contents, List<IngredientSpec> merged) {
        int bottlesToReturn = 0;
        for (IngredientSpec spec : merged) {
            int remaining = spec.amount();
            for (int i = 0; i < contents.length && remaining > 0; i++) {
                ItemStack stack = contents[i];
                if (!spec.matches(stack)) continue;
                int take = Math.min(remaining, stack.getAmount());
                if (spec.nexoId() == null && spec.minetorioId() == null && spec.vanillaMaterial() == Material.POTION) {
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
        return bottlesToReturn;
    }

    public static List<IngredientSpec> mergeSpecs(List<IngredientSpec> input) {
        List<IngredientSpec> merged = new ArrayList<>();
        for (IngredientSpec spec : input) {
            if (spec == null || spec.amount() <= 0) continue;
            int found = -1;
            for (int i = 0; i < merged.size(); i++) {
                IngredientSpec cur = merged.get(i);
                boolean same;
                if (spec.minetorioId() != null) {
                    same = spec.minetorioId().equalsIgnoreCase(cur.minetorioId());
                } else if (spec.nexoId() != null) {
                    same = spec.nexoId().equalsIgnoreCase(cur.nexoId());
                } else {
                    same = cur.nexoId() == null && cur.minetorioId() == null
                            && cur.vanillaMaterial() == spec.vanillaMaterial();
                }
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
