package com.cityswag.studio;

import com.cityswag.CitySwagPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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
 * from their Paper PlayerProfile texture URL. Never performs network I/O on the main server thread.
 */
public final class PlayerSkinCache {
    public static final int SKIN_W = 64;
    public static final int SKIN_H = 64;

    private final CitySwagPlugin plugin;
    private final Map<UUID, int[]> cache = new ConcurrentHashMap<>();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public PlayerSkinCache(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public int[] getCached(UUID uuid) {
        return cache.get(uuid);
    }

    /**
     * Returns the cached 64x64 ARGB skin pixels immediately if present, or downloads
     * asynchronously and invokes {@code onLoaded} on Paper's main thread.
     */
    public void loadAsync(Player player, Consumer<int[]> onLoaded) {
        UUID uuid = player.getUniqueId();
        int[] existing = cache.get(uuid);
        if (existing != null) {
            onLoaded.accept(existing);
            return;
        }

        URL skinUrl = player.getPlayerProfile().getTextures().getSkin();
        if (skinUrl == null) return;

        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(skinUrl.toString()))
                    .timeout(Duration.ofSeconds(6))
                    .GET()
                    .build();

            httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofByteArray())
                    .thenAccept(resp -> {
                        if (resp.statusCode() != 200) return;
                        try {
                            BufferedImage img = ImageIO.read(new ByteArrayInputStream(resp.body()));
                            if (img == null || img.getWidth() < 64 || img.getHeight() < 32) return;
                            int[] pixels = extractNormalized64x64(img);
                            cache.put(uuid, pixels);
                            Bukkit.getScheduler().runTask(plugin, () -> onLoaded.accept(pixels));
                        } catch (Exception ignored) {}
                    });
        } catch (Exception ignored) {}
    }

    /**
     * Normalizes both 64x64 modern skins and 64x32 legacy skins into a 64x64 ARGB array.
     */
    public static int[] extractNormalized64x64(BufferedImage img) {
        int[] out = new int[SKIN_W * SKIN_H];
        int copyH = Math.min(SKIN_H, img.getHeight());
        for (int y = 0; y < copyH; y++) {
            for (int x = 0; x < SKIN_W; x++) {
                out[y * SKIN_W + x] = img.getRGB(x, y);
            }
        }
        // If legacy 64x32 skin, mirror Right Arm -> Left Arm and Right Leg -> Left Leg
        if (img.getHeight() < 64) {
            copyBlock(out, 40, 16, 32, 48, 16, 16);
            copyBlock(out, 0, 16, 16, 48, 16, 16);
        }
        return out;
    }

    private static void copyBlock(int[] px, int srcX, int srcY, int dstX, int dstY, int w, int h) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                px[(dstY + dy) * SKIN_W + (dstX + dx)] = px[(srcY + dy) * SKIN_W + (srcX + dx)];
            }
        }
    }

    /**
     * Samples a composite skin pixel (2nd overlay layer alpha-blended over base layer).
     */
    public static int sampleComposite(int[] skin64x64, int baseX, int baseY, int overX, int overY) {
        if (skin64x64 == null || skin64x64.length < SKIN_W * SKIN_H) return 0;
        if (overX >= 0 && overY >= 0 && overX < SKIN_W && overY < SKIN_H) {
            int over = skin64x64[overY * SKIN_W + overX];
            if (((over >>> 24) & 0xFF) >= 128) {
                return over;
            }
        }
        if (baseX >= 0 && baseY >= 0 && baseX < SKIN_W && baseY < SKIN_H) {
            return skin64x64[baseY * SKIN_W + baseX];
        }
        return 0;
    }

    /**
     * Encodes a normalized 64x64 ARGB skin array back to PNG bytes for the live Web 3D Preview.
     */
    public static byte[] renderSkinToPngBytes(int[] skin64x64) throws IOException {
        BufferedImage img = new BufferedImage(SKIN_W, SKIN_H, BufferedImage.TYPE_INT_ARGB);
        if (skin64x64 != null && skin64x64.length >= SKIN_W * SKIN_H) {
            for (int y = 0; y < SKIN_H; y++) {
                for (int x = 0; x < SKIN_W; x++) {
                    img.setRGB(x, y, skin64x64[y * SKIN_W + x]);
                }
            }
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "PNG", baos);
        return baos.toByteArray();
    }
}
