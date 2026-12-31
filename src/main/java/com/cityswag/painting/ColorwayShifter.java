package com.cityswag.painting;

import com.cityswag.designs.Garment;

import java.awt.Color;
import java.util.List;

/**
 * Pure in-memory perceptual colorway generator for 64x32 clothing drafts.
 * Shifts either the primary color ramp (preserving secondary accents like white logos or gold zippers)
 * or the entire painted palette to a target 24-bit RGB swatch while keeping all pixel shading intact.
 */
public final class ColorwayShifter {

    public record SwatchPreset(String id, String label, int rgb) {}

    public static final List<SwatchPreset> PRESET_COLORWAYS = List.of(
            new SwatchPreset("crimson", "Crimson Red (#C92A2A)", 0xC92A2A),
            new SwatchPreset("navy", "Navy Blue (#1D3557)", 0x1D3557),
            new SwatchPreset("forest", "Forest Green (#2D6A4F)", 0x2D6A4F),
            new SwatchPreset("olive", "Olive Drab (#606C38)", 0x606C38),
            new SwatchPreset("mustard", "Gold Mustard (#E9C46A)", 0xE9C46A),
            new SwatchPreset("violet", "Royal Violet (#6D597A)", 0x6D597A),
            new SwatchPreset("rose", "Dusty Rose (#E07A9A)", 0xE07A9A),
            new SwatchPreset("cream", "Warm Cream (#F2E8CF)", 0xF2E8CF),
            new SwatchPreset("slate", "Cool Slate (#6C757D)", 0x6C757D),
            new SwatchPreset("charcoal", "Jet Charcoal (#22252A)", 0x22252A)
    );

    private static final float NEUTRAL_SAT_THRESHOLD = 0.14f;
    private static final float PRIMARY_HUE_WINDOW = 0.085f; // +/- 30 degrees around dominant color family

    private ColorwayShifter() {}

    /**
     * Produces a recolored {@link Painting} copy shifted to {@code targetRgb}.
     *
     * @param source          original draft painting (never mutated)
     * @param targetRgb       24-bit target RGB color (e.g. 0x1D3557)
     * @param primaryRampOnly when true, only recolors the dominant color family (leaving contrasting logos/trim intact)
     */
    public static Painting createColorway(Painting source, int targetRgb, boolean primaryRampOnly) {
        int[] src = source.rawPixels();
        int[] out = src.clone();
        Garment garment = source.getGarment();

        float[] targetHsl = rgbToHsl((targetRgb >> 16) & 0xFF, (targetRgb >> 8) & 0xFF, targetRgb & 0xFF);
        DominantRamp dominant = analyzeDominantRamp(garment, src);

        for (Garment.Panel panel : garment.panels) {
            for (int ty = 0; ty < panel.h(); ty++) {
                for (int tx = 0; tx < panel.w(); tx++) {
                    int idx = (panel.v() + ty) * Painting.WIDTH + (panel.u() + tx);
                    int argb = src[idx];
                    int alpha = (argb >>> 24) & 0xFF;
                    if (alpha < 16) continue;

                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;
                    float[] hsl = rgbToHsl(r, g, b);

                    if (primaryRampOnly && !belongsToPrimaryRamp(hsl, dominant)) {
                        continue;
                    }

                    // Preserve each pixel's relative shading offset around the ramp's average lightness
                    float lightDelta = hsl[2] - dominant.meanLightness();
                    float anchoredBase = 0.5f * dominant.meanLightness() + 0.5f * targetHsl[2];
                    float newL = clamp01(anchoredBase + lightDelta * 0.92f);

                    float newS;
                    if (targetHsl[1] < 0.08f) {
                        // Target is an achromatic colorway (Charcoal / Slate / White) -> desaturate cleanly
                        newS = targetHsl[1] * 0.5f;
                    } else if (hsl[1] < NEUTRAL_SAT_THRESHOLD) {
                        // Source pixel was greyscale shading -> tint smoothly with target saturation
                        newS = clamp01(targetHsl[1] * 0.85f);
                    } else {
                        float satRatio = dominant.meanSaturation() > 0.05f
                                ? (hsl[1] / dominant.meanSaturation()) : 1.0f;
                        newS = clamp01(targetHsl[1] * Math.clamp(satRatio, 0.55f, 1.30f));
                    }

                    int shiftedRgb = hslToRgb(targetHsl[0], newS, newL);
                    out[idx] = (alpha << 24) | (shiftedRgb & 0xFFFFFF);
                }
            }
        }
        return new Painting(garment, out);
    }

    private record DominantRamp(boolean neutralBase, float dominantHue, float meanSaturation, float meanLightness) {}

    private static DominantRamp analyzeDominantRamp(Garment garment, int[] pixels) {
        int[] hueBins = new int[24];
        int chromaticCount = 0;
        int neutralCount = 0;
        float neutralLightSum = 0f;

        for (Garment.Panel panel : garment.panels) {
            for (int ty = 0; ty < panel.h(); ty++) {
                for (int tx = 0; tx < panel.w(); tx++) {
                    int argb = pixels[(panel.v() + ty) * Painting.WIDTH + (panel.u() + tx)];
                    if (((argb >>> 24) & 0xFF) < 128) continue;
                    float[] hsl = rgbToHsl((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
                    if (hsl[1] < NEUTRAL_SAT_THRESHOLD) {
                        neutralCount++;
                        neutralLightSum += hsl[2];
                    } else {
                        chromaticCount++;
                        int bin = Math.min(23, Math.max(0, (int) (hsl[0] * 24f)));
                        hueBins[bin]++;
                    }
                }
            }
        }

        if (chromaticCount == 0 || neutralCount > chromaticCount * 2) {
            float meanL = neutralCount > 0 ? (neutralLightSum / neutralCount) : 0.5f;
            return new DominantRamp(true, 0f, 0.0f, meanL);
        }

        int bestBin = 0;
        int bestScore = -1;
        for (int b = 0; b < 24; b++) {
            int prev = hueBins[(b + 23) % 24];
            int next = hueBins[(b + 1) % 24];
            int score = prev + hueBins[b] * 2 + next;
            if (score > bestScore) {
                bestScore = score;
                bestBin = b;
            }
        }
        float centerHue = (bestBin + 0.5f) / 24f;

        float satSum = 0f;
        float lightSum = 0f;
        int matched = 0;
        for (Garment.Panel panel : garment.panels) {
            for (int ty = 0; ty < panel.h(); ty++) {
                for (int tx = 0; tx < panel.w(); tx++) {
                    int argb = pixels[(panel.v() + ty) * Painting.WIDTH + (panel.u() + tx)];
                    if (((argb >>> 24) & 0xFF) < 128) continue;
                    float[] hsl = rgbToHsl((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
                    if (hsl[1] >= NEUTRAL_SAT_THRESHOLD && hueDistance(hsl[0], centerHue) <= PRIMARY_HUE_WINDOW) {
                        satSum += hsl[1];
                        lightSum += hsl[2];
                        matched++;
                    }
                }
            }
        }
        if (matched == 0) {
            return new DominantRamp(true, 0f, 0.5f, 0.5f);
        }
        return new DominantRamp(false, centerHue, satSum / matched, lightSum / matched);
    }

    private static boolean belongsToPrimaryRamp(float[] hsl, DominantRamp dominant) {
        if (dominant.neutralBase()) {
            return hsl[1] < NEUTRAL_SAT_THRESHOLD;
        }
        return hsl[1] >= NEUTRAL_SAT_THRESHOLD && hueDistance(hsl[0], dominant.dominantHue()) <= PRIMARY_HUE_WINDOW;
    }

    private static float hueDistance(float h1, float h2) {
        float diff = Math.abs(h1 - h2);
        return Math.min(diff, 1.0f - diff);
    }

    public static float[] rgbToHsl(int r, int g, int b) {
        float rf = r / 255f;
        float gf = g / 255f;
        float bf = b / 255f;
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float h = 0f;
        float s;
        float l = (max + min) * 0.5f;

        if (Math.abs(max - min) < 1e-6f) {
            s = 0f;
        } else {
            float d = max - min;
            s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
            if (max == rf) {
                h = (gf - bf) / d + (gf < bf ? 6f : 0f);
            } else if (max == gf) {
                h = (bf - rf) / d + 2f;
            } else {
                h = (rf - gf) / d + 4f;
            }
            h /= 6f;
        }
        return new float[]{h, clamp01(s), clamp01(l)};
    }

    public static int hslToRgb(float h, float s, float l) {
        float r, g, b;
        if (s < 1e-5f) {
            r = g = b = l;
        } else {
            float q = l < 0.5f ? l * (1f + s) : l + s - l * s;
            float p = 2f * l - q;
            r = hueToChannel(p, q, h + 1f / 3f);
            g = hueToChannel(p, q, h);
            b = hueToChannel(p, q, h - 1f / 3f);
        }
        int ri = Math.clamp(Math.round(r * 255f), 0, 255);
        int gi = Math.clamp(Math.round(g * 255f), 0, 255);
        int bi = Math.clamp(Math.round(b * 255f), 0, 255);
        return Color.HSBtoRGB(0, 0, 0) & 0 | (ri << 16) | (gi << 8) | bi;
    }

    private static float hueToChannel(float p, float q, float t) {
        if (t < 0f) t += 1f;
        if (t > 1f) t -= 1f;
        if (t < 1f / 6f) return p + (q - p) * 6f * t;
        if (t < 1f / 2f) return q;
        if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f;
        return p;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
