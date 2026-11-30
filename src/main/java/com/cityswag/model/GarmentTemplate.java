package com.cityswag.model;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

/**
 * Curated starter garment presets across all 4 wearable slots.
 * Every preset paints Front, Back, Sides, and Sleeves/Legs cleanly so the
 * 3D mannequin looks complete from every angle right away.
 */
public enum GarmentTemplate {
    // Headwear
    BEANIE("Knit Beanie", GarmentSlot.HELMET, Material.BLUE_WOOL, "Cuffed knit beanie with ribbed trim."),
    CAP("Streetwear Cap", GarmentSlot.HELMET, Material.LEATHER_HELMET, "Structured cap with contrast front brim."),
    BUCKET_HAT("Bucket Hat", GarmentSlot.HELMET, Material.YELLOW_WOOL, "Relaxed bucket hat with stitched band."),

    // Tops
    TSHIRT("Crewneck T-Shirt", GarmentSlot.CHESTPLATE, Material.WHITE_WOOL, "Classic short-sleeve crewneck tee."),
    HOODIE("Pullover Hoodie", GarmentSlot.CHESTPLATE, Material.LEATHER_CHESTPLATE, "Full-sleeve hoodie with front pocket, drawstrings, and ribbed cuffs."),
    VARSITY_JACKET("Varsity Jacket", GarmentSlot.CHESTPLATE, Material.RED_WOOL, "Contrast-sleeve varsity jacket with snap placket and striped hem."),
    DRESS_SHIRT("Button-Up Shirt", GarmentSlot.CHESTPLATE, Material.LIGHT_BLUE_WOOL, "Tailored collared shirt with front button line."),

    // Bottoms
    JEANS("Denim Jeans", GarmentSlot.LEGGINGS, Material.LEATHER_LEGGINGS, "Full-length denim jeans with belt waistband and side seams."),
    CARGO_PANTS("Cargo Pants", GarmentSlot.LEGGINGS, Material.GREEN_WOOL, "Utility cargo pants with side thigh pockets."),
    SHORTS("Street Shorts", GarmentSlot.LEGGINGS, Material.GRAY_WOOL, "Knee-length athletic shorts with side stripe."),

    // Footwear
    SNEAKERS("High-Top Sneakers", GarmentSlot.BOOTS, Material.LEATHER_BOOTS, "High-top sneakers with white midsole and front laces."),
    BOOTS("Combat Boots", GarmentSlot.BOOTS, Material.BLACK_WOOL, "Sturdy ankle-high boots with heavy tread sole.");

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

    public String getDisplayName() { return displayName; }
    public GarmentSlot getSlot() { return slot; }
    public Material getIcon() { return icon; }
    public String getDescription() { return description; }

    public static List<GarmentTemplate> forSlot(GarmentSlot slot) {
        return Arrays.stream(values()).filter(t -> t.slot == slot).toList();
    }

    /**
     * Generates a 64x32 ARGB pixel buffer pre-painted with this preset's silhouette.
     */
    public int[] generatePixels() {
        int[] px = new int[TEX_WIDTH * TEX_HEIGHT];
        switch (this) {
            case BEANIE -> {
                int main = 0xFF3A4A5E;
                int cuff = 0xFF283444;
                fillRect(px, 8, 0, 8, 8, main);    // top of head
                fillRect(px, 0, 8, 32, 2, main);   // upper crown (rows 0-1)
                fillRect(px, 0, 10, 32, 1, cuff);  // ribbed cuff above eyes (row 2; rows 3-7 face stays open)
            }
            case CAP -> {
                int crown = 0xFF23262E;
                int visor = 0xFF15171D;
                int accent = 0xFFEF4444;
                fillRect(px, 8, 0, 8, 8, crown);
                fillRect(px, 0, 8, 32, 2, crown);  // rows 0-1
                fillRect(px, 8, 10, 8, 1, visor);  // front brim above eyes (row 2)
                fillRect(px, 11, 8, 2, 2, accent); // small front emblem
            }
            case BUCKET_HAT -> {
                int canvas = 0xFFD6C29F;
                int band = 0xFF4D5D3B;
                int brim = 0xFFC2AE8B;
                fillRect(px, 8, 0, 8, 8, canvas);
                fillRect(px, 0, 8, 32, 1, canvas); // row 0
                fillRect(px, 0, 9, 32, 1, band);   // row 1 band
                fillRect(px, 0, 10, 32, 1, brim);  // row 2 brim above eyes
            }
            case TSHIRT -> {
                int base = 0xFFF2F2F2;
                int collar = 0xFFD4D7DD;
                fillRect(px, 16, 20, 24, 12, base);
                fillRect(px, 20, 16, 8, 4, base);
                fillRect(px, 22, 20, 4, 1, 0x00000000);
                fillRect(px, 21, 20, 1, 2, collar);
                fillRect(px, 26, 20, 1, 2, collar);
                fillRect(px, 22, 21, 4, 1, collar);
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
                fillRect(px, 21, 27, 6, 3, accent);
                fillRect(px, 16, 30, 24, 2, cuff);
                fillRect(px, 22, 21, 1, 4, string);
                fillRect(px, 25, 21, 1, 4, string);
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
                fillRect(px, 23, 20, 2, 12, cream);
                fillRect(px, 16, 30, 24, 2, trim);
                fillRect(px, 16, 30, 24, 1, cream);
                fillRect(px, 40, 20, 16, 10, cream);
                fillRect(px, 40, 30, 16, 2, trim);
                fillRect(px, 44, 16, 4, 4, cream);
            }
            case DRESS_SHIRT -> {
                int cloth = 0xFFCBDFF2;
                int collar = 0xFFE8F1FA;
                int button = 0xFF334155;
                fillRect(px, 16, 20, 24, 12, cloth);
                fillRect(px, 20, 16, 8, 4, cloth);
                fillRect(px, 21, 20, 6, 2, collar);
                fillRect(px, 23, 22, 2, 10, collar);
                fillRect(px, 24, 23, 1, 1, button);
                fillRect(px, 24, 26, 1, 1, button);
                fillRect(px, 24, 29, 1, 1, button);
                fillRect(px, 40, 20, 16, 11, cloth);
                fillRect(px, 40, 30, 16, 2, collar);
                fillRect(px, 44, 16, 4, 4, cloth);
            }
            case JEANS -> {
                int denim = 0xFF3B5998;
                int seam = 0xFF2F477A;
                int belt = 0xFF3E2723;
                int buckle = 0xFFD4AF37;
                fillRect(px, 16, 27, 24, 5, denim);
                fillRect(px, 16, 27, 24, 1, belt);
                fillRect(px, 23, 27, 2, 1, buckle);
                fillRect(px, 0, 20, 16, 12, denim);
                fillRect(px, 4, 16, 4, 4, denim);
                fillRect(px, 1, 20, 1, 12, seam);
                fillRect(px, 0, 31, 16, 1, seam);
            }
            case CARGO_PANTS -> {
                int olive = 0xFF4D5D3B;
                int pocket = 0xFF3D4A2E;
                int belt = 0xFF22252A;
                fillRect(px, 16, 27, 24, 5, olive);
                fillRect(px, 16, 27, 24, 1, belt);
                fillRect(px, 0, 20, 16, 12, olive);
                fillRect(px, 4, 16, 4, 4, olive);
                fillRect(px, 0, 24, 3, 4, pocket); // outer thigh cargo pocket
                fillRect(px, 0, 30, 16, 2, pocket);
            }
            case SHORTS -> {
                int cloth = 0xFF4C566A;
                int stripe = 0xFFECEFF4;
                fillRect(px, 16, 27, 24, 5, cloth);
                fillRect(px, 0, 20, 16, 6, cloth);
                fillRect(px, 4, 16, 4, 4, cloth);
                fillRect(px, 1, 20, 1, 6, stripe);
            }
            case SNEAKERS -> {
                int upper = 0xFFD9383A;
                int sole = 0xFFF5F5F5;
                int laces = 0xFFFFFFFF;
                fillRect(px, 0, 26, 16, 4, upper);
                fillRect(px, 0, 30, 16, 2, sole);
                fillRect(px, 8, 16, 4, 4, sole);
                fillRect(px, 5, 26, 2, 1, laces);
                fillRect(px, 5, 28, 2, 1, laces);
            }
            case BOOTS -> {
                int leather = 0xFF2B2118;
                int sole = 0xFF141414;
                int trim = 0xFF4A3728;
                fillRect(px, 0, 25, 16, 5, leather);
                fillRect(px, 0, 25, 16, 1, trim);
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
