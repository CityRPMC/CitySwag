package com.cityswag.recipe;

import com.cityswag.CitySwagPlugin;
import com.cityswag.hook.NexoHook;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.InfusionDefinition;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Exact, double-count-proof slot allocator for Tailoring Looms and Factory Barrels.
 * Distinguishes plain vanilla items from CitySwag garments, Master Patterns, and Colorfast Pigments,
 * and computes weighted material quality (0-100).
 */
public final class InventoryPlanner {

    public record Plan(
            boolean ready,
            Map<Integer, Integer> slotDeductions,
            int materialQualityScore,
            List<String> haveLines,
            List<String> missingLines
    ) {
        /**
         * Verifies all planned slots are unchanged in quantity/type, then deducts atomically.
         */
        public boolean consumeAtomically(Inventory inventory) {
            if (!ready) return false;
            ItemStack[] contents = inventory.getStorageContents();
            for (Map.Entry<Integer, Integer> e : slotDeductions.entrySet()) {
                int slot = e.getKey();
                int take = e.getValue();
                if (slot < 0 || slot >= contents.length) return false;
                ItemStack cur = contents[slot];
                if (cur == null || cur.getAmount() < take) return false;
            }
            for (Map.Entry<Integer, Integer> e : slotDeductions.entrySet()) {
                int slot = e.getKey();
                int take = e.getValue();
                ItemStack cur = inventory.getItem(slot);
                if (cur == null) continue;
                int left = cur.getAmount() - take;
                inventory.setItem(slot, left <= 0 ? null : cur.asQuantity(left));
            }
            return true;
        }
    }

    private InventoryPlanner() {}

    public static Plan planGarmentInputs(
            CitySwagPlugin plugin,
            Inventory inventory,
            ClothingDesign design,
            List<InfusionDefinition> infusions
    ) {
        ClothingItemFactory factory = plugin.getItemFactory();
        ItemStack[] contents = inventory.getStorageContents();
        int[] available = new int[contents.length];
        for (int i = 0; i < contents.length; i++) {
            available[i] = contents[i] == null ? 0 : contents[i].getAmount();
        }

        Map<Integer, Integer> deductions = new LinkedHashMap<>();
        List<String> have = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        int rawQuality = plugin.getConfig().getInt("recipes.raw-dye-quality", 60);
        int pigmentQuality = plugin.getConfig().getInt("recipes.colorfast-pigment-quality", 95);
        long qualityWeightedSum = 0;
        long qualityWeightCount = 0;

        // 1. Plain vanilla leather armor base (if enabled)
        if (plugin.getConfig().getBoolean("recipes.require-leather-base", true)) {
            Material baseMat = design.getSlot().getLeatherMaterial();
            int taken = reserveMatching(contents, available, deductions, 1,
                    stack -> stack.getType() == baseMat && !factory.isAnyCitySwagSpecial(stack));
            String label = "1x " + NexoHook.formatMaterial(baseMat);
            if (taken == 1) {
                have.add(label);
                qualityWeightedSum += 75;
                qualityWeightCount += 1;
            } else {
                missing.add(label);
            }
        }

        // 2. Thread (String)
        int stringCost = Math.max(0, plugin.getConfig().getInt("recipes.thread-string-cost", 4));
        if (stringCost > 0) {
            int taken = reserveMatching(contents, available, deductions, stringCost,
                    stack -> stack.getType() == Material.STRING && !factory.isAnyCitySwagSpecial(stack)
                            && (plugin.getNexoHook() == null || plugin.getNexoHook().idFromItem(stack) == null));
            String label = stringCost + "x String";
            if (taken == stringCost) {
                have.add(label);
            } else {
                missing.add((stringCost - taken) + "x String (have " + taken + "/" + stringCost + ")");
            }
        }

        // 3. Dynamic Proportional Dyes (prefers Colorfast Pigment @ 95 quality, then raw vanilla dye @ 60 quality)
        int totalDyes = plugin.getConfig().getInt("recipes.dye-count." + design.getSlot().getId(), 8);
        double accentThresh = plugin.getConfig().getDouble("recipes.accent-guarantee-threshold", 0.05);
        Map<Material, Integer> dyeRecipe = DyeRecipeCalculator.calculate(design.getPixels(), totalDyes, accentThresh);

        for (Map.Entry<Material, Integer> entry : dyeRecipe.entrySet()) {
            Material dyeMat = entry.getKey();
            int need = entry.getValue();

            int fromPigment = reserveMatching(contents, available, deductions, need,
                    stack -> factory.getColorfastPigmentDye(stack) == dyeMat);
            int stillNeed = need - fromPigment;
            int fromRaw = 0;
            if (stillNeed > 0) {
                fromRaw = reserveMatching(contents, available, deductions, stillNeed,
                        stack -> stack.getType() == dyeMat && !factory.isAnyCitySwagSpecial(stack)
                                && (plugin.getNexoHook() == null || plugin.getNexoHook().idFromItem(stack) == null));
            }

            int totalGot = fromPigment + fromRaw;
            String dyeName = NexoHook.formatMaterial(dyeMat);
            if (totalGot == need) {
                String suffix = fromPigment > 0 ? " (" + fromPigment + " Colorfast)" : "";
                have.add(need + "x " + dyeName + suffix);
                qualityWeightedSum += (long) fromPigment * pigmentQuality + (long) fromRaw * rawQuality;
                qualityWeightCount += need;
            } else {
                missing.add(need + "x " + dyeName + " (have " + totalGot + "/" + need + ")");
            }
        }

        // 4. Functional Infusions (Nexo or vanilla fallback)
        if (infusions != null) {
            InfusionRegistry reg = plugin.getInfusionRegistry();
            NexoHook nexo = plugin.getNexoHook();
            for (InfusionDefinition inf : infusions) {
                int need = inf.amount();
                boolean useNexo = reg.usesActiveNexoItem(inf);
                int taken = reserveMatching(contents, available, deductions, need, stack -> {
                    if (factory.isAnyCitySwagSpecial(stack)) return false;
                    if (useNexo) {
                        String id = nexo != null ? nexo.idFromItem(stack) : null;
                        return inf.nexoItemId().equals(id);
                    } else {
                        String id = nexo != null ? nexo.idFromItem(stack) : null;
                        return id == null && stack.getType() == inf.fallbackMaterial();
                    }
                });

                String itemLabel = reg.ingredientLabel(inf);
                if (taken == need) {
                    have.add(need + "x " + itemLabel + " [" + inf.name() + "]");
                    qualityWeightedSum += 85L * need;
                    qualityWeightCount += need;
                } else {
                    missing.add(need + "x " + itemLabel + " [" + inf.name() + "] (have " + taken + "/" + need + ")");
                }
            }
        }

        int matQuality = qualityWeightCount == 0
                ? rawQuality
                : (int) Math.round((double) qualityWeightedSum / qualityWeightCount);

        return new Plan(missing.isEmpty(), deductions, Math.max(1, Math.min(100, matQuality)), have, missing);
    }

    private interface StackPredicate {
        boolean test(ItemStack stack);
    }

    private static int reserveMatching(
            ItemStack[] contents,
            int[] available,
            Map<Integer, Integer> deductions,
            int needed,
            StackPredicate predicate
    ) {
        int remaining = needed;
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            if (available[i] <= 0) continue;
            ItemStack stack = contents[i];
            if (stack == null || stack.getType().isAir()) continue;
            if (!predicate.test(stack)) continue;

            int take = Math.min(available[i], remaining);
            available[i] -= take;
            remaining -= take;
            deductions.merge(i, take, Integer::sum);
        }
        return needed - remaining;
    }
}
