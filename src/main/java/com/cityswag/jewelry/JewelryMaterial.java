package com.cityswag.jewelry;

import com.cityswag.designs.Garment;
import com.cityswag.hooks.NexoHook;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.utils.Configuration;
import lombok.Getter;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.text.DecimalFormat;
import java.util.*;

/**
 * The 6 selectable ore/metal sink materials for stat-bearing CitySwag Jewelry
 * (FACE, NECK, WRIST, FINGER — PIN is cosmetic), scaling across 7 strict step milestones
 * from 8 up to 1,728 blocks (or Azalite Ingots at 1:1 parity).
 */
@Getter
public enum JewelryMaterial {
    LAPIS(
            "Lapis", "<blue>", Material.LAPIS_BLOCK, "LAPIS_BLOCK", "Block of Lapis", 1.00,
            new double[]{0.04, 0.07, 0.10, 0.13, 0.16, 0.19, 0.22}, // recoilReduction
            new double[]{0.15, 0.22, 0.30, 0.35, 0.40, 0.45, 0.50}, // glareShield
            new double[]{0.06, 0.09, 0.12, 0.15, 0.18, 0.21, 0.24}, // steadyTimingBonus
            new double[]{0.10, 0.16, 0.22, 0.28, 0.35, 0.42, 0.50}  // xpBonus
    ),
    GOLD(
            "Gold", "<gold>", Material.GOLD_BLOCK, "GOLD_BLOCK", "Block of Gold", 1.25,
            new double[]{0.03, 0.05, 0.08, 0.11, 0.14, 0.17, 0.20}, // clothingUpgradeAmp
            new double[]{0.15, 0.25, 0.35, 0.42, 0.50, 0.58, 0.65}, // outfitCareReduction
            new double[]{0.02, 0.03, 0.05, 0.06, 0.08, 0.10, 0.12}, // deathHeadBonus
            new double[7]
    ),
    EMERALD(
            "Emerald", "<green>", Material.EMERALD_BLOCK, "EMERALD_BLOCK", "Block of Emerald", 1.00,
            new double[]{0.5, 1.0, 1.5, 2.0, 2.6, 3.3, 4.0},        // luckBonus
            new double[]{0.03, 0.05, 0.08, 0.11, 0.14, 0.17, 0.20}, // fishSaleBonus
            new double[7],
            new double[7]
    ),
    DIAMOND(
            "Diamond", "<aqua>", Material.DIAMOND_BLOCK, "DIAMOND_BLOCK", "Block of Diamond", 1.00,
            new double[]{0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5},        // armorToughness
            new double[]{0.03, 0.05, 0.07, 0.09, 0.11, 0.13, 0.15}, // bulletBlastRes
            new double[]{0.10, 0.14, 0.18, 0.22, 0.26, 0.30, 0.35}, // injuryTraumaRes
            new double[]{0.20, 0.30, 0.40, 0.50, 0.60, 0.70, 0.80}  // outfitCareReduction
    ),
    NETHERITE(
            "Netherite", "<#9A848C>", Material.NETHERITE_INGOT, "NETHERITE_INGOT", "Netherite Ingot", 1.35,
            new double[]{0.05, 0.08, 0.12, 0.16, 0.22, 0.28, 0.35}, // knockbackResistance
            new double[]{0.5, 0.8, 1.2, 1.5, 1.8, 2.2, 2.5},        // bonusArmor
            new double[]{0.06, 0.10, 0.14, 0.18, 0.23, 0.29, 0.35}, // fireBlastRes
            new double[7]
    ),
    AZALITE(
            "Amethyst", "<light_purple>", Material.AMETHYST_BLOCK, "AMETHYST_BLOCK", "Block of Amethyst", 0.60,
            new double[]{0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0},        // maxHealthBonus (HP; 2 HP = 1 Heart)
            new double[]{0.04, 0.06, 0.08, 0.10, 0.12, 0.14, 0.16}, // bulletBlastRes
            new double[]{0.03, 0.04, 0.06, 0.07, 0.09, 0.10, 0.12}, // headshotRes
            new double[]{0.04, 0.07, 0.10, 0.13, 0.16, 0.19, 0.22}  // mineDropBonus
    );

    public static final int[] MILESTONES = {8, 16, 32, 64, 256, 576, 1728};
    public static final String[] MILESTONE_NAMES = {
            "Standard (8)", "Refined (16)", "Prime (32)",
            "1-Stack (64)", "4-Stack (256)", "9-Stack (576)", "Full-Barrel (1,728)"
    };
    public static final double[] DUPLICATE_MULTIPLIERS = {1.00, 0.25, 0.10, 0.10};
    public static final double DEFAULT_MELT_RETURN_RATE = 0.85;
    public static final double DEFAULT_FREE_WEIGHT_UNITS = 64.0;
    public static final double DEFAULT_MAX_WEIGHT_UNITS = 8640.0; // 4 * 1728 * 1.25
    public static final double DEFAULT_MAX_SPEED_PENALTY = 0.18;  // -18% max walk speed penalty

    private static final DecimalFormat ONE_DEC = new DecimalFormat("0.#");

    private final String displayName;
    private final String colorTag;
    private final Material guiIcon;
    private final String defaultIngredientKey;
    private final String unitLabel;
    private final double defaultDensity;
    private final double[] statA;
    private final double[] statB;
    private final double[] statC;
    private final double[] statD;

    JewelryMaterial(
            String displayName,
            String colorTag,
            Material guiIcon,
            String defaultIngredientKey,
            String unitLabel,
            double defaultDensity,
            double[] statA,
            double[] statB,
            double[] statC,
            double[] statD
    ) {
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.guiIcon = guiIcon;
        this.defaultIngredientKey = defaultIngredientKey;
        this.unitLabel = unitLabel;
        this.defaultDensity = defaultDensity;
        this.statA = statA;
        this.statB = statB;
        this.statC = statC;
        this.statD = statD;
    }

    public JewelryMaterial next() {
        JewelryMaterial[] vals = values();
        return vals[(ordinal() + 1) % vals.length];
    }

    public static JewelryMaterial fromId(String raw) {
        if (raw == null || raw.isBlank()) return GOLD;
        String clean = raw.trim();
        if ("COPPER".equalsIgnoreCase(clean)) return NETHERITE;
        for (JewelryMaterial m : values()) {
            if (m.name().equalsIgnoreCase(clean) || m.getDisplayName().equalsIgnoreCase(clean)) return m;
        }
        return GOLD;
    }

    public String getDisplayName() {
        if (Configuration.getJewelry() == null) return displayName;
        String custom = Configuration.getJewelry().getString("materials." + name() + ".display-name");
        return (custom == null || custom.isBlank()) ? displayName : custom.trim();
    }

    public String getColorTag() {
        if (Configuration.getJewelry() == null) return colorTag;
        String custom = Configuration.getJewelry().getString("materials." + name() + ".color");
        return (custom == null || custom.isBlank()) ? colorTag : custom.trim();
    }

    public Material getGuiIcon() {
        if (Configuration.getJewelry() != null) {
            String raw = Configuration.getJewelry().getString("materials." + name() + ".icon");
            if (raw != null && !raw.isBlank()) {
                Material matched = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
                if (matched != null) return matched;
            }
        }
        return guiIcon;
    }

    public String getUnitLabel() {
        if (Configuration.getJewelry() == null) return unitLabel;
        String custom = Configuration.getJewelry().getString("materials." + name() + ".unit-label");
        return (custom == null || custom.isBlank()) ? unitLabel : custom.trim();
    }

    public String configuredIngredientKey() {
        if (Configuration.getJewelry() == null) return defaultIngredientKey;
        return Configuration.getJewelry().getString("materials." + name() + ".item", defaultIngredientKey);
    }

    public double density() {
        if (Configuration.getJewelry() == null) return defaultDensity;
        return Math.max(0.1, Configuration.getJewelry().getDouble("materials." + name() + ".density", defaultDensity));
    }

    public NexoHook.IngredientSpec ingredientSpec(int amount) {
        int safeAmt = Math.max(1, amount);
        NexoHook.IngredientSpec parsed = NexoHook.IngredientSpec.parse(configuredIngredientKey(), safeAmt);
        if (parsed != null) return parsed.withAmount(safeAmt);
        return new NexoHook.IngredientSpec(Material.GOLD_BLOCK, null, safeAmt);
    }

    /** Creates stack(s) of the raw material (up to 64 per stack) for 85% melt-down refunds. */
    public List<ItemStack> createRefundStacks(int totalUnits) {
        if (totalUnits <= 0) return List.of();
        NexoHook.IngredientSpec spec = ingredientSpec(1);
        List<ItemStack> out = new ArrayList<>();
        int rem = totalUnits;
        while (rem > 0) {
            int batch = Math.min(64, rem);
            ItemStack stack;
            if (spec.nexoId() != null && !spec.nexoId().isBlank()) {
                stack = NexoHook.buildNexoItem(spec.nexoId(), batch);
                if (stack == null) {
                    // Safety fallback only if Nexo plugin was unloaded
                    return List.of();
                }
            } else {
                stack = new ItemStack(spec.vanillaMaterial(), batch);
            }
            out.add(stack);
            rem -= batch;
        }
        return out;
    }

    /**
     * Strict milestone step resolver: returns index 0..6 for exact thresholds
     * {8, 16, 32, 64, 256, 576, 1728}, or -1 if below 8. Partial units between milestones
     * stay on the lower milestone until the next threshold is reached.
     */
    public static int milestoneIndexForUnits(int investedUnits) {
        int idx = -1;
        for (int i = 0; i < MILESTONES.length; i++) {
            if (investedUnits >= MILESTONES[i]) {
                idx = i;
            } else {
                break;
            }
        }
        return idx;
    }

    public static int milestoneUnitsAt(int index) {
        return MILESTONES[Math.clamp(index, 0, MILESTONES.length - 1)];
    }

    public static String milestoneTitleForUnits(int investedUnits) {
        int idx = milestoneIndexForUnits(investedUnits);
        return idx < 0 ? "Unset" : MILESTONE_NAMES[idx];
    }

    /** Returns the next milestone threshold above {@code currentUnits}, or -1 if already at 1,728. */
    public static int nextMilestoneUnits(int currentUnits) {
        for (int m : MILESTONES) {
            if (m > currentUnits) return m;
        }
        return -1;
    }

    public static int unitsNeededForNextMilestone(int currentUnits) {
        int next = nextMilestoneUnits(currentUnits);
        return next < 0 ? 0 : (next - Math.max(0, currentUnits));
    }

    public static QualityTier qualityTierForUnits(int investedUnits) {
        if (investedUnits >= 32) return QualityTier.PRIME;
        if (investedUnits >= 16) return QualityTier.REFINED;
        return QualityTier.STANDARD;
    }

    /** Computes 85% melt-down refund rounded down (`Math.floor(invested * rate)`). */
    public static int computeMeltRefund(int investedUnits, double returnRate) {
        if (investedUnits <= 0 || returnRate <= 0.0) return 0;
        double clampedRate = Math.clamp(returnRate, 0.0, 1.0);
        return (int) Math.floor(investedUnits * clampedRate + 1e-9);
    }

    public static int computeMeltRefund(int investedUnits) {
        double rate = Configuration.getJewelry() != null
                ? Configuration.getJewelry().getDouble("melting.return-rate", DEFAULT_MELT_RETURN_RATE)
                : DEFAULT_MELT_RETURN_RATE;
        return computeMeltRefund(investedUnits, rate);
    }

    public static int stacksRequiredForUnits(int units) {
        if (units <= 0) return 0;
        return (units + 63) / 64;
    }

    /** Human-readable lore lines describing this material's active perks at {@code investedUnits}. */
    public List<String> describePerksAtUnits(int investedUnits, Garment slot) {
        int idx = milestoneIndexForUnits(investedUnits);
        if (idx < 0 || (slot != null && slot == Garment.PIN)) {
            return List.of("<gray>Cosmetic Pin (0 weight)");
        }
        List<String> lines = new ArrayList<>();
        switch (this) {
            case LAPIS -> {
                String tag = getColorTag();
                lines.add(tag + "- -" + pct(statA[idx]) + "% Gun Recoil");
                lines.add(tag + "- -" + pct(statB[idx]) + "% Flash & Blindness Duration");
                lines.add(tag + "- +" + pct(statC[idx]) + "% Steadier Timing & +" + pct(statD[idx]) + "% XP");
            }
            case GOLD -> {
                String tag = getColorTag();
                lines.add(tag + "- +" + pct(statA[idx]) + "% Worn Clothing Upgrade Stats");
                lines.add(tag + "- -" + pct(statB[idx]) + "% Clothing Condition Wear");
                lines.add(tag + "- +" + pct(statC[idx]) + "% PvP Trophy Head Chance");
            }
            case EMERALD -> {
                String tag = getColorTag();
                lines.add(tag + "- +" + ONE_DEC.format(statA[idx]) + " Luck");
                lines.add(tag + "- +" + pct(statB[idx]) + "% Fish Sale Bonus Payout");
            }
            case DIAMOND -> {
                String tag = getColorTag();
                lines.add(tag + "- +" + ONE_DEC.format(statA[idx]) + " Armor Toughness");
                lines.add(tag + "- +" + pct(statB[idx]) + "% Bullet & Blast Protection");
                lines.add(tag + "- +" + pct(statC[idx]) + "% Bleed & Crash Resist / -" + pct(statD[idx]) + "% Wear");
            }
            case NETHERITE -> {
                String tag = getColorTag();
                lines.add(tag + "- +" + pct(statA[idx]) + "% Knockback Resistance");
                lines.add(tag + "- +" + ONE_DEC.format(statB[idx]) + " Armor");
                lines.add(tag + "- -" + pct(statC[idx]) + "% Fire & Explosion Damage (Fireproof)");
            }
            case AZALITE -> {
                String tag = getColorTag();
                lines.add(tag + "- +" + ONE_DEC.format(statA[idx] / 2.0) + " Hearts Max Health");
                lines.add(tag + "- +" + pct(statB[idx]) + "% Bullet/Blast & +" + pct(statC[idx]) + "% Headshot Resist");
                lines.add(tag + "- +" + pct(statD[idx]) + "% Bonus Mine Drop (Lightweight 0.6x)");
            }
        }
        return lines;
    }

    private static String pct(double val) {
        return ONE_DEC.format(val * 100.0);
    }

    /**
     * Aggregated stats & encumbrance across a player's 4 stat-bearing jewelry slots
     * (FACE, NECK, WRIST, FINGER — PIN and BACK are excluded).
     */
    public record EquippedPieceInput(Garment slot, JewelryMaterial material, int investedUnits) {}

    public record AggregatedJewelryProfile(
            double effectiveWeightUnits,
            double walkSpeedPenalty,        // <= 0.0 (e.g. -0.18 at max weight)
            double mineDropBonus,
            double factorySpeedBonus,
            double miningAndRepairBonus,
            double recoilReduction,
            double glareShield,
            double steadyTimingBonus,
            double xpBonus,
            double clothingUpgradeAmp,
            double outfitCareReduction,
            double deathHeadBonus,
            double luckBonus,
            double fishSaleBonus,
            double armorToughness,
            double bulletBlastRes,
            double headshotRes,
            double injuryTraumaRes,
            double maxHealthBonus,
            double knockbackResistance,
            double bonusArmor,
            double fireBlastRes
    ) {
        public static final AggregatedJewelryProfile EMPTY = new AggregatedJewelryProfile(
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
        );
    }

    /**
     * Pure-Java stat & heavy-weight aggregator:
     * - Ignores PIN and non-jewelry slots.
     * - Sorts duplicate-material pieces descending by milestone so 1st = 100%, 2nd = 25%, 3rd/4th = 10%.
     * - Applies Brand Set multiplier ({@code setMultiplier}, e.g. 1.0, 1.10, or 1.15) to positive perks.
     * - Computes effective weight slowdown above {@code freeWeightThreshold} (64.0) down to {@code -maxSpeedPenalty} (-18%).
     */
    public static AggregatedJewelryProfile aggregate(
            List<EquippedPieceInput> equipped,
            double setMultiplier,
            double freeWeightThreshold,
            double maxWeightUnits,
            double maxSpeedPenalty
    ) {
        if (equipped == null || equipped.isEmpty()) return AggregatedJewelryProfile.EMPTY;

        EnumMap<JewelryMaterial, List<Integer>> milestonesByMat = new EnumMap<>(JewelryMaterial.class);
        double totalEffectiveWeight = 0.0;

        for (EquippedPieceInput in : equipped) {
            if (in == null || in.slot() == null || in.material() == null) continue;
            // Strictly only FACE, NECK, WRIST, and FINGER carry stats & weight (PIN is cosmetic, BACK is bag)
            if (in.slot() != Garment.FACE && in.slot() != Garment.NECK
                    && in.slot() != Garment.WRIST && in.slot() != Garment.FINGER) {
                continue;
            }
            if (in.investedUnits() <= 0) continue;

            totalEffectiveWeight += in.investedUnits() * in.material().density();
            int mIdx = milestoneIndexForUnits(in.investedUnits());
            if (mIdx >= 0) {
                milestonesByMat.computeIfAbsent(in.material(), k -> new ArrayList<>()).add(mIdx);
            }
        }

        double speedPen = computeWeightSpeedPenalty(
                totalEffectiveWeight, freeWeightThreshold, maxWeightUnits, maxSpeedPenalty);

        double mineDrop = 0, factorySpd = 0, mineRepair = 0;
        double recoilRed = 0, glare = 0, timing = 0, xp = 0;
        double clothAmp = 0, care = 0, headDrop = 0;
        double luck = 0, fishSale = 0;
        double toughness = 0, bulletBlast = 0, headshot = 0, trauma = 0, maxHp = 0;
        double knockback = 0, flatArmor = 0, fireBlast = 0;

        double mult = Math.max(1.0, setMultiplier);

        for (Map.Entry<JewelryMaterial, List<Integer>> e : milestonesByMat.entrySet()) {
            JewelryMaterial mat = e.getKey();
            List<Integer> indices = e.getValue();
            indices.sort(Comparator.reverseOrder()); // Strongest piece first -> 100%, 2nd -> 25%, 3rd+ -> 10%

            for (int rank = 0; rank < indices.size(); rank++) {
                int idx = indices.get(rank);
                double dupScale = DUPLICATE_MULTIPLIERS[Math.min(rank, DUPLICATE_MULTIPLIERS.length - 1)] * mult;

                switch (mat) {
                    case LAPIS -> {
                        recoilRed += mat.statA[idx] * dupScale;
                        glare += mat.statB[idx] * dupScale;
                        timing += mat.statC[idx] * dupScale;
                        xp += mat.statD[idx] * dupScale;
                    }
                    case GOLD -> {
                        clothAmp += mat.statA[idx] * dupScale;
                        care += mat.statB[idx] * dupScale;
                        headDrop += mat.statC[idx] * dupScale;
                    }
                    case EMERALD -> {
                        luck += mat.statA[idx] * dupScale;
                        fishSale += mat.statB[idx] * dupScale;
                    }
                    case DIAMOND -> {
                        toughness += mat.statA[idx] * dupScale;
                        bulletBlast += mat.statB[idx] * dupScale;
                        trauma += mat.statC[idx] * dupScale;
                        care += mat.statD[idx] * dupScale;
                    }
                    case NETHERITE -> {
                        knockback += mat.statA[idx] * dupScale;
                        flatArmor += mat.statB[idx] * dupScale;
                        fireBlast += mat.statC[idx] * dupScale;
                    }
                    case AZALITE -> {
                        maxHp += mat.statA[idx] * dupScale;
                        bulletBlast += mat.statB[idx] * dupScale;
                        headshot += mat.statC[idx] * dupScale;
                        mineDrop += mat.statD[idx] * dupScale;
                    }
                }
            }
        }

        // Safe global caps across all 4 slots combined
        return new AggregatedJewelryProfile(
                totalEffectiveWeight,
                speedPen,
                Math.min(0.45, mineDrop),
                Math.min(0.40, factorySpd),
                Math.min(0.35, mineRepair),
                Math.min(0.35, recoilRed),
                Math.min(0.75, glare),
                Math.min(0.40, timing),
                Math.min(0.85, xp),
                Math.min(0.35, clothAmp),
                Math.min(0.90, care),
                Math.min(0.25, headDrop),
                Math.min(6.0, luck),
                Math.min(0.35, fishSale),
                Math.min(5.0, toughness),
                Math.min(0.30, bulletBlast),
                Math.min(0.22, headshot),
                Math.min(0.55, trauma),
                Math.min(6.0, maxHp), // Hard ceiling: +3.0 Hearts even with 4x 1,728 Azalite + 15% set bonus
                Math.min(0.55, knockback),
                Math.min(4.0, flatArmor),
                Math.min(0.55, fireBlast)
        );
    }

    public static double computeWeightSpeedPenalty(
            double effectiveWeightUnits,
            double freeWeightThreshold,
            double maxWeightUnits,
            double maxSpeedPenalty
    ) {
        if (effectiveWeightUnits <= freeWeightThreshold || maxSpeedPenalty <= 0.0) {
            return 0.0;
        }
        double span = Math.max(1.0, maxWeightUnits - freeWeightThreshold);
        double t = Math.clamp((effectiveWeightUnits - freeWeightThreshold) / span, 0.0, 1.0);
        return -maxSpeedPenalty * Math.sqrt(t);
    }
}
