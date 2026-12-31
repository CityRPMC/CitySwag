package com.cityswag.tailoring;

import com.cityswag.designs.Garment;
import com.cityswag.painting.Painting;
import org.bukkit.Material;

import java.util.*;

/**
 * Perceptual CIE L*a*b* proportional dye calculator mapping painted 64x32 garment pixels
 * to Minecraft's 16 vanilla dyes, guaranteeing >=accentThreshold accent colors receive at least 1 dye.
 */
public final class DyePalette {

    private record DyeEntry(Material material, int rgb, double l, double a, double b) {}

    // Canonical Minecraft DyeColor RGB values for all 16 vanilla dyes
    private static final List<DyeEntry> DYES = List.of(
            entry(Material.WHITE_DYE, 0xF9FFFE),
            entry(Material.LIGHT_GRAY_DYE, 0x9D9D97),
            entry(Material.GRAY_DYE, 0x474F52),
            entry(Material.BLACK_DYE, 0x1D1D21),
            entry(Material.BROWN_DYE, 0x835432),
            entry(Material.RED_DYE, 0xB02E26),
            entry(Material.ORANGE_DYE, 0xF9801D),
            entry(Material.YELLOW_DYE, 0xFED83D),
            entry(Material.LIME_DYE, 0x80C71F),
            entry(Material.GREEN_DYE, 0x5E7C16),
            entry(Material.CYAN_DYE, 0x169C9C),
            entry(Material.LIGHT_BLUE_DYE, 0x3AB3DA),
            entry(Material.BLUE_DYE, 0x3C44AA),
            entry(Material.PURPLE_DYE, 0x8932B8),
            entry(Material.MAGENTA_DYE, 0xC74EBD),
            entry(Material.PINK_DYE, 0xF38BAA)
    );

    private DyePalette() {}

    private static DyeEntry entry(Material mat, int rgb) {
        double[] lab = rgbToLab(rgb);
        return new DyeEntry(mat, rgb, lab[0], lab[1], lab[2]);
    }

    /** Returns the perceptually nearest vanilla dye Material for an 0xRRGGBB or 0xAARRGGBB color. */
    public static Material nearestDye(int argbOrRgb) {
        double[] lab = rgbToLab(argbOrRgb & 0xFFFFFF);
        DyeEntry best = DYES.getFirst();
        double bestDistSq = Double.MAX_VALUE;
        for (DyeEntry d : DYES) {
            double dl = lab[0] - d.l;
            double da = lab[1] - d.a;
            double db = lab[2] - d.b;
            double distSq = dl * dl + da * da + db * db;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = d;
            }
        }
        return best.material;
    }

    /**
     * Computes an exact proportional dye recipe summing to {@code totalDyes} from a 64x32 pixel buffer.
     *
     * @param garment         Garment UV layout (only texels inside the garment's UV panels are counted)
     * @param pixels          64x32 ARGB buffer
     * @param totalDyes       Total dye items required (e.g. 4, 6, or 8)
     * @param accentThreshold Minimum fraction (e.g. 0.05 = 5%) of painted pixels guaranteed >= 1 dye
     */
    public static LinkedHashMap<Material, Integer> computeRecipe(
            Garment garment,
            int[] pixels,
            int totalDyes,
            double accentThreshold
    ) {
        int budget = Math.max(1, totalDyes);
        int[] counts = new int[DYES.size()];
        int totalPainted = 0;

        if (pixels != null && pixels.length >= Painting.WIDTH * Painting.HEIGHT && garment != null) {
            boolean[] visited = new boolean[Painting.WIDTH * Painting.HEIGHT];
            for (Garment.Panel panel : garment.panels) {
                for (int dy = 0; dy < panel.h(); dy++) {
                    for (int dx = 0; dx < panel.w(); dx++) {
                        int u = panel.u() + dx;
                        int v = panel.v() + dy;
                        if (u < 0 || u >= Painting.WIDTH || v < 0 || v >= Painting.HEIGHT) continue;
                        int idx = v * Painting.WIDTH + u;
                        if (visited[idx]) continue;
                        visited[idx] = true;
                        int argb = pixels[idx];
                        if (((argb >>> 24) & 0xFF) < 128) continue;
                        int dyeIdx = nearestDyeIndex(argb & 0xFFFFFF);
                        counts[dyeIdx]++;
                        totalPainted++;
                    }
                }
            }
        }

        LinkedHashMap<Material, Integer> out = new LinkedHashMap<>();
        if (totalPainted == 0) {
            out.put(Material.WHITE_DYE, budget);
            return out;
        }

        // Collect active dye indices sorted descending by painted pixel count
        List<Integer> active = new ArrayList<>();
        for (int i = 0; i < DYES.size(); i++) {
            if (counts[i] > 0) active.add(i);
        }
        active.sort((a, b) -> Integer.compare(counts[b], counts[a]));

        int[] allocated = new int[DYES.size()];
        int used = 0;

        // Step 1: Guarantee >= 1 dye for every color bucket meeting accentThreshold (up to budget)
        double thresh = Math.clamp(accentThreshold, 0.0, 1.0);
        for (int idx : active) {
            if (used >= budget) break;
            double share = (double) counts[idx] / totalPainted;
            if (share >= thresh) {
                allocated[idx] = 1;
                used++;
            }
        }

        // Always guarantee the dominant dye gets at least 1 if threshold wasn't met by anything
        if (used == 0 && !active.isEmpty()) {
            allocated[active.getFirst()] = 1;
            used = 1;
        }

        int remaining = budget - used;
        if (remaining > 0) {
            // Step 2: Apportion remaining dyes across active buckets proportional to pixel share
            // subtracting already-covered share so guaranteed accents don't get double-counted
            double[] exactExtra = new double[DYES.size()];
            for (int idx : active) {
                double idealTotal = ((double) counts[idx] / totalPainted) * budget;
                exactExtra[idx] = Math.max(0.0, idealTotal - allocated[idx]);
            }
            double sumExtra = 0.0;
            for (int idx : active) sumExtra += exactExtra[idx];

            if (sumExtra <= 1e-9) {
                allocated[active.getFirst()] += remaining;
            } else {
                double[] remainders = new double[DYES.size()];
                int distributed = 0;
                for (int idx : active) {
                    double scaled = (exactExtra[idx] / sumExtra) * remaining;
                    int whole = (int) Math.floor(scaled + 1e-9);
                    allocated[idx] += whole;
                    distributed += whole;
                    remainders[idx] = scaled - whole;
                }
                int left = remaining - distributed;
                if (left > 0) {
                    List<Integer> byRem = new ArrayList<>(active);
                    byRem.sort((a, b) -> {
                        int cmp = Double.compare(remainders[b], remainders[a]);
                        return cmp != 0 ? cmp : Integer.compare(counts[b], counts[a]);
                    });
                    for (int k = 0; k < left; k++) {
                        allocated[byRem.get(k % byRem.size())]++;
                    }
                }
            }
        }

        // Sort output descending by allocated dye count, breaking ties by pixel count
        active.sort((a, b) -> {
            int cmp = Integer.compare(allocated[b], allocated[a]);
            return cmp != 0 ? cmp : Integer.compare(counts[b], counts[a]);
        });
        for (int idx : active) {
            if (allocated[idx] > 0) {
                out.put(DYES.get(idx).material, allocated[idx]);
            }
        }
        return out;
    }

    private static int nearestDyeIndex(int rgb) {
        double[] lab = rgbToLab(rgb);
        int bestIdx = 0;
        double bestDistSq = Double.MAX_VALUE;
        for (int i = 0; i < DYES.size(); i++) {
            DyeEntry d = DYES.get(i);
            double dl = lab[0] - d.l;
            double da = lab[1] - d.a;
            double db = lab[2] - d.b;
            double distSq = dl * dl + da * da + db * db;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    /** Standard sRGB (D65) -> CIE 1976 L*a*b* conversion. */
    public static double[] rgbToLab(int rgb) {
        double r = linearize(((rgb >> 16) & 0xFF) / 255.0);
        double g = linearize(((rgb >> 8) & 0xFF) / 255.0);
        double b = linearize((rgb & 0xFF) / 255.0);

        double x = (r * 0.4124564 + g * 0.3575761 + b * 0.1804375) / 0.95047;
        double y = (r * 0.2126729 + g * 0.7151522 + b * 0.0721750);
        double z = (r * 0.0193339 + g * 0.1191920 + b * 0.9503041) / 1.08883;

        double fx = fLab(x);
        double fy = fLab(y);
        double fz = fLab(z);

        return new double[]{
                116.0 * fy - 16.0,
                500.0 * (fx - fy),
                200.0 * (fy - fz)
        };
    }

    private static double linearize(double c) {
        return c <= 0.04045 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double fLab(double t) {
        return t > 0.008856 ? Math.cbrt(t) : (7.787 * t + 16.0 / 116.0);
    }
}
