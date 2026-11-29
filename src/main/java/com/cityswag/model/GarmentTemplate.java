package com.cityswag.model;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

/**
 * Curated starter garment silhouettes that designers can load onto their canvas
 * before customizing pixel-by-pixel.
 */
public enum GarmentTemplate {
    BLANK_HELMET("Blank Headwear", GarmentSlot.HELMET, Material.PAPER, "Start with a completely empty headwear canvas."),
    BEANIE("Knit Beanie", GarmentSlot.HELMET, Material.WHITE_WOOL, "Cozy cuffed beanie silhouette."),
    CAP("Streetwear Cap", GarmentSlot.HELMET, Material.LEATHER_HELMET, "Classic baseball cap base."),

    BLANK_TOP("Blank Top", GarmentSlot.CHESTPLATE, Material.PAPER, "Start with a completely empty top canvas."),
    TSHIRT("T-Shirt", GarmentSlot.CHESTPLATE, Material.WHITE_CARPET, "Short-sleeve crewneck tee."),
    HOODIE("Pullover Hoodie", GarmentSlot.CHESTPLATE, Material.LEATHER_CHESTPLATE, "Full-sleeve hoodie with front pocket and cuffs."),
    VARSITY_JACKET("Varsity Jacket", GarmentSlot.CHESTPLATE, Material.RED_WOOL, "Contrast-sleeve varsity jacket with collar trim."),

    BLANK_BOTTOMS("Blank Bottoms", GarmentSlot.LEGGINGS, Material.PAPER, "Start with a completely empty bottoms canvas."),
    JEANS("Denim Jeans", GarmentSlot.LEGGINGS, Material.LEATHER_LEGGINGS, "Full-length jeans with waistband and subtle shading."),
    SHORTS("Street Shorts", GarmentSlot.LEGGINGS, Material.LIGHT_BLUE_WOOL, "Knee-length athletic/streetwear shorts."),

    BLANK_FOOTWEAR("Blank Footwear", GarmentSlot.BOOTS, Material.PAPER, "Start with a completely empty footwear canvas."),
    SNEAKERS("High-Top Sneakers", GarmentSlot.BOOTS, Material.LEATHER_BOOTS, "Sneakers with white sole and laces."),
    BOOTS("Combat Boots", GarmentSlot.BOOTS, Material.BLACK_WOOL, "Sturdy ankle-high boots.");

    public static final int TEX_WIDTH = 64;
    public static final int TEX_HEIGHT = 32;

    private final String displayName;
    private final GarmentSlot slot;
    private final Material icon;
    private final String description;

    GarmentTemplate(String displayName, GarmentSlot slot, Material icon, String description) {
        this.displayName = displayName;
        this.slot = slot;
        this.icon = icon;
        this.description = description;
    }

    public String getDisplayName() {
        return displayName;
    }

    public GarmentSlot getSlot() {
        return slot;
    }

    public Material getIcon() {
        return icon;
    }

    public String getDescription() {
        return description;
    }

    public static List<GarmentTemplate> forSlot(GarmentSlot slot) {
        return Arrays.stream(values()).filter(t -> t.slot == slot).toList();
    }

    /**
     * Generates a 64x32 ARGB pixel buffer pre-painted with this template's silhouette.
     */
    public int[] generatePixels() {
        int[] px = new int[TEX_WIDTH * TEX_HEIGHT];
        switch (this) {
            case BLANK_HELMET, BLANK_TOP, BLANK_BOTTOMS, BLANK_FOOTWEAR -> {
                // Transparent canvas
            }
            case BEANIE -> {
                int main = 0xFF3A4A5E;
                int cuff = 0xFF2B3848;
                fillRect(px, 8, 0, 8, 8, main);   // top
                fillRect(px, 0, 8, 32, 4, main);  // upper band around head
                fillRect(px, 0, 12, 32, 2, cuff); // ribbed cuff
            }
            case CAP -> {
                int crown = 0xFF222222;
                int visor = 0xFF151515;
                fillRect(px, 8, 0, 8, 8, crown);
                fillRect(px, 0, 8, 32, 4, crown);
                fillRect(px, 8, 12, 8, 2, visor); // front visor accent
            }
            case TSHIRT -> {
                int base = 0xFFF2F2F2;
                int collar = 0xFFD9D9D9;
                fillRect(px, 16, 20, 24, 12, base); // full torso wrap
                fillRect(px, 20, 16, 8, 4, base);   // shoulders
                // Crewneck cutout + rib
                fillRect(px, 22, 20, 4, 1, 0x00000000);
                fillRect(px, 21, 20, 1, 2, collar);
                fillRect(px, 26, 20, 1, 2, collar);
                fillRect(px, 22, 21, 4, 1, collar);
                // Short sleeves (upper 5px of arm)
                fillRect(px, 40, 20, 16, 5, base);
                fillRect(px, 44, 16, 4, 4, base);
            }
            case HOODIE -> {
                int body = 0xFF2E3440;
                int accent = 0xFF3B4252;
                int cuff = 0xFF242933;
                int string = 0xFFE5E9F0;
                fillRect(px, 16, 20, 24, 12, body);
                fillRect(px, 20, 16, 8, 4, body);
                // Front kangaroo pocket
                fillRect(px, 21, 27, 6, 3, accent);
                // Bottom hem
                fillRect(px, 16, 30, 24, 2, cuff);
                // Drawstrings
                fillRect(px, 22, 21, 1, 4, string);
                fillRect(px, 25, 21, 1, 4, string);
                // Full sleeves + ribbed cuffs
                fillRect(px, 40, 20, 16, 10, body);
                fillRect(px, 40, 30, 16, 2, cuff);
                fillRect(px, 44, 16, 4, 4, body);
            }
            case VARSITY_JACKET -> {
                int crimson = 0xFF9B1B30;
                int cream = 0xFFF3EFE6;
                int trim = 0xFF1F1F1F;
                fillRect(px, 16, 20, 24, 12, crimson);
                fillRect(px, 20, 16, 8, 4, crimson);
                // Center button placket
                fillRect(px, 23, 20, 2, 12, cream);
                // Striped hem
                fillRect(px, 16, 30, 24, 2, trim);
                fillRect(px, 16, 30, 24, 1, cream);
                // Cream sleeves with trim cuffs
                fillRect(px, 40, 20, 16, 10, cream);
                fillRect(px, 40, 30, 16, 2, trim);
                fillRect(px, 44, 16, 4, 4, cream);
            }
            case JEANS -> {
                int denim = 0xFF3B5998;
                int seam = 0xFF2F477A;
                int belt = 0xFF3E2723;
                fillRect(px, 16, 27, 24, 5, denim);
                fillRect(px, 16, 27, 24, 1, belt);
                fillRect(px, 0, 20, 16, 12, denim);
                fillRect(px, 4, 16, 4, 4, denim);
                // Side seam highlight
                fillRect(px, 1, 20, 1, 12, seam);
                fillRect(px, 0, 31, 16, 1, seam);
            }
            case SHORTS -> {
                int cloth = 0xFF4C566A;
                int stripe = 0xFFECEFF4;
                fillRect(px, 16, 27, 24, 5, cloth);
                fillRect(px, 0, 20, 16, 6, cloth);
                fillRect(px, 4, 16, 4, 4, cloth);
                fillRect(px, 1, 20, 1, 6, stripe); // athletic side stripe
            }
            case SNEAKERS -> {
                int upper = 0xFFD9383A;
                int sole = 0xFFF5F5F5;
                int laces = 0xFFFFFFFF;
                fillRect(px, 0, 26, 16, 4, upper);
                fillRect(px, 0, 30, 16, 2, sole);
                fillRect(px, 8, 16, 4, 4, sole);
                // Laces on front
                fillRect(px, 5, 26, 2, 1, laces);
                fillRect(px, 5, 28, 2, 1, laces);
            }
            case BOOTS -> {
                int leather = 0xFF2B2118;
                int sole = 0xFF141414;
                fillRect(px, 0, 25, 16, 5, leather);
                fillRect(px, 0, 30, 16, 2, sole);
                fillRect(px, 8, 16, 4, 4, sole);
            }
        }
        return px;
    }

    private static void fillRect(int[] px, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            int py = y + dy;
            if (py < 0 || py >= TEX_HEIGHT) continue;
            for (int dx = 0; dx < w; dx++) {
                int pxX = x + dx;
                if (pxX < 0 || pxX >= TEX_WIDTH) continue;
                px[py * TEX_WIDTH + pxX] = argb;
            }
        }
    }
}
