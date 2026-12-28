package com.cityswag.designs;

import java.util.Arrays;
import java.util.List;

/**
 * Starter clothing silhouettes for the Loom Atelier so players never start from a solid white box
 * covering their face, forearms, or shins unless they want to.
 */
public enum Preset {

    // ---- HATS (leave face rows y=11..15 completely transparent so eyes & mouth show!) ----
    BEANIE(Garment.HAT, "Knit Beanie", 0xFFC0392B, "Ribbed cuff beanie sitting cleanly above the eyes.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFFC0392B); // Top crown
            // Wrap-around crown (rows 8..9) + ribbed cuff (row 10) across Right(0..7), Front(8..15), Left(16..23), Back(24..31)
            fill(px, 0, 8, 32, 2, 0xFFC0392B);
            for (int x = 0; x < 32; x++) {
                set(px, x, 10, (x % 2 == 0) ? 0xFF922B21 : 0xFFD98880);
            }
            // Back ear-cover drop on row 11 for sides/back only (keep front 8..15 open for eyebrows/eyes)
            fill(px, 0, 11, 2, 1, 0xFF922B21);
            fill(px, 22, 11, 10, 1, 0xFF922B21);
        }
    },
    BASEBALL_CAP(Garment.HAT, "Baseball Cap", 0xFF1F3A5F, "Structured crown with front visor brim.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFF1F3A5F);
            set(px, 11, 3, 0xFFF4F6F7); // Top button
            set(px, 12, 3, 0xFFF4F6F7);
            fill(px, 0, 8, 32, 2, 0xFF1F3A5F);
            // Front visor brim + white front logo patch
            fill(px, 11, 8, 2, 2, 0xFFF4F6F7);
            fill(px, 8, 10, 8, 1, 0xFF152740);
            // Side & back band with snapback cutout
            fill(px, 0, 10, 8, 1, 0xFF1F3A5F);
            fill(px, 16, 10, 8, 1, 0xFF1F3A5F);
            fill(px, 24, 10, 3, 1, 0xFF1F3A5F);
            fill(px, 29, 10, 3, 1, 0xFF1F3A5F);
        }
    },
    BUCKET_HAT(Garment.HAT, "Bucket Hat", 0xFFD4AC6E, "Canvas bucket crown with wrap-around shade brim.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFFD4AC6E);
            fill(px, 0, 8, 32, 1, 0xFFD4AC6E);
            fill(px, 0, 9, 32, 1, 0xFF9C640C); // Contrast hatband
            fill(px, 0, 10, 32, 1, 0xFFC29B5C); // Brim above eyes
        }
    },
    CLEAR_HAT(Garment.HAT, "Clear Hat Canvas", 0xFF95A5A6, "Empty transparent hat canvas with faint face guide.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- SHIRTS ----
    TSHIRT(Garment.SHIRT, "Crewneck T-Shirt", 0xFFF2F3F4, "Short-sleeve tee leaving forearms bare.") {
        @Override
        protected void draw(int[] px) {
            // Torso (R:16..19, Front:20..27, L:28..31, Back:32..39, rows 20..31) + Neck(20..27, 16..19)
            fill(px, 20, 16, 8, 4, 0xFFD5D8DC);
            fill(px, 16, 20, 24, 12, 0xFFF2F3F4);
            // Collar V cutout & bottom hem
            fill(px, 22, 20, 4, 1, 0xFFD5D8DC);
            set(px, 23, 20, 0); // Open collar notch showing neck skin
            set(px, 24, 20, 0);
            fill(px, 16, 31, 24, 1, 0xFFD5D8DC);
            // Short sleeves (top 5 rows of arm 20..24; rows 25..31 stay transparent bare forearms!)
            fill(px, 44, 16, 4, 4, 0xFFF2F3F4); // Shoulder top
            fill(px, 40, 20, 16, 4, 0xFFF2F3F4);
            fill(px, 40, 24, 16, 1, 0xFFD5D8DC); // Sleeve cuff
        }
    },
    HOODIE(Garment.SHIRT, "Pullover Hoodie", 0xFF2C3E50, "Long-sleeve hoodie with front pocket and drawstrings.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 20, 16, 8, 4, 0xFF1F2D3A);
            fill(px, 16, 20, 24, 12, 0xFF2C3E50);
            fill(px, 16, 31, 24, 1, 0xFF1B2631); // Ribbed waist
            // Drawstrings
            fill(px, 22, 21, 1, 3, 0xFFECF0F1);
            fill(px, 25, 21, 1, 3, 0xFFECF0F1);
            // Kangaroo pocket on front
            fill(px, 21, 27, 6, 4, 0xFF243342);
            // Draped hood on upper back
            fill(px, 33, 20, 6, 4, 0xFF1F2D3A);
            // Full long sleeves
            fill(px, 44, 16, 4, 4, 0xFF2C3E50);
            fill(px, 40, 20, 16, 11, 0xFF2C3E50);
            fill(px, 40, 31, 16, 1, 0xFF1B2631);
        }
    },
    JACKET(Garment.SHIRT, "Varsity Jacket", 0xFF7B241C, "Open-front jacket with cream sleeves and striped cuffs.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 20, 16, 8, 4, 0xFF641E16);
            fill(px, 16, 20, 24, 11, 0xFF7B241C);
            // Inner dark tee visible down center front + silver snap buttons
            fill(px, 23, 20, 2, 11, 0xFF212F3D);
            for (int y = 21; y <= 29; y += 2) {
                set(px, 22, y, 0xFFECF0F1);
            }
            fill(px, 16, 31, 24, 1, 0xFFF5EEF8); // Striped waist trim
            // Cream contrast sleeves
            fill(px, 44, 16, 4, 4, 0xFFF2F4F4);
            fill(px, 40, 20, 16, 11, 0xFFF2F4F4);
            fill(px, 40, 31, 16, 1, 0xFF7B241C);
        }
    },
    CLEAR_SHIRT(Garment.SHIRT, "Clear Shirt Canvas", 0xFF95A5A6, "Empty transparent shirt canvas with torso/arm guide.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- PANTS ----
    SHORTS(Garment.PANTS, "Street Shorts", 0xFF2E4053, "Belted knee-length shorts leaving lower legs bare.") {
        @Override
        protected void draw(int[] px) {
            // Waistband (16..39, rows 27..31)
            fill(px, 16, 27, 24, 1, 0xFF1C2833);
            set(px, 23, 27, 0xFFD4AC0D); // Belt buckle
            set(px, 24, 27, 0xFFD4AC0D);
            fill(px, 16, 28, 24, 4, 0xFF2E4053);
            // Upper legs only (0..15, rows 20..24; rows 25..31 stay transparent bare skin!)
            fill(px, 0, 20, 16, 4, 0xFF2E4053);
            fill(px, 0, 24, 16, 1, 0xFF212F3D);
        }
    },
    JEANS(Garment.PANTS, "Denim Jeans", 0xFF2874A6, "Classic blue jeans with leather belt and rolled cuffs.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 16, 27, 24, 1, 0xFF6E2C00); // Brown leather belt
            set(px, 23, 27, 0xFFF4D03F);
            set(px, 24, 27, 0xFFF4D03F);
            fill(px, 16, 28, 24, 4, 0xFF2874A6);
            // Back pockets
            fill(px, 33, 29, 2, 2, 0xFF1B4F72);
            fill(px, 37, 29, 2, 2, 0xFF1B4F72);
            // Full legs + rolled cuff
            fill(px, 0, 20, 16, 11, 0xFF2874A6);
            fill(px, 0, 31, 16, 1, 0xFF85C1E9);
        }
    },
    CARGO_PANTS(Garment.PANTS, "Cargo Pants", 0xFF4A5D23, "Olive tactical cargos with side thigh pockets.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 16, 27, 24, 1, 0xFF2C3517);
            fill(px, 16, 28, 24, 4, 0xFF4A5D23);
            fill(px, 0, 20, 16, 12, 0xFF4A5D23);
            // Outer thigh cargo pocket (OUT is u=0..3)
            fill(px, 1, 23, 2, 4, 0xFF364519);
            fill(px, 0, 31, 16, 1, 0xFF364519);
        }
    },
    CLEAR_PANTS(Garment.PANTS, "Clear Pants Canvas", 0xFF95A5A6, "Empty transparent pants canvas with leg/waist guide.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- BOOTS (u=0..15, v=25..31, plus SOLE at u=8..11, v=16..19) ----
    SNEAKERS(Garment.BOOTS, "Low-Top Sneakers", 0xFFE74C3C, "Low-cut streetwear sneakers with white rubber sole.") {
        @Override
        protected void draw(int[] px) {
            // Rows 25..27 left transparent so ankles/socks show; shoe sits on rows 28..31
            fill(px, 0, 28, 16, 3, 0xFFE74C3C);
            fill(px, 4, 28, 4, 1, 0xFFECF0F1); // White laces
            fill(px, 4, 30, 4, 1, 0xFFECF0F1); // Toe cap
            fill(px, 0, 31, 16, 1, 0xFFF8F9F9); // White midsole
            fill(px, 8, 16, 4, 4, 0xFF2C3E50);  // Treaded sole
        }
    },
    HIGH_TOPS(Garment.BOOTS, "Retro High-Tops", 0xFF2980B9, "Ankle-high court shoes with contrast side stripe.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 0, 26, 16, 5, 0xFF2980B9);
            fill(px, 0, 26, 16, 1, 0xFF1F618D); // Padded collar
            fill(px, 5, 27, 2, 3, 0xFFFDFEFE);  // Laces
            fill(px, 1, 28, 2, 2, 0xFFFDFEFE);  // Outer side accent
            fill(px, 0, 31, 16, 1, 0xFFFDFEFE); // Rubber sole
            fill(px, 8, 16, 4, 4, 0xFF1B2631);
        }
    },
    COMBAT_BOOTS(Garment.BOOTS, "Combat Boots", 0xFF212121, "Tall dark leather laced boots with heavy lugged soles.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 0, 25, 16, 6, 0xFF2B2B2B);
            for (int y = 26; y <= 29; y++) {
                set(px, 5, y, 0xFF616A6B);
                set(px, 6, y, 0xFF616A6B);
            }
            fill(px, 0, 31, 16, 1, 0xFF141414);
            fill(px, 8, 16, 4, 4, 0xFF141414);
        }
    },
    CLEAR_BOOTS(Garment.BOOTS, "Clear Boots Canvas", 0xFF95A5A6, "Empty transparent boots canvas with lower-leg guide.") {
        @Override
        protected void draw(int[] px) {}
    };

    private final Garment garment;
    private final String title;
    private final int iconArgb;
    private final String description;

    Preset(Garment garment, String title, int iconArgb, String description) {
        this.garment = garment;
        this.title = title;
        this.iconArgb = iconArgb;
        this.description = description;
    }

    public Garment garment() { return garment; }
    public String title() { return title; }
    public int iconRgb() { return iconArgb & 0xFFFFFF; }
    public String description() { return description; }

    protected abstract void draw(int[] px);

    public int[] createPixels() {
        int[] px = new int[64 * 32];
        draw(px);
        return px;
    }

    public static List<Preset> forGarment(Garment garment) {
        return Arrays.stream(values()).filter(p -> p.garment == garment).toList();
    }

    public static Preset defaultFor(Garment garment) {
        return switch (garment) {
            case HAT -> BEANIE;
            case SHIRT -> TSHIRT;
            case PANTS -> JEANS;
            case BOOTS -> SNEAKERS;
        };
    }

    private static void fill(int[] px, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                set(px, x + dx, y + dy, argb);
            }
        }
    }

    private static void set(int[] px, int x, int y, int argb) {
        if (x >= 0 && x < 64 && y >= 0 && y < 32) {
            px[y * 64 + x] = argb;
        }
    }
}
