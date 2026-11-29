package com.cityswag.recipe;

import org.bukkit.Material;

import java.util.*;

/**
 * Perceptual CIE L*a*b* proportional dye calculator.
 * Maps painted garment pixels to the 16 Minecraft dyes and apportions an exact
 * total dye count (default 8) using accent guarantees + Hamilton largest-remainder rounding.
 */
public final class DyeRecipeCalculator {

    private record DyeEntry(Material material, int rgb, double l, double a, double b) {}

    private static final DyeEntry[] DYES;

    static {
        Object[][] raw = {
                {Material.WHITE_DYE, 0xF9FFFE},
                {Material.LIGHT_GRAY_DYE, 0x9D9D97},
                {Material.GRAY_DYE, 0x474F52},
                {Material.BLACK_DYE, 0x1D1D21},
                {Material.BROWN_DYE, 0x835432},
                {Material.RED_DYE, 0xB02E26},
                {Material.ORANGE_DYE, 0xF9801D},
                {Material.YELLOW_DYE, 0xFED83D},
                {Material.LIME_DYE, 0x80C71F},
                {Material.GREEN_DYE, 0x5E7C16},
                {Material.CYAN_DYE, 0x169C9C},
                {Material.LIGHT_BLUE_DYE, 0x3AB3DA},
                {Material.BLUE_DYE, 0x3C44AA},
                {Material.PURPLE_DYE, 0x8932B8},
                {Material.MAGENTA_DYE, 0xC74EBD},
                {Material.PINK_DYE, 0xF38BAA}
        };
        DYES = new DyeEntry[raw.length];
        for (int i = 0; i < raw.length; i++) {
            Material mat = (Material) raw[i][0];
            int rgb = (int) raw[i][1];
            double[] lab = rgbToLab((rgb >>> 16) & 0xFF, (rgb >>> 8) & 0xFF, rgb & 0xFF);
            DYES[i] = new DyeEntry(mat, rgb, lab[0], lab[1], lab[2]);
        }
    }

    private DyeRecipeCalculator() {}

    /**
     * Computes exact proportional dye counts summing to {@code totalDyes}.
     */
    public static Map<Material, Integer> calculate(int[] pixels, int totalDyes, double accentThreshold) {
        int budget = Math.max(1, totalDyes);
        int[] pixelCounts = new int[DYES.length];
        int totalPainted = 0;

        if (pixels != null) {
            for (int argb : pixels) {
                if (((argb >>> 24) & 0xFF) < 128) continue;
                int idx = nearestDyeIndex((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF);
                pixelCounts[idx]++;
                totalPainted++;
            }
        }

        if (totalPainted == 0) {
            return Map.of(Material.WHITE_DYE, budget);
        }

        // Sort active dye indices descending by painted pixel count
        List<Integer> active = new ArrayList<>();
        for (int i = 0; i < DYES.length; i++) {
            if (pixelCounts[i] > 0) active.add(i);
        }
        active.sort((i1, i2) -> Integer.compare(pixelCounts[i2], pixelCounts[i1]));

        int[] allocated = new int[DYES.length];
        int remaining = budget;

        // Step 1: Guarantee 1 dye for significant accent colors (>= accentThreshold share)
        for (int idx : active) {
            if (remaining <= 0) break;
            double share = (double) pixelCounts[idx] / totalPainted;
            if (share >= accentThreshold) {
                allocated[idx] = 1;
                remaining--;
            }
        }

        // Step 2: Apportion standard integer quotas above already-guaranteed 1s
        double[] exactQuotas = new double[DYES.length];
        for (int idx : active) {
            exactQuotas[idx] = ((double) pixelCounts[idx] / totalPainted) * budget;
            int wholeExtra = (int) Math.floor(exactQuotas[idx]) - allocated[idx];
            if (wholeExtra > 0 && remaining > 0) {
                int add = Math.min(wholeExtra, remaining);
                allocated[idx] += add;
                remaining -= add;
            }
        }

        // Step 3: Distribute remaining slots by Largest Remainder (exactQuota - allocated)
        while (remaining > 0) {
            int bestIdx = active.getFirst();
            double bestRemainder = -Double.MAX_VALUE;
            for (int idx : active) {
                double rem = exactQuotas[idx] - allocated[idx];
                if (rem > bestRemainder) {
                    bestRemainder = rem;
                    bestIdx = idx;
                }
            }
            allocated[bestIdx]++;
            remaining--;
        }

        // Return ordered largest-to-smallest
        List<Integer> resultOrder = new ArrayList<>();
        for (int idx : active) {
            if (allocated[idx] > 0) resultOrder.add(idx);
        }
        resultOrder.sort((i1, i2) -> {
            int cmp = Integer.compare(allocated[i2], allocated[i1]);
            return cmp != 0 ? cmp : Integer.compare(pixelCounts[i2], pixelCounts[i1]);
        });

        Map<Material, Integer> out = new LinkedHashMap<>();
        for (int idx : resultOrder) {
            out.put(DYES[idx].material(), allocated[idx]);
        }
        return Collections.unmodifiableMap(out);
    }

    public static Material dominantDye(int[] pixels) {
        Map<Material, Integer> map = calculate(pixels, 8, 0.05);
        return map.keySet().iterator().next();
    }

    public static boolean isVanillaDye(Material mat) {
        if (mat == null) return false;
        for (DyeEntry e : DYES) {
            if (e.material() == mat) return true;
        }
        return false;
    }

    public static int rgbForDye(Material dyeMat) {
        for (DyeEntry e : DYES) {
            if (e.material() == dyeMat) return e.rgb();
        }
        return 0xFFFFFF;
    }

    private static int nearestDyeIndex(int r, int g, int b) {
        double[] lab = rgbToLab(r, g, b);
        int best = 0;
        double bestDist = Double.MAX_VALUE;
        for (int i = 0; i < DYES.length; i++) {
            DyeEntry d = DYES[i];
            double dl = lab[0] - d.l();
            double da = lab[1] - d.a();
            double db = lab[2] - d.b();
            double dist = dl * dl + da * da + db * db;
            if (dist < bestDist) {
                bestDist = dist;
                best = i;
            }
        }
        return best;
    }

    private static double[] rgbToLab(int r8, int g8, int b8) {
        double r = pivotRgb(r8 / 255.0);
        double g = pivotRgb(g8 / 255.0);
        double b = pivotRgb(b8 / 255.0);

        // D65 reference white
        double x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047;
        double y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750);
        double z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883;

        double fx = pivotXyz(x);
        double fy = pivotXyz(y);
        double fz = pivotXyz(z);

        return new double[]{
                116.0 * fy - 16.0,
                500.0 * (fx - fy),
                200.0 * (fy - fz)
        };
    }

    private static double pivotRgb(double n) {
        return n > 0.04045 ? Math.pow((n + 0.055) / 1.055, 2.4) : n / 12.92;
    }

    private static double pivotXyz(double n) {
        return n > 0.008856 ? Math.cbrt(n) : (7.787 * n) + (16.0 / 116.0);
    }
}
