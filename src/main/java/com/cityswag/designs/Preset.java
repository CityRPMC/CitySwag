package com.cityswag.designs;

import java.util.Arrays;
import java.util.List;

/**
 * Starter clothing templates for the Loom menu.
 */
public enum Preset {

    // ---- HATS (leave face rows y=11..15 transparent so eyes & mouth show) ----
    BEANIE(Garment.HAT, "Beanie", 0xFFC0392B, "Knit beanie above the eyes.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFFC0392B);
            fill(px, 0, 8, 32, 2, 0xFFC0392B);
            for (int x = 0; x < 32; x++) {
                set(px, x, 10, (x % 2 == 0) ? 0xFF922B21 : 0xFFD98880);
            }
            fill(px, 0, 11, 2, 1, 0xFF922B21);
            fill(px, 22, 11, 10, 1, 0xFF922B21);
        }
    },
    BASEBALL_CAP(Garment.HAT, "Baseball Cap", 0xFF1F3A5F, "Cap with a front brim.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFF1F3A5F);
            set(px, 11, 3, 0xFFF4F6F7);
            set(px, 12, 3, 0xFFF4F6F7);
            fill(px, 0, 8, 32, 2, 0xFF1F3A5F);
            fill(px, 11, 8, 2, 2, 0xFFF4F6F7);
            fill(px, 8, 10, 8, 1, 0xFF152740);
            fill(px, 0, 10, 8, 1, 0xFF1F3A5F);
            fill(px, 16, 10, 8, 1, 0xFF1F3A5F);
            fill(px, 24, 10, 3, 1, 0xFF1F3A5F);
            fill(px, 29, 10, 3, 1, 0xFF1F3A5F);
        }
    },
    BUCKET_HAT(Garment.HAT, "Bucket Hat", 0xFFD4AC6E, "Bucket hat with a full brim.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 8, 0, 8, 8, 0xFFD4AC6E);
            fill(px, 0, 8, 32, 1, 0xFFD4AC6E);
            fill(px, 0, 9, 32, 1, 0xFF9C640C);
            fill(px, 0, 10, 32, 1, 0xFFC29B5C);
        }
    },
    CLEAR_HAT(Garment.HAT, "Blank Hat", 0xFF95A5A6, "Empty hat canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- SHIRTS ----
    TSHIRT(Garment.SHIRT, "T-Shirt", 0xFFF2F3F4, "Short-sleeve shirt.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 20, 16, 8, 4, 0xFFD5D8DC);
            fill(px, 16, 20, 24, 12, 0xFFF2F3F4);
            fill(px, 22, 20, 4, 1, 0xFFD5D8DC);
            set(px, 23, 20, 0);
            set(px, 24, 20, 0);
            fill(px, 16, 31, 24, 1, 0xFFD5D8DC);
            fill(px, 44, 16, 4, 4, 0xFFF2F3F4);
            fill(px, 40, 20, 16, 4, 0xFFF2F3F4);
            fill(px, 40, 24, 16, 1, 0xFFD5D8DC);
        }
    },
    HOODIE(Garment.SHIRT, "Hoodie", 0xFF2C3E50, "Long-sleeve hoodie with front pocket.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 20, 16, 8, 4, 0xFF1F2D3A);
            fill(px, 16, 20, 24, 12, 0xFF2C3E50);
            fill(px, 16, 31, 24, 1, 0xFF1B2631);
            fill(px, 22, 21, 1, 3, 0xFFECF0F1);
            fill(px, 25, 21, 1, 3, 0xFFECF0F1);
            fill(px, 21, 27, 6, 4, 0xFF243342);
            fill(px, 33, 20, 6, 4, 0xFF1F2D3A);
            fill(px, 44, 16, 4, 4, 0xFF2C3E50);
            fill(px, 40, 20, 16, 11, 0xFF2C3E50);
            fill(px, 40, 31, 16, 1, 0xFF1B2631);
        }
    },
    JACKET(Garment.SHIRT, "Varsity Jacket", 0xFF7B241C, "Jacket with white sleeves.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 20, 16, 8, 4, 0xFF641E16);
            fill(px, 16, 20, 24, 11, 0xFF7B241C);
            fill(px, 23, 20, 2, 11, 0xFF212F3D);
            for (int y = 21; y <= 29; y += 2) {
                set(px, 22, y, 0xFFECF0F1);
            }
            fill(px, 16, 31, 24, 1, 0xFFF5EEF8);
            fill(px, 44, 16, 4, 4, 0xFFF2F4F4);
            fill(px, 40, 20, 16, 11, 0xFFF2F4F4);
            fill(px, 40, 31, 16, 1, 0xFF7B241C);
        }
    },
    CLEAR_SHIRT(Garment.SHIRT, "Blank Shirt", 0xFF95A5A6, "Empty shirt canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- PANTS ----
    SHORTS(Garment.PANTS, "Shorts", 0xFF2E4053, "Knee-length shorts.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 16, 27, 24, 1, 0xFF1C2833);
            set(px, 23, 27, 0xFFD4AC0D);
            set(px, 24, 27, 0xFFD4AC0D);
            fill(px, 16, 28, 24, 4, 0xFF2E4053);
            fill(px, 0, 20, 16, 4, 0xFF2E4053);
            fill(px, 0, 24, 16, 1, 0xFF212F3D);
        }
    },
    JEANS(Garment.PANTS, "Jeans", 0xFF2874A6, "Blue jeans with a belt.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 16, 27, 24, 1, 0xFF6E2C00);
            set(px, 23, 27, 0xFFF4D03F);
            set(px, 24, 27, 0xFFF4D03F);
            fill(px, 16, 28, 24, 4, 0xFF2874A6);
            fill(px, 33, 29, 2, 2, 0xFF1B4F72);
            fill(px, 37, 29, 2, 2, 0xFF1B4F72);
            fill(px, 0, 20, 16, 11, 0xFF2874A6);
            fill(px, 0, 31, 16, 1, 0xFF85C1E9);
        }
    },
    CARGO_PANTS(Garment.PANTS, "Cargo Pants", 0xFF4A5D23, "Olive cargo pants.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 16, 27, 24, 1, 0xFF2C3517);
            fill(px, 16, 28, 24, 4, 0xFF4A5D23);
            fill(px, 0, 20, 16, 12, 0xFF4A5D23);
            fill(px, 1, 23, 2, 4, 0xFF364519);
            fill(px, 0, 31, 16, 1, 0xFF364519);
        }
    },
    CLEAR_PANTS(Garment.PANTS, "Blank Pants", 0xFF95A5A6, "Empty pants canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- BOOTS ----
    SNEAKERS(Garment.BOOTS, "Sneakers", 0xFFE74C3C, "Low-top sneakers.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 0, 28, 16, 3, 0xFFE74C3C);
            fill(px, 4, 28, 4, 1, 0xFFECF0F1);
            fill(px, 4, 30, 4, 1, 0xFFECF0F1);
            fill(px, 0, 31, 16, 1, 0xFFF8F9F9);
            fill(px, 8, 16, 4, 4, 0xFF2C3E50);
        }
    },
    HIGH_TOPS(Garment.BOOTS, "High-Tops", 0xFF2980B9, "High-top sneakers.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 0, 26, 16, 5, 0xFF2980B9);
            fill(px, 0, 26, 16, 1, 0xFF1F618D);
            fill(px, 5, 27, 2, 3, 0xFFFDFEFE);
            fill(px, 1, 28, 2, 2, 0xFFFDFEFE);
            fill(px, 0, 31, 16, 1, 0xFFFDFEFE);
            fill(px, 8, 16, 4, 4, 0xFF1B2631);
        }
    },
    COMBAT_BOOTS(Garment.BOOTS, "Boots", 0xFF212121, "Black lace-up boots.") {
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
    CLEAR_BOOTS(Garment.BOOTS, "Blank Boots", 0xFF95A5A6, "Empty boots canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- EYEWEAR (FACE 16x16) ----
    AVIATOR_SHADES(Garment.FACE, "Aviator Shades", 0xFFD4AF37, "Gold-frame aviator sunglasses.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 1, 5, 14, 1, 0xFFD4AF37);
            fill(px, 2, 6, 5, 4, 0xFF1A252F);
            fill(px, 9, 6, 5, 4, 0xFF1A252F);
            set(px, 3, 7, 0xFF5DADE2);
            set(px, 10, 7, 0xFF5DADE2);
            fill(px, 7, 6, 2, 1, 0xFFD4AF37);
            set(px, 1, 6, 0xFFB7950B);
            set(px, 14, 6, 0xFFB7950B);
        }
    },
    DARK_SHADES(Garment.FACE, "Dark Shades", 0xFF1C1C1C, "Squared dark sunglasses.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 1, 6, 14, 1, 0xFF111111);
            fill(px, 2, 7, 5, 3, 0xFF212121);
            fill(px, 9, 7, 5, 3, 0xFF212121);
            set(px, 3, 7, 0xFF7F8C8D);
            set(px, 10, 7, 0xFF7F8C8D);
        }
    },
    CLEAR_FACE(Garment.FACE, "Blank Eyewear", 0xFF95A5A6, "Empty 16x16 eyewear canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- NECK (16x16) ----
    CUBAN_CHAIN(Garment.NECK, "Cuban Link Chain", 0xFFF4D03F, "Thick gold link chain.") {
        @Override
        protected void draw(int[] px) {
            int[][] pts = {{4,2},{3,3},{3,5},{4,7},{5,9},{6,10},{7,11},{8,11},{9,10},{10,9},{11,7},{12,5},{12,3},{11,2}};
            for (int i = 0; i < pts.length; i++) {
                int c = (i % 2 == 0) ? 0xFFF4D03F : 0xFFD4AC0D;
                fill(px, pts[i][0], pts[i][1], 2, 2, c);
            }
            set(px, 7, 11, 0xFFFEF9E7);
            set(px, 8, 11, 0xFFFEF9E7);
        }
    },
    DIAMOND_PENDANT(Garment.NECK, "Diamond Pendant", 0xFF5DADE2, "Chain with a central gem pendant.") {
        @Override
        protected void draw(int[] px) {
            for (int i = 0; i < 6; i++) {
                fill(px, 3 + (i / 2), 2 + i, 2, 1, 0xFFD5D8DC);
                fill(px, 11 - (i / 2), 2 + i, 2, 1, 0xFFD5D8DC);
            }
            fill(px, 5, 8, 6, 6, 0xFFD4AF37);
            fill(px, 6, 9, 4, 4, 0xFF5DADE2);
            fill(px, 6, 9, 2, 2, 0xFFEBF5FB);
        }
    },
    SILK_TIE(Garment.NECK, "Silk Tie", 0xFF922B21, "Classic formal tie.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 5, 1, 6, 2, 0xFF7B241C);
            fill(px, 6, 3, 4, 2, 0xFF922B21);
            fill(px, 6, 5, 4, 6, 0xFFC0392B);
            fill(px, 5, 10, 6, 3, 0xFFC0392B);
            fill(px, 6, 13, 4, 2, 0xFF922B21);
        }
    },
    CLEAR_NECK(Garment.NECK, "Blank Neck", 0xFF95A5A6, "Empty 16x16 neck canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- BACK / BAGS (16x16) ----
    STREET_BACKPACK(Garment.BACK, "Backpack", 0xFF5D4037, "Classic strapped backpack.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 6, 1, 4, 1, 0xFF3E2723);
            fill(px, 3, 2, 10, 12, 0xFF5D4037);
            fill(px, 4, 3, 8, 4, 0xFF6D4C41);
            fill(px, 4, 8, 8, 5, 0xFF4E342E);
            fill(px, 5, 8, 6, 1, 0xFFD4AC0D);
            fill(px, 2, 4, 1, 8, 0xFF3E2723);
            fill(px, 13, 4, 1, 8, 0xFF3E2723);
        }
    },
    DUFFEL_BAG(Garment.BACK, "Duffel Bag", 0xFF2C3E50, "Cylindrical crossbody duffel.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 2, 5, 12, 7, 0xFF2C3E50);
            fill(px, 3, 4, 10, 1, 0xFF34495E);
            fill(px, 5, 2, 1, 3, 0xFF1B2631);
            fill(px, 10, 2, 1, 3, 0xFF1B2631);
            fill(px, 5, 2, 6, 1, 0xFF1B2631);
            fill(px, 4, 6, 8, 1, 0xFFBDC3C7);
        }
    },
    BRIEFCASE(Garment.BACK, "Briefcase", 0xFF3E2723, "Structured executive briefcase.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 6, 2, 4, 2, 0xFF212121);
            set(px, 7, 3, 0);
            set(px, 8, 3, 0);
            fill(px, 2, 4, 12, 9, 0xFF3E2723);
            fill(px, 2, 7, 12, 1, 0xFF271815);
            set(px, 5, 7, 0xFFF4D03F);
            set(px, 10, 7, 0xFFF4D03F);
        }
    },
    CLEAR_BACK(Garment.BACK, "Blank Bag", 0xFF95A5A6, "Empty 16x16 bag canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- WRIST (16x16) ----
    GOLD_WATCH(Garment.WRIST, "Luxury Watch", 0xFFD4AF37, "Gold wristwatch with dial.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 6, 2, 4, 12, 0xFFB7950B);
            fill(px, 5, 5, 6, 6, 0xFFF4D03F);
            fill(px, 6, 6, 4, 4, 0xFF1B2631);
            set(px, 7, 7, 0xFFECF0F1);
            set(px, 8, 7, 0xFFECF0F1);
            set(px, 7, 8, 0xFFF4D03F);
        }
    },
    DIAMOND_BRACELET(Garment.WRIST, "Tennis Bracelet", 0xFF85C1E9, "Gem-set wrist bracelet.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 2, 6, 12, 4, 0xFFBDC3C7);
            for (int x = 3; x <= 12; x++) {
                int c = (x % 2 == 0) ? 0xFFEBF5FB : 0xFF5DADE2;
                fill(px, x, 7, 1, 2, c);
            }
        }
    },
    CLEAR_WRIST(Garment.WRIST, "Blank Wrist", 0xFF95A5A6, "Empty 16x16 wrist canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- FINGER / RINGS (16x16) ----
    DIAMOND_RING(Garment.FINGER, "Diamond Ring", 0xFF5DADE2, "Gold band topped with a cut gem.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 6, 2, 4, 2, 0xFFAED6F1);
            fill(px, 5, 3, 6, 1, 0xFF5DADE2);
            set(px, 7, 2, 0xFFFFFFFF);
            fill(px, 6, 4, 4, 1, 0xFFD4AF37);
            fill(px, 4, 6, 8, 7, 0xFFF4D03F);
            fill(px, 6, 7, 4, 5, 0);
            fill(px, 5, 5, 6, 1, 0xFFD4AF37);
            fill(px, 5, 13, 6, 1, 0xFFB7950B);
        }
    },
    WEDDING_BAND(Garment.FINGER, "Gold Band", 0xFFF4D03F, "Polished solid gold band.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 3, 5, 10, 7, 0xFFF4D03F);
            fill(px, 4, 4, 8, 1, 0xFFF9E79F);
            fill(px, 4, 12, 8, 1, 0xFFB7950B);
            fill(px, 6, 7, 4, 3, 0);
        }
    },
    CLEAR_FINGER(Garment.FINGER, "Blank Ring", 0xFF95A5A6, "Empty 16x16 ring canvas.") {
        @Override
        protected void draw(int[] px) {}
    },

    // ---- PINS / BADGES (16x16) ----
    CAMPAIGN_PIN(Garment.PIN, "Campaign Pin", 0xFFC0392B, "Round red-white-blue lapel button.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 4, 3, 8, 3, 0xFFC0392B);
            fill(px, 3, 6, 10, 4, 0xFFFDFEFE);
            fill(px, 4, 10, 8, 3, 0xFF1F618D);
            fill(px, 6, 7, 4, 2, 0xFFF4D03F);
        }
    },
    GOLD_BADGE(Garment.PIN, "Shield Badge", 0xFFF4D03F, "Crested metallic shield pin.") {
        @Override
        protected void draw(int[] px) {
            fill(px, 4, 3, 8, 7, 0xFFF4D03F);
            fill(px, 5, 10, 6, 2, 0xFFD4AC0D);
            fill(px, 7, 12, 2, 2, 0xFFB7950B);
            fill(px, 6, 5, 4, 4, 0xFFFEF9E7);
        }
    },
    CLEAR_PIN(Garment.PIN, "Blank Pin", 0xFF95A5A6, "Empty 16x16 pin canvas.") {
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
            case FACE -> AVIATOR_SHADES;
            case NECK -> CUBAN_CHAIN;
            case BACK -> STREET_BACKPACK;
            case WRIST -> GOLD_WATCH;
            case FINGER -> DIAMOND_RING;
            case PIN -> CAMPAIGN_PIN;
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
