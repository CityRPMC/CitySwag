package com.cityswag.painting;

import com.cityswag.CitySwag;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Asynchronously fetches and caches each player's official 64x64 (or legacy 64x32) Minecraft skin PNG
 * so both the left Outfit Preview Map and the center Canvas faint guide show the player's actual face and limbs.
 */
public final class SkinCache {

    public static final int WIDTH = 64;
    public static final int HEIGHT = 64;
    public static final int[] DEFAULT_SKIN = buildDefaultSkin();

    private final CitySwag plugin;
    private final Map<UUID, int[]> cache = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public SkinCache(CitySwag plugin) {
        this.plugin = plugin;
    }

    public int[] getOrDefault(UUID uuid) {
        return cache.getOrDefault(uuid, DEFAULT_SKIN);
    }

    public void loadAsync(Player player, Consumer<int[]> onLoaded) {
        UUID uuid = player.getUniqueId();
        int[] existing = cache.get(uuid);
        if (existing != null) {
            onLoaded.accept(existing);
            return;
        }
        URL url = player.getPlayerProfile().getTextures().getSkin();
        if (url == null) return;

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url.toString()))
                    .timeout(Duration.ofSeconds(6))
                    .GET()
                    .build();
            http.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray()).thenAccept(resp -> {
                if (resp.statusCode() != 200) return;
                try {
                    BufferedImage img = ImageIO.read(new ByteArrayInputStream(resp.body()));
                    if (img == null || img.getWidth() < 64 || img.getHeight() < 32) return;
                    int[] normalized = normalize64x64(img);
                    cache.put(uuid, normalized);
                    if (plugin.isEnabled()) {
                        Bukkit.getScheduler().runTask(plugin, () -> onLoaded.accept(normalized));
                    }
                } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    /** Normalizes 64x64 modern and 64x32 legacy skins into a 64x64 ARGB array. */
    public static int[] normalize64x64(BufferedImage img) {
        int[] out = new int[WIDTH * HEIGHT];
        int copyH = Math.min(HEIGHT, img.getHeight());
        img.getRGB(0, 0, WIDTH, copyH, out, 0, WIDTH);
        if (img.getHeight() < 64) {
            // Legacy 64x32: copy Right Arm (40,16,16,16) -> Left Arm (32,48) and Right Leg (0,16,16,16) -> Left Leg (16,48)
            copyRect(out, 40, 16, 32, 48, 16, 16);
            copyRect(out, 0, 16, 16, 48, 16, 16);
        }
        return out;
    }

    private static void copyRect(int[] px, int sx, int sy, int dx, int dy, int w, int h) {
        for (int y = 0; y < h; y++) {
            System.arraycopy(px, (sy + y) * WIDTH + sx, px, (dy + y) * WIDTH + dx, w);
        }
    }

    /**
     * Samples the composited player skin pixel corresponding to a 64x32 armor coordinate (ux, uy),
     * mapping leftLimb=true onto the 64x64 Left Arm or Left Leg region and blending the 2nd overlay layer.
     */
    public static int sampleForArmorUv(int[] skin64, int ux, int uy, boolean leftLimb) {
        int[] skin = (skin64 == null || skin64.length < WIDTH * HEIGHT) ? DEFAULT_SKIN : skin64;
        if (ux < 0 || ux >= 64 || uy < 0 || uy >= 32) return 0xFFD2A679;

        int bx = ux, by = uy, ox = -1, oy = -1;
        if (uy < 16) {
            // Head (0..31, 0..15) + Hat layer (32..63, 0..15)
            if (ux < 32) { ox = ux + 32; oy = uy; }
        } else if (ux >= 16 && ux < 40) {
            // Torso (16..39, 16..31) + Jacket layer (16..39, 32..47)
            ox = ux; oy = uy + 16;
        } else if (ux >= 40 && ux < 56) {
            // Arm
            if (!leftLimb) {
                ox = ux; oy = uy + 16;
            } else {
                int dx = ux - 40, dy = uy - 16;
                bx = 32 + dx; by = 48 + dy;
                ox = 48 + dx; oy = 48 + dy;
            }
        } else if (ux < 16) {
            // Leg
            if (!leftLimb) {
                ox = ux; oy = uy + 16;
            } else {
                int dx = ux, dy = uy - 16;
                bx = 16 + dx; by = 48 + dy;
                ox = dx;      oy = 48 + dy;
            }
        }
        return sampleLayer(skin, bx, by, ox, oy);
    }

    public static int sampleLayer(int[] skin64, int bx, int by, int ox, int oy) {
        int[] skin = (skin64 == null || skin64.length < WIDTH * HEIGHT) ? DEFAULT_SKIN : skin64;
        if (ox >= 0 && oy >= 0 && ox < WIDTH && oy < HEIGHT) {
            int over = skin[oy * WIDTH + ox];
            if ((over >>> 24) >= 128) return 0xFF000000 | (over & 0xFFFFFF);
        }
        if (bx >= 0 && by >= 0 && bx < WIDTH && by < HEIGHT) {
            int base = skin[by * WIDTH + bx];
            if ((base >>> 24) > 0) return 0xFF000000 | (base & 0xFFFFFF);
        }
        return 0xFFD2A679;
    }

    private static int[] buildDefaultSkin() {
        int[] s = new int[WIDTH * HEIGHT];
        int skinTone = 0xFFD6A57C;
        int hair = 0xFF3E2723;
        int eyeWhite = 0xFFF5F5F5;
        int iris = 0xFF2E5B88;
        int mouth = 0xFFA96E5B;
        int undershirt = 0xFF546E7A;
        int underpants = 0xFF37474F;

        // Fill base head, arms, torso, legs with clean neutral mannequin skin + basic underclothes
        fillRect(s, 0, 0, 32, 16, skinTone);
        // Hair on top, back, sides, and top 2 rows of forehead
        fillRect(s, 8, 0, 8, 8, hair);
        fillRect(s, 24, 8, 8, 8, hair);
        fillRect(s, 0, 8, 8, 3, hair);
        fillRect(s, 16, 8, 8, 3, hair);
        fillRect(s, 8, 8, 8, 2, hair);
        // Eyes on row 12 (y = 8 + 4)
        s[12 * WIDTH + 9] = eyeWhite;
        s[12 * WIDTH + 10] = iris;
        s[12 * WIDTH + 13] = iris;
        s[12 * WIDTH + 14] = eyeWhite;
        // Mouth on row 14
        s[14 * WIDTH + 11] = mouth;
        s[14 * WIDTH + 12] = mouth;

        // Torso & arms & legs
        fillRect(s, 16, 16, 24, 16, undershirt);
        fillRect(s, 22, 20, 4, 1, skinTone); // Neckline
        fillRect(s, 40, 16, 16, 16, skinTone); // Right arm bare skin
        fillRect(s, 32, 48, 16, 16, skinTone); // Left arm bare skin
        fillRect(s, 0, 16, 16, 16, skinTone);  // Right leg bare skin
        fillRect(s, 16, 48, 16, 16, skinTone); // Left leg bare skin
        // Modest shorts underlay on top 3 rows of legs
        fillRect(s, 0, 20, 16, 3, underpants);
        fillRect(s, 16, 52, 16, 3, underpants);
        return s;
    }

    private static void fillRect(int[] px, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                px[(y + dy) * WIDTH + (x + dx)] = argb;
            }
        }
    }
}
