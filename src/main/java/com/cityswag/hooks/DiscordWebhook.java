package com.cityswag.hooks;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.painting.Painting;
import com.cityswag.painting.SkinCache;
import com.cityswag.utils.Configuration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Asynchronously posts newly published clothing designs (with a rendered Front/Back mannequin
 * + raw 64x32 UV audit card PNG) to a staff Discord webhook channel.
 */
public final class DiscordWebhook {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    private DiscordWebhook() {}

    public static void sendPublishedAudit(CitySwag plugin, Design design, Painting painting, int[] designerSkin) {
        if (!Configuration.getConfig().getBoolean("settings.discord-webhook.enabled", false)) return;
        String url = Configuration.getConfig().getString("settings.discord-webhook.url", "").trim();
        if (url.isEmpty()) return;
        String username = Configuration.getConfig().getString("settings.discord-webhook.username", "CitySwag Audit");

        int[] rawPixels = painting.rawPixels().clone();
        int[] skinCopy = designerSkin == null ? SkinCache.DEFAULT_SKIN : designerSkin.clone();

        Thread.ofVirtual().start(() -> {
            try {
                byte[] png = renderAuditCardPng(design.getType(), rawPixels, skinCopy);
                String brandDisplay = design.isCorporate()
                        ? (design.getBrandName() + " (Corp #" + design.getCorpId() + ")")
                        : design.getBrandName();
                String editionDisplay = design.isLimitedEdition()
                        ? ("Limited Edition (" + design.getMaxEditions() + " max)")
                        : "Unlimited";

                String json = "{"
                        + "\"username\":\"" + esc(username) + "\","
                        + "\"embeds\":[{"
                        + "\"title\":\"New CitySwag Design: " + esc(design.getName()) + "\","
                        + "\"color\":" + (design.getDominantRgb() & 0xFFFFFF) + ","
                        + "\"fields\":["
                        + "{\"name\":\"Designer\",\"value\":\"" + esc(design.getDesignerName()) + "\\n`" + design.getDesignerUuid() + "`\",\"inline\":true},"
                        + "{\"name\":\"Brand & Collection\",\"value\":\"" + esc(brandDisplay) + " · " + esc(design.getCollection()) + "\",\"inline\":true},"
                        + "{\"name\":\"Slot & Edition\",\"value\":\"" + design.getType().title() + " · " + esc(editionDisplay) + "\",\"inline\":true},"
                        + "{\"name\":\"Design ID\",\"value\":\"`" + esc(design.getId()) + "` (revoke in `/swag staff`)\",\"inline\":false}"
                        + "],"
                        + "\"image\":{\"url\":\"attachment://preview.png\"}"
                        + "}]}";

                String boundary = "----CitySwagAudit" + UUID.randomUUID().toString().replace("-", "");
                byte[] body = buildMultipart(boundary, json, png);

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                        .build();

                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() >= 400) {
                    plugin.getLogger().warning("Discord webhook returned HTTP " + resp.statusCode());
                }
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Failed to post Discord clothing audit webhook", ex);
            }
        });
    }

    /**
     * Pure static 320x160 audit card renderer (Front 4x mannequin | Back 4x mannequin | 2x 64x32 UV sheet),
     * unit-tested in JUnit.
     */
    public static byte[] renderAuditCardPng(Garment slot, int[] pixels64x32, int[] skin64) throws IOException {
        int W = 320, H = 160;
        BufferedImage card = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        fill(card, 0, 0, W, H, 0xFF181C26);

        // Front & Back mannequin backdrops (64x128 character at 4x scale)
        fill(card, 10, 12, 72, 136, 0xFF232938);
        fill(card, 92, 12, 72, 136, 0xFF232938);
        drawPreviewCharacter(card, 14, 16, 4, false, slot, pixels64x32, skin64);
        drawPreviewCharacter(card, 96, 16, 4, true, slot, pixels64x32, skin64);

        // Right side: 4x scaled 16x16 sprite for Jewelry/Bags, or 2x scaled 64x32 UV sheet for Clothing
        if (slot.isAccessory()) {
            int ux0 = 212, uy0 = 48;
            fill(card, ux0 - 3, uy0 - 3, 70, 70, 0xFF0E1016);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    int argb = pixels64x32[y * 64 + x];
                    int checker = (((x + y) & 1) == 0) ? 0xFF505666 : 0xFF3C414E;
                    int out = ((argb >>> 24) >= 128) ? (0xFF000000 | (argb & 0xFFFFFF)) : checker;
                    fill(card, ux0 + x * 4, uy0 + y * 4, 4, 4, out);
                }
            }
        } else {
            int ux0 = 178, uy0 = 48;
            fill(card, ux0 - 2, uy0 - 2, 132, 68, 0xFF0E1016);
            for (int y = 0; y < 32; y++) {
                for (int x = 0; x < 64; x++) {
                    int argb = pixels64x32[y * 64 + x];
                    int checker = (((x + y) & 1) == 0) ? 0xFF505666 : 0xFF3C414E;
                    int out = ((argb >>> 24) >= 128) ? (0xFF000000 | (argb & 0xFFFFFF)) : checker;
                    fill(card, ux0 + x * 2, uy0 + y * 2, 2, 2, out);
                }
            }
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(card, "PNG", baos);
        return baos.toByteArray();
    }

    private static void drawPreviewCharacter(
            BufferedImage img, int ox, int oy, int s, boolean back,
            Garment slot, int[] garmentPx, int[] skin64
    ) {
        int headU = back ? 24 : 8;
        for (int py = 0; py < 8; py++) {
            for (int px = 0; px < 8; px++) {
                int c = SkinCache.sampleForArmorUv(skin64, headU + px, 8 + py, false);
                if (slot == Garment.HAT) c = over(c, garmentPx[(8 + py) * 64 + headU + px]);
                fill(img, ox + (4 + px) * s, oy + py * s, s, s, c);
            }
        }
        int torsoU = back ? 32 : 20;
        for (int py = 0; py < 12; py++) {
            for (int px = 0; px < 8; px++) {
                int c = SkinCache.sampleForArmorUv(skin64, torsoU + px, 20 + py, false);
                if (slot == Garment.PANTS && py >= 7) c = over(c, garmentPx[(20 + py) * 64 + torsoU + px]);
                if (slot == Garment.SHIRT) c = over(c, garmentPx[(20 + py) * 64 + torsoU + px]);
                fill(img, ox + (4 + px) * s, oy + (8 + py) * s, s, s, c);
            }
        }
        int armU = back ? 52 : 44;
        drawLimb(img, ox, oy + 8 * s, s, armU, 20, back, skin64, slot == Garment.SHIRT ? garmentPx : null);
        drawLimb(img, ox + 12 * s, oy + 8 * s, s, armU, 20, !back, skin64, slot == Garment.SHIRT ? garmentPx : null);

        int legU = back ? 12 : 4;
        int[] legGarment = (slot == Garment.PANTS || slot == Garment.BOOTS) ? garmentPx : null;
        drawLimb(img, ox + 4 * s, oy + 20 * s, s, legU, 20, back, skin64, legGarment);
        drawLimb(img, ox + 8 * s, oy + 20 * s, s, legU, 20, !back, skin64, legGarment);
    }

    private static void drawLimb(BufferedImage img, int sx, int sy, int s, int u0, int v0, boolean mirror, int[] skin64, int[] garmentPx) {
        for (int py = 0; py < 12; py++) {
            for (int px = 0; px < 4; px++) {
                int c = SkinCache.sampleForArmorUv(skin64, u0 + px, v0 + py, mirror);
                if (garmentPx != null) {
                    int gx = mirror ? (3 - px) : px;
                    c = over(c, garmentPx[(v0 + py) * 64 + u0 + gx]);
                }
                fill(img, sx + px * s, sy + py * s, s, s, c);
            }
        }
    }

    private static int over(int below, int above) {
        return (above >>> 24) >= 128 ? (0xFF000000 | (above & 0xFFFFFF)) : below;
    }

    private static void fill(BufferedImage img, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                if (x + dx >= 0 && x + dx < img.getWidth() && y + dy >= 0 && y + dy < img.getHeight()) {
                    img.setRGB(x + dx, y + dy, argb);
                }
            }
        }
    }

    private static byte[] buildMultipart(String boundary, String payloadJson, byte[] pngBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String part1 = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"payload_json\"\r\n"
                + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                + payloadJson + "\r\n";
        out.write(part1.getBytes(StandardCharsets.UTF_8));

        String part2Header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"files[0]\"; filename=\"preview.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n";
        out.write(part2Header.getBytes(StandardCharsets.UTF_8));
        out.write(pngBytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private static String esc(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
}
