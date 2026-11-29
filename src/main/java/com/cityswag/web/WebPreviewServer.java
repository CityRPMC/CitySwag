package com.cityswag.web;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.nexo.NexoPackExporter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Lightweight embedded HTTP server for live Web 3D Preview links.
 * Serves:
 *   GET /preview/<token>             -> Built-in interactive HTML preview page
 *   GET /preview/<token>/texture.png -> Live 64x32 ARGB PNG (CORS-enabled for your website's 3D viewer)
 *   GET /preview/<token>/meta.json   -> Design metadata JSON
 */
public class WebPreviewServer {
    private final CitySwagPlugin plugin;
    private final Map<String, TokenEntry> tokens = new ConcurrentHashMap<>();
    private HttpServer server;

    private record TokenEntry(String designId, long expiresAt) {}

    public WebPreviewServer(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (!plugin.getConfig().getBoolean("web-preview.enabled", true)) {
            return;
        }
        String host = plugin.getConfig().getString("web-preview.bind-host", "0.0.0.0");
        int port = plugin.getConfig().getInt("web-preview.port", 8765);
        try {
            server = HttpServer.create(new InetSocketAddress(host, port), 0);
            server.createContext("/preview/", this::handlePreview);
            server.setExecutor(Executors.newFixedThreadPool(2));
            server.start();
            plugin.getLogger().info("CitySwag Web 3D Preview server listening on " + host + ":" + port);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not start Web 3D Preview server on port " + port + ": " + e.getMessage());
            server = null;
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        tokens.clear();
    }

    public String createPreviewUrl(ClothingDesign design) {
        if (server == null) return null;
        long ttlMs = plugin.getConfig().getLong("web-preview.token-ttl-minutes", 60) * 60_000L;
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        tokens.put(token, new TokenEntry(design.getId(), System.currentTimeMillis() + ttlMs));

        // Clean expired tokens lazily
        long now = System.currentTimeMillis();
        tokens.entrySet().removeIf(e -> e.getValue().expiresAt() < now);

        String base = plugin.getConfig().getString("web-preview.public-base-url", "http://localhost:8765");
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/preview/" + token;
    }

    private void handlePreview(HttpExchange ex) throws IOException {
        String cors = plugin.getConfig().getString("web-preview.cors-origin", "*");
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", cors);
        ex.getResponseHeaders().add("Cache-Control", "no-store, max-age=0");

        String path = ex.getRequestURI().getPath(); // /preview/<token>[/texture.png|/meta.json]
        String remainder = path.substring("/preview/".length());
        String[] parts = remainder.split("/", 2);
        String token = parts[0];
        String sub = parts.length > 1 ? parts[1] : "";

        TokenEntry entry = tokens.get(token);
        if (entry == null || entry.expiresAt() < System.currentTimeMillis()) {
            sendText(ex, 404, "text/plain", "Preview link expired or not found.");
            return;
        }

        ClothingDesign design = plugin.getDatabaseManager().getDesign(entry.designId());
        if (design == null) {
            sendText(ex, 404, "text/plain", "Design not found.");
            return;
        }

        if (sub.equals("texture.png")) {
            byte[] png = NexoPackExporter.renderToPngBytes(design.getPixels());
            ex.getResponseHeaders().set("Content-Type", "image/png");
            ex.sendResponseHeaders(200, png.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(png);
            }
        } else if (sub.equals("meta.json")) {
            String json = """
                    {"id":"%s","name":"%s","brand":"%s","collection":"%s","designer":"%s","slot":"%s","layer":"%s"}
                    """.formatted(
                    escapeJson(design.getId()),
                    escapeJson(design.getName()),
                    escapeJson(design.getBrand()),
                    escapeJson(design.getCollection()),
                    escapeJson(design.getDesignerName()),
                    design.getSlot().getId(),
                    design.getSlot().getEquipmentLayer()
            );
            sendText(ex, 200, "application/json", json);
        } else {
            sendText(ex, 200, "text/html; charset=UTF-8", buildViewerHtml(token, design));
        }
    }

    private void sendText(HttpExchange ex, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String buildViewerHtml(String token, ClothingDesign design) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>CitySwag Live Preview — %s</title>
                  <style>
                    body { margin:0; background:#0f1118; color:#e5e7eb; font-family:system-ui,sans-serif; display:flex; flex-direction:column; align-items:center; padding:24px; }
                    .card { background:#181c28; border:1px solid #2b3245; border-radius:14px; padding:20px; max-width:760px; width:100%%; box-shadow:0 12px 40px rgba(0,0,0,.45); }
                    h1 { margin:0 0 4px; font-size:22px; color:#fbbf24; }
                    .meta { color:#94a3b8; font-size:14px; margin-bottom:16px; }
                    .row { display:flex; gap:20px; flex-wrap:wrap; align-items:flex-start; justify-content:center; }
                    canvas { image-rendering:pixelated; background:#11141d; border:1px solid #2e364a; border-radius:10px; }
                    .label { font-size:12px; color:#94a3b8; text-align:center; margin-top:6px; }
                    button { background:#2563eb; color:#fff; border:none; border-radius:8px; padding:8px 14px; cursor:pointer; font-weight:600; margin-top:14px; }
                    button:hover { background:#1d4ed8; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <h1>%s</h1>
                    <div class="meta">%s • %s • Designed by %s (%s)</div>
                    <div class="row">
                      <div>
                        <canvas id="front" width="192" height="288"></canvas>
                        <div class="label">Front Mannequin View</div>
                      </div>
                      <div>
                        <canvas id="back" width="192" height="288"></canvas>
                        <div class="label">Back Mannequin View</div>
                      </div>
                      <div>
                        <canvas id="uv" width="256" height="128"></canvas>
                        <div class="label">Raw 64×32 Armor UV</div>
                      </div>
                    </div>
                    <button onclick="refresh()">Refresh Live Draft</button>
                  </div>
                  <script>
                    const texUrl = '/preview/%s/texture.png';
                    const slot = '%s';
                    function drawMannequin(ctx, img, isBack) {
                      ctx.clearRect(0, 0, 192, 288);
                      ctx.imageSmoothingEnabled = false;
                      const S = 8;
                      // Base wooden mannequin silhouette
                      ctx.fillStyle = '#c89e74';
                      ctx.fillRect(64, 8, 64, 64);     // Head
                      ctx.fillRect(64, 72, 64, 96);    // Torso
                      ctx.fillRect(32, 72, 32, 96);    // Arm L
                      ctx.fillRect(128, 72, 32, 96);   // Arm R
                      ctx.fillRect(64, 168, 32, 96);   // Leg L
                      ctx.fillRect(96, 168, 32, 96);   // Leg R
                      if (slot === 'helmet') {
                        ctx.drawImage(img, isBack ? 24 : 8, 8, 8, 8, 64, 8, 64, 64);
                      } else if (slot === 'chestplate') {
                        ctx.drawImage(img, isBack ? 32 : 20, 20, 8, 12, 64, 72, 64, 96);
                        ctx.drawImage(img, isBack ? 52 : 44, 20, 4, 12, 32, 72, 32, 96);
                        ctx.drawImage(img, isBack ? 52 : 44, 20, 4, 12, 128, 72, 32, 96);
                      } else if (slot === 'leggings' || slot === 'boots') {
                        if (slot === 'leggings') {
                          ctx.drawImage(img, isBack ? 32 : 20, 27, 8, 5, 64, 128, 64, 40);
                        }
                        ctx.drawImage(img, isBack ? 12 : 4, 20, 4, 12, 64, 168, 32, 96);
                        ctx.drawImage(img, isBack ? 12 : 4, 20, 4, 12, 96, 168, 32, 96);
                      }
                    }
                    function refresh() {
                      const img = new Image();
                      img.crossOrigin = 'anonymous';
                      img.onload = () => {
                        drawMannequin(document.getElementById('front').getContext('2d'), img, false);
                        drawMannequin(document.getElementById('back').getContext('2d'), img, true);
                        const uvCtx = document.getElementById('uv').getContext('2d');
                        uvCtx.imageSmoothingEnabled = false;
                        uvCtx.clearRect(0, 0, 256, 128);
                        uvCtx.drawImage(img, 0, 0, 256, 128);
                      };
                      img.src = texUrl + '?t=' + Date.now();
                    }
                    refresh();
                    setInterval(refresh, 3000);
                  </script>
                </body>
                </html>
                """.formatted(
                design.getName(),
                design.getName(),
                design.getBrand(),
                design.getCollection(),
                design.getDesignerName(),
                design.getSlot().getDisplayName(),
                token,
                design.getSlot().getId()
        );
    }
}
