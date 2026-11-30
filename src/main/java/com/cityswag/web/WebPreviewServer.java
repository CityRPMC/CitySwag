package com.cityswag.web;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import com.cityswag.nexo.NexoPackExporter;
import com.cityswag.studio.PlayerSkinCache;
import com.cityswag.studio.StudioSession;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Lightweight embedded HTTP server providing:
 *  1. Live 3D WebGL Minecraft player + armor preview (/preview/<token>) updating in real time
 *     directly from in-memory StudioSession strokes.
 *  2. On-demand tiny temporary resource pack hosting (/preview-pack/<packId>.zip) for in-game
 *     "Test Fit" real armor previews pushed only to the designer via Paper's stacked resource packs.
 */
public class WebPreviewServer {
    private static final long TEMP_PACK_TTL_MS = 20L * 60_000L;

    private final CitySwagPlugin plugin;
    private final Map<String, TokenEntry> tokens = new ConcurrentHashMap<>();
    private final Map<String, TempPackEntry> tempPacks = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> designVersions = new ConcurrentHashMap<>();
    private HttpServer server;

    private record TokenEntry(String designId, UUID designerUuid, long expiresAt) {}
    private record TempPackEntry(UUID packUuid, byte[] zipBytes, long expiresAt) {}

    public record TempPackInfo(
            UUID packUuid,
            String packId,
            String url,
            byte[] sha1,
            Map<GarmentSlot, String> assetIds
    ) {}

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
            server.createContext("/preview-pack/", this::handlePreviewPack);
            server.setExecutor(Executors.newFixedThreadPool(4));
            server.start();
            plugin.getLogger().info("CitySwag Web 3D Preview & Test-Fit server listening on " + host + ":" + port);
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
        tempPacks.clear();
        designVersions.clear();
    }

    public boolean isRunning() {
        return server != null;
    }

    public void notifyDesignChanged(String designId) {
        if (designId == null) return;
        designVersions.computeIfAbsent(designId, k -> new AtomicLong(1L)).incrementAndGet();
    }

    public long getDesignVersion(String designId) {
        AtomicLong counter = designVersions.get(designId);
        return counter != null ? counter.get() : 1L;
    }

    private String getPublicBaseUrl() {
        String base = plugin.getConfig().getString("web-preview.public-base-url", "http://localhost:8765");
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base;
    }

    public String createPreviewUrl(ClothingDesign design) {
        if (server == null || design == null) return null;
        long ttlMs = plugin.getConfig().getLong("web-preview.token-ttl-minutes", 60) * 60_000L;
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        tokens.put(token, new TokenEntry(design.getId(), design.getDesignerUuid(), System.currentTimeMillis() + ttlMs));

        long now = System.currentTimeMillis();
        tokens.entrySet().removeIf(e -> e.getValue().expiresAt() < now);

        return getPublicBaseUrl() + "/preview/" + token;
    }

    /**
     * Packages the current outfit into a tiny in-memory Minecraft resource pack ZIP
     * and serves it at /preview-pack/<packId>.zip for private stacked Test Fit previews.
     */
    public TempPackInfo registerTempPreviewPack(Map<GarmentSlot, ClothingDesign> outfit) {
        if (server == null || outfit == null || outfit.isEmpty()) return null;
        String ns = plugin.getNexoPackExporter().getNamespace();
        UUID packUuid = UUID.randomUUID();
        String packId = packUuid.toString().replace("-", "").substring(0, 12);

        try {
            byte[] zipBytes = buildPreviewPackZip(ns, packId, outfit);
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest(zipBytes);

            long now = System.currentTimeMillis();
            tempPacks.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
            tempPacks.put(packId, new TempPackEntry(packUuid, zipBytes, now + TEMP_PACK_TTL_MS));

            Map<GarmentSlot, String> assetIds = new EnumMap<>(GarmentSlot.class);
            for (GarmentSlot slot : outfit.keySet()) {
                assetIds.put(slot, "testfit_" + packId + "_" + slot.getId());
            }

            String url = getPublicBaseUrl() + "/preview-pack/" + packId + ".zip";
            return new TempPackInfo(packUuid, packId, url, sha1, assetIds);
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to build Test Fit preview pack: " + e.getMessage());
            return null;
        }
    }

    public void removeTempPreviewPack(String packId) {
        if (packId != null) {
            tempPacks.remove(packId);
        }
    }

    /**
     * Pure static ZIP builder for Test Fit temporary resource packs (unit-tested in CitySwagCoreTest).
     */
    public static byte[] buildPreviewPackZip(
            String namespace,
            String packId,
            Map<GarmentSlot, ClothingDesign> outfit
    ) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            String mcmeta = """
                    {
                      "pack": {
                        "pack_format": 55,
                        "supported_formats": [46, 99],
                        "description": "CitySwag Live Test Fit Preview"
                      }
                    }
                    """;
            writeZipEntry(zos, "pack.mcmeta", mcmeta.getBytes(StandardCharsets.UTF_8));

            for (Map.Entry<GarmentSlot, ClothingDesign> entry : outfit.entrySet()) {
                GarmentSlot slot = entry.getKey();
                ClothingDesign design = entry.getValue();
                if (slot == null || design == null) continue;

                String layer = slot.getEquipmentLayer();
                String assetId = "testfit_" + packId + "_" + slot.getId();

                byte[] pngBytes = NexoPackExporter.renderToPngBytes(design.getPixels());
                writeZipEntry(zos, "assets/" + namespace + "/textures/entity/equipment/" + layer + "/" + assetId + ".png", pngBytes);

                String eqJson = """
                        {
                          "layers": {
                            "%s": [
                              {
                                "texture": "%s:%s"
                              }
                            ]
                          }
                        }
                        """.formatted(layer, namespace, assetId);
                writeZipEntry(zos, "assets/" + namespace + "/equipment/" + assetId + ".json", eqJson.getBytes(StandardCharsets.UTF_8));
            }
        }
        return baos.toByteArray();
    }

    private static void writeZipEntry(ZipOutputStream zos, String name, byte[] data) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0L); // deterministic timestamps
        zos.putNextEntry(entry);
        zos.write(data);
        zos.closeEntry();
    }

    // ---- HTTP Handlers ----

    private void handlePreviewPack(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().add("Cache-Control", "no-store, max-age=0");
        String path = ex.getRequestURI().getPath(); // /preview-pack/<packId>.zip
        String rem = path.substring("/preview-pack/".length());
        if (!rem.endsWith(".zip")) {
            sendText(ex, 404, "text/plain", "Not found.");
            return;
        }
        String packId = rem.substring(0, rem.length() - 4);
        TempPackEntry entry = tempPacks.get(packId);
        if (entry == null || entry.expiresAt() < System.currentTimeMillis()) {
            tempPacks.remove(packId);
            sendText(ex, 404, "text/plain", "Preview pack expired.");
            return;
        }
        ex.getResponseHeaders().set("Content-Type", "application/zip");
        ex.sendResponseHeaders(200, entry.zipBytes().length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(entry.zipBytes());
        }
    }

    private void handlePreview(HttpExchange ex) throws IOException {
        String cors = plugin.getConfig().getString("web-preview.cors-origin", "*");
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", cors);
        ex.getResponseHeaders().add("Cache-Control", "no-store, max-age=0");

        String path = ex.getRequestURI().getPath();
        String remainder = path.substring("/preview/".length());
        String[] parts = remainder.split("/", 2);
        String token = parts[0];
        String sub = parts.length > 1 ? parts[1] : "";

        TokenEntry entry = tokens.get(token);
        if (entry == null || entry.expiresAt() < System.currentTimeMillis()) {
            sendText(ex, 404, "text/plain", "Preview link expired or not found.");
            return;
        }

        // Prefer live in-memory StudioSession design so every stroke shows up immediately
        ClothingDesign design = resolveLiveDesign(entry);
        if (design == null) {
            sendText(ex, 404, "text/plain", "Design not found.");
            return;
        }

        Map<GarmentSlot, ClothingDesign> outfit = plugin.getStudioManager().resolveLiveOutfit(design);

        if (sub.equals("texture.png")) {
            sendPng(ex, NexoPackExporter.renderToPngBytes(design.getPixels()));
            return;
        }

        if (sub.startsWith("texture/") && sub.endsWith(".png")) {
            String slotId = sub.substring("texture/".length(), sub.length() - 4);
            GarmentSlot slot = GarmentSlot.fromId(slotId);
            ClothingDesign slotDesign = slot != null ? outfit.get(slot) : null;
            if (slotDesign == null) {
                sendText(ex, 404, "text/plain", "No garment in slot " + slotId);
                return;
            }
            sendPng(ex, NexoPackExporter.renderToPngBytes(slotDesign.getPixels()));
            return;
        }

        if (sub.equals("skin.png")) {
            int[] skin = plugin.getStudioManager().getSkinCache().getCached(entry.designerUuid());
            if (skin == null) {
                sendText(ex, 404, "text/plain", "Skin not cached.");
                return;
            }
            sendPng(ex, PlayerSkinCache.renderSkinToPngBytes(skin));
            return;
        }

        if (sub.equals("state.json") || sub.equals("meta.json")) {
            long version = getDesignVersion(design.getId());
            boolean hasSkin = plugin.getStudioManager().getSkinCache().getCached(entry.designerUuid()) != null;
            StringBuilder slotsJson = new StringBuilder("[");
            boolean first = true;
            for (GarmentSlot s : outfit.keySet()) {
                if (!first) slotsJson.append(',');
                slotsJson.append('"').append(s.getId()).append('"');
                first = false;
            }
            slotsJson.append(']');

            String json = "{"
                    + "\"version\":" + version + ","
                    + "\"id\":\"" + escapeJson(design.getId()) + "\","
                    + "\"name\":\"" + escapeJson(design.getName()) + "\","
                    + "\"brand\":\"" + escapeJson(design.getBrand()) + "\","
                    + "\"collection\":\"" + escapeJson(design.getCollection()) + "\","
                    + "\"designer\":\"" + escapeJson(design.getDesignerName()) + "\","
                    + "\"slot\":\"" + design.getSlot().getId() + "\","
                    + "\"layer\":\"" + design.getSlot().getEquipmentLayer() + "\","
                    + "\"hasSkin\":" + hasSkin + ","
                    + "\"slots\":" + slotsJson
                    + "}";
            sendText(ex, 200, "application/json", json);
            return;
        }

        sendText(ex, 200, "text/html; charset=UTF-8", buildViewerHtml(token, design));
    }

    private ClothingDesign resolveLiveDesign(TokenEntry entry) {
        StudioSession session = plugin.getStudioManager().getSession(entry.designerUuid());
        if (session != null && session.getDesign().getId().equals(entry.designId())) {
            return session.getDesign();
        }
        return plugin.getDatabaseManager().getDesign(entry.designId());
    }

    private void sendPng(HttpExchange ex, byte[] png) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "image/png");
        ex.sendResponseHeaders(200, png.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(png);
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

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private String buildViewerHtml(String token, ClothingDesign design) {
        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>CitySwag Live 3D Preview — __NAME__</title>
                  <style>
                    * { box-sizing: border-box; }
                    body {
                      margin: 0; background: #0d1017; color: #e5e7eb;
                      font-family: system-ui, -apple-system, sans-serif;
                      display: flex; flex-direction: column; align-items: center; min-height: 100vh; padding: 18px;
                    }
                    .shell {
                      background: #151925; border: 1px solid #262e42; border-radius: 14px;
                      padding: 18px; max-width: 960px; width: 100%; box-shadow: 0 14px 44px rgba(0,0,0,.5);
                    }
                    .top { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; margin-bottom: 14px; }
                    h1 { margin: 0; font-size: 20px; color: #fbbf24; }
                    .meta { color: #94a3b8; font-size: 13px; margin-top: 3px; }
                    .badge {
                      font-size: 12px; font-weight: 600; padding: 5px 10px; border-radius: 999px;
                      background: rgba(16,185,129,.14); color: #34d399; border: 1px solid rgba(52,211,153,.35);
                    }
                    .stage { display: flex; gap: 18px; flex-wrap: wrap; align-items: flex-start; }
                    .viewport-wrap { flex: 1 1 460px; position: relative; }
                    #gl {
                      width: 100%; height: 500px; display: block; border-radius: 12px;
                      background: radial-gradient(circle at 50% 35%, #232b40 0%, #10141f 75%);
                      border: 1px solid #2b344a; cursor: grab; touch-action: none;
                    }
                    #gl:active { cursor: grabbing; }
                    .hint { position: absolute; bottom: 10px; left: 12px; font-size: 11px; color: #94a3b8; pointer-events: none; }
                    .side { flex: 0 0 270px; display: flex; flex-direction: column; gap: 12px; }
                    .panel { background: #10141f; border: 1px solid #252d40; border-radius: 10px; padding: 12px; }
                    .panel h2 { margin: 0 0 8px; font-size: 12px; text-transform: uppercase; letter-spacing: .06em; color: #94a3b8; }
                    .btns { display: flex; flex-wrap: wrap; gap: 6px; }
                    button {
                      background: #1f273b; color: #e5e7eb; border: 1px solid #323e5c; border-radius: 7px;
                      padding: 6px 10px; font-size: 12px; font-weight: 600; cursor: pointer;
                    }
                    button:hover { background: #2a3550; }
                    button.on { background: #2563eb; border-color: #3b82f6; color: #fff; }
                    #uv { width: 100%; height: auto; image-rendering: pixelated; border-radius: 6px; background: #1a2030; border: 1px solid #2b344a; }
                  </style>
                </head>
                <body>
                  <div class="shell">
                    <div class="top">
                      <div>
                        <h1 id="title">__NAME__</h1>
                        <div class="meta" id="meta">__BRAND__ · __COLLECTION__ · Designed by __DESIGNER__ (__SLOT_LABEL__)</div>
                      </div>
                      <div class="badge" id="status">LIVE · synced</div>
                    </div>
                    <div class="stage">
                      <div class="viewport-wrap">
                        <canvas id="gl" width="640" height="500"></canvas>
                        <div class="hint">Drag to orbit 360° · Scroll to zoom · Updates live as you paint</div>
                      </div>
                      <div class="side">
                        <div class="panel">
                          <h2>Camera Angle</h2>
                          <div class="btns">
                            <button onclick="setYaw(0)">Front</button>
                            <button onclick="setYaw(Math.PI)">Back</button>
                            <button onclick="setYaw(-Math.PI/2)">Left</button>
                            <button onclick="setYaw(Math.PI/2)">Right</button>
                          </div>
                        </div>
                        <div class="panel">
                          <h2>Preview Options</h2>
                          <div class="btns">
                            <button id="btnSpin" onclick="toggleSpin()">Auto-Spin</button>
                            <button id="btnWalk" onclick="toggleWalk()">Walk Pose</button>
                            <button id="btnSkin" class="on" onclick="toggleSkin()">Player Skin</button>
                            <button id="btnArmor" class="on" onclick="toggleArmor()">Armor Layers</button>
                          </div>
                        </div>
                        <div class="panel">
                          <h2>Active 64×32 Armor UV</h2>
                          <canvas id="uv" width="256" height="128"></canvas>
                        </div>
                      </div>
                    </div>
                  </div>
                  <script>
                    const BASE = '/preview/__TOKEN__';
                    const glCanvas = document.getElementById('gl');
                    const gl = glCanvas.getContext('webgl', { alpha: true, antialias: true, premultipliedAlpha: false });

                    // ---- Minimal Shader Program ----
                    const vsSrc = `
                      attribute vec3 aPos;
                      attribute vec3 aNorm;
                      attribute vec2 aUv;
                      uniform mat4 uMvp;
                      uniform mat4 uModel;
                      varying vec2 vUv;
                      varying float vLight;
                      void main() {
                        vUv = aUv;
                        vec3 n = normalize(mat3(uModel) * aNorm);
                        float d1 = max(dot(n, normalize(vec3(0.45, 0.80, 0.55))), 0.0);
                        float d2 = max(dot(n, normalize(vec3(-0.55, 0.35, -0.50))), 0.0);
                        vLight = 0.56 + 0.36 * d1 + 0.16 * d2;
                        gl_Position = uMvp * vec4(aPos, 1.0);
                      }`;
                    const fsSrc = `
                      precision mediump float;
                      uniform sampler2D uTex;
                      varying vec2 vUv;
                      varying float vLight;
                      void main() {
                        vec4 c = texture2D(uTex, vUv);
                        if (c.a < 0.08) discard;
                        gl_FragColor = vec4(c.rgb * vLight, c.a);
                      }`;

                    function compile(type, src) {
                      const s = gl.createShader(type);
                      gl.shaderSource(s, src);
                      gl.compileShader(s);
                      return s;
                    }
                    const prog = gl.createProgram();
                    gl.attachShader(prog, compile(gl.VERTEX_SHADER, vsSrc));
                    gl.attachShader(prog, compile(gl.FRAGMENT_SHADER, fsSrc));
                    gl.linkProgram(prog);
                    gl.useProgram(prog);

                    const locPos = gl.getAttribLocation(prog, 'aPos');
                    const locNorm = gl.getAttribLocation(prog, 'aNorm');
                    const locUv = gl.getAttribLocation(prog, 'aUv');
                    const locMvp = gl.getUniformLocation(prog, 'uMvp');
                    const locModel = gl.getUniformLocation(prog, 'uModel');
                    const locTex = gl.getUniformLocation(prog, 'uTex');

                    // ---- Mat4 helpers ----
                    function m4Ident() { return new Float32Array([1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1]); }
                    function m4Mul(a, b) {
                      const o = new Float32Array(16);
                      for (let c = 0; c < 4; c++) for (let r = 0; r < 4; r++) {
                        o[c*4+r] = a[r]*b[c*4] + a[4+r]*b[c*4+1] + a[8+r]*b[c*4+2] + a[12+r]*b[c*4+3];
                      }
                      return o;
                    }
                    function m4Persp(fov, aspect, near, far) {
                      const f = 1 / Math.tan(fov / 2), nf = 1 / (near - far);
                      return new Float32Array([f/aspect,0,0,0, 0,f,0,0, 0,0,(far+near)*nf,-1, 0,0,2*far*near*nf,0]);
                    }
                    function m4Trans(x, y, z) { return new Float32Array([1,0,0,0, 0,1,0,0, 0,0,1,0, x,y,z,1]); }
                    function m4RotY(a) { const c=Math.cos(a), s=Math.sin(a); return new Float32Array([c,0,-s,0, 0,1,0,0, s,0,c,0, 0,0,0,1]); }
                    function m4RotX(a) { const c=Math.cos(a), s=Math.sin(a); return new Float32Array([1,0,0,0, 0,c,s,0, 0,-s,c,0, 0,0,0,1]); }

                    // ---- Minecraft ModelPart Box Builder (exact MC UV layout) ----
                    function createMcBox(w, h, d, inflate, u, v, texW, texH, mirrorX, ox, oy, oz) {
                      const S = 1 / 16;
                      const x0 = (ox - w/2 - inflate) * S, x1 = (ox + w/2 + inflate) * S;
                      const y0 = (oy - h/2 - inflate) * S, y1 = (oy + h/2 + inflate) * S;
                      const z0 = (oz - d/2 - inflate) * S, z1 = (oz + d/2 + inflate) * S;

                      const pos = [], norm = [], uv = [];
                      function quad(p0, p1, p2, p3, n, u0, v0, uw, vh, flipU) {
                        const ua = (flipU ? (u0 + uw) : u0) / texW;
                        const ub = (flipU ? u0 : (u0 + uw)) / texW;
                        const va = v0 / texH;
                        const vb = (v0 + vh) / texH;
                        const verts = [p0, p1, p2, p0, p2, p3];
                        const uvs = [[ua,va],[ub,va],[ub,vb],[ua,va],[ub,vb],[ua,vb]];
                        for (let i = 0; i < 6; i++) {
                          pos.push(...verts[i]);
                          norm.push(...n);
                          uv.push(...uvs[i]);
                        }
                      }
                      // Front (+Z)
                      quad([x0,y1,z1],[x1,y1,z1],[x1,y0,z1],[x0,y0,z1], [0,0,1], u+d, v+d, w, h, mirrorX);
                      // Back (-Z)
                      quad([x1,y1,z0],[x0,y1,z0],[x0,y0,z0],[x1,y0,z0], [0,0,-1], u+d+w+d, v+d, w, h, mirrorX);
                      // Viewer Left / Model Right (-X)
                      quad([x0,y1,z0],[x0,y1,z1],[x0,y0,z1],[x0,y0,z0], [-1,0,0], mirrorX ? (u+d+w) : u, v+d, d, h, mirrorX);
                      // Viewer Right / Model Left (+X)
                      quad([x1,y1,z1],[x1,y1,z0],[x1,y0,z0],[x1,y0,z1], [1,0,0], mirrorX ? u : (u+d+w), v+d, d, h, mirrorX);
                      // Top (+Y)
                      quad([x0,y1,z0],[x1,y1,z0],[x1,y1,z1],[x0,y1,z1], [0,1,0], u+d, v, w, d, mirrorX);
                      // Bottom (-Y)
                      quad([x0,y0,z1],[x1,y0,z1],[x1,y0,z0],[x0,y0,z0], [0,-1,0], u+d+w, v, w, d, mirrorX);

                      const bPos = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, bPos); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(pos), gl.STATIC_DRAW);
                      const bNorm = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, bNorm); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(norm), gl.STATIC_DRAW);
                      const bUv = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, bUv); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(uv), gl.STATIC_DRAW);
                      return { bPos, bNorm, bUv, count: pos.length / 3 };
                    }

                    // Body part pivot offsets (centered vertically around Y=0, total height 32px -> -16..+16)
                    const skinParts = [
                      // Head (pivot y = +8)
                      { pivot:[0, 8/16, 0], limb:'head', mesh: createMcBox(8,8,8, 0.0, 0,0, 64,64, false, 0,4,0) },
                      { pivot:[0, 8/16, 0], limb:'head', mesh: createMcBox(8,8,8, 0.5, 32,0, 64,64, false, 0,4,0) },
                      // Torso
                      { pivot:[0, 8/16, 0], limb:'body', mesh: createMcBox(8,12,4, 0.0, 16,16, 64,64, false, 0,-6,0) },
                      { pivot:[0, 8/16, 0], limb:'body', mesh: createMcBox(8,12,4, 0.25, 16,32, 64,64, false, 0,-6,0) },
                      // Right Arm (viewer left, -X)
                      { pivot:[-6/16, 6/16, 0], limb:'rarm', mesh: createMcBox(4,12,4, 0.0, 40,16, 64,64, false, 0,-4,0) },
                      { pivot:[-6/16, 6/16, 0], limb:'rarm', mesh: createMcBox(4,12,4, 0.25, 40,32, 64,64, false, 0,-4,0) },
                      // Left Arm (viewer right, +X)
                      { pivot:[6/16, 6/16, 0], limb:'larm', mesh: createMcBox(4,12,4, 0.0, 32,48, 64,64, false, 0,-4,0) },
                      { pivot:[6/16, 6/16, 0], limb:'larm', mesh: createMcBox(4,12,4, 0.25, 48,48, 64,64, false, 0,-4,0) },
                      // Right Leg (-X)
                      { pivot:[-2/16, -4/16, 0], limb:'rleg', mesh: createMcBox(4,12,4, 0.0, 0,16, 64,64, false, 0,-6,0) },
                      { pivot:[-2/16, -4/16, 0], limb:'rleg', mesh: createMcBox(4,12,4, 0.25, 0,32, 64,64, false, 0,-6,0) },
                      // Left Leg (+X)
                      { pivot:[2/16, -4/16, 0], limb:'lleg', mesh: createMcBox(4,12,4, 0.0, 16,48, 64,64, false, 0,-6,0) },
                      { pivot:[2/16, -4/16, 0], limb:'lleg', mesh: createMcBox(4,12,4, 0.25, 0,48, 64,64, false, 0,-6,0) }
                    ];

                    // Inflated armor shells matching Minecraft HumanoidArmorLayer
                    const armorParts = {
                      leggings: [
                        { pivot:[0, 8/16, 0], limb:'body', mesh: createMcBox(8,12,4, 0.55, 16,16, 64,32, false, 0,-6,0) },
                        { pivot:[-2/16, -4/16, 0], limb:'rleg', mesh: createMcBox(4,12,4, 0.55, 0,16, 64,32, false, 0,-6,0) },
                        { pivot:[2/16, -4/16, 0], limb:'lleg', mesh: createMcBox(4,12,4, 0.55, 0,16, 64,32, true, 0,-6,0) }
                      ],
                      boots: [
                        { pivot:[-2/16, -4/16, 0], limb:'rleg', mesh: createMcBox(4,12,4, 1.0, 0,16, 64,32, false, 0,-6,0) },
                        { pivot:[2/16, -4/16, 0], limb:'lleg', mesh: createMcBox(4,12,4, 1.0, 0,16, 64,32, true, 0,-6,0) }
                      ],
                      chestplate: [
                        { pivot:[0, 8/16, 0], limb:'body', mesh: createMcBox(8,12,4, 1.0, 16,16, 64,32, false, 0,-6,0) },
                        { pivot:[-6/16, 6/16, 0], limb:'rarm', mesh: createMcBox(4,12,4, 1.0, 40,16, 64,32, false, 0,-4,0) },
                        { pivot:[6/16, 6/16, 0], limb:'larm', mesh: createMcBox(4,12,4, 1.0, 40,16, 64,32, true, 0,-4,0) }
                      ],
                      helmet: [
                        { pivot:[0, 8/16, 0], limb:'head', mesh: createMcBox(8,8,8, 1.0, 0,0, 64,32, false, 0,4,0) }
                      ]
                    };

                    function makeTexture(img) {
                      const t = gl.createTexture();
                      gl.bindTexture(gl.TEXTURE_2D, t);
                      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
                      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
                      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
                      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
                      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, img);
                      return t;
                    }

                    // Fallback skin canvas if player skin hasn't cached yet
                    const fallbackSkinCanvas = document.createElement('canvas');
                    fallbackSkinCanvas.width = 64; fallbackSkinCanvas.height = 64;
                    const fctx = fallbackSkinCanvas.getContext('2d');
                    fctx.fillStyle = '#d2a679'; fctx.fillRect(0,0,64,64);
                    fctx.fillStyle = '#3b2b20'; fctx.fillRect(8,8,8,2); fctx.fillRect(10,12,4,1);
                    fctx.fillStyle = '#1f2937'; fctx.fillRect(9,11,2,1); fctx.fillRect(13,11,2,1);
                    let skinTex = makeTexture(fallbackSkinCanvas);
                    let skinLoaded = false;

                    const slotTextures = {};
                    let yaw = 0.35, pitch = 0.14, zoom = 3.15;
                    let autoSpin = false, walkPose = false, showSkin = true, showArmor = true;
                    let dragging = false, lastX = 0, lastY = 0;

                    glCanvas.addEventListener('pointerdown', e => { dragging = true; lastX = e.clientX; lastY = e.clientY; glCanvas.setPointerCapture(e.pointerId); });
                    glCanvas.addEventListener('pointerup', () => dragging = false);
                    glCanvas.addEventListener('pointermove', e => {
                      if (!dragging) return;
                      yaw += (e.clientX - lastX) * 0.01;
                      pitch = Math.max(-1.1, Math.min(1.1, pitch + (e.clientY - lastY) * 0.01));
                      lastX = e.clientX; lastY = e.clientY;
                    });
                    glCanvas.addEventListener('wheel', e => {
                      e.preventDefault();
                      zoom = Math.max(1.8, Math.min(5.5, zoom + e.deltaY * 0.002));
                    }, { passive: false });

                    function setYaw(a) { yaw = a; pitch = 0.12; }
                    function toggleSpin() { autoSpin = !autoSpin; document.getElementById('btnSpin').classList.toggle('on', autoSpin); }
                    function toggleWalk() { walkPose = !walkPose; document.getElementById('btnWalk').classList.toggle('on', walkPose); }
                    function toggleSkin() { showSkin = !showSkin; document.getElementById('btnSkin').classList.toggle('on', showSkin); }
                    function toggleArmor() { showArmor = !showArmor; document.getElementById('btnArmor').classList.toggle('on', showArmor); }

                    function drawPart(part, tex, rootMat, vpMat, swing) {
                      let m = m4Mul(rootMat, m4Trans(part.pivot[0], part.pivot[1], part.pivot[2]));
                      if (swing !== 0) {
                        if (part.limb === 'rarm' || part.limb === 'lleg') m = m4Mul(m, m4RotX(swing));
                        else if (part.limb === 'larm' || part.limb === 'rleg') m = m4Mul(m, m4RotX(-swing));
                      }
                      const mvp = m4Mul(vpMat, m);
                      gl.uniformMatrix4fv(locModel, false, m);
                      gl.uniformMatrix4fv(locMvp, false, mvp);
                      gl.activeTexture(gl.TEXTURE0);
                      gl.bindTexture(gl.TEXTURE_2D, tex);
                      gl.uniform1i(locTex, 0);

                      gl.bindBuffer(gl.ARRAY_BUFFER, part.mesh.bPos); gl.enableVertexAttribArray(locPos); gl.vertexAttribPointer(locPos, 3, gl.FLOAT, false, 0, 0);
                      gl.bindBuffer(gl.ARRAY_BUFFER, part.mesh.bNorm); gl.enableVertexAttribArray(locNorm); gl.vertexAttribPointer(locNorm, 3, gl.FLOAT, false, 0, 0);
                      gl.bindBuffer(gl.ARRAY_BUFFER, part.mesh.bUv); gl.enableVertexAttribArray(locUv); gl.vertexAttribPointer(locUv, 2, gl.FLOAT, false, 0, 0);
                      gl.drawArrays(gl.TRIANGLES, 0, part.mesh.count);
                    }

                    function render(t) {
                      if (autoSpin && !dragging) yaw += 0.012;
                      gl.viewport(0, 0, glCanvas.width, glCanvas.height);
                      gl.clearColor(0, 0, 0, 0);
                      gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
                      gl.enable(gl.DEPTH_TEST);
                      gl.enable(gl.BLEND);
                      gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);

                      const proj = m4Persp(0.68, glCanvas.width / glCanvas.height, 0.1, 30.0);
                      const view = m4Trans(0, 0.05, -zoom);
                      const vp = m4Mul(proj, view);
                      const root = m4Mul(m4RotX(pitch), m4RotY(yaw));
                      const swing = walkPose ? Math.sin(t * 0.005) * 0.55 : 0;

                      if (showSkin && skinTex) {
                        for (const p of skinParts) drawPart(p, skinTex, root, vp, swing);
                      }
                      if (showArmor) {
                        for (const slot of ['leggings', 'boots', 'chestplate', 'helmet']) {
                          const tex = slotTextures[slot];
                          if (!tex) continue;
                          for (const p of armorParts[slot]) drawPart(p, tex, root, vp, swing);
                        }
                      }
                      requestAnimationFrame(render);
                    }
                    requestAnimationFrame(render);

                    // ---- Live Polling (350ms) ----
                    let lastVersion = -1;
                    let activeSlot = '__SLOT_ID__';

                    function loadImg(url, onLoad) {
                      const img = new Image();
                      img.crossOrigin = 'anonymous';
                      img.onload = () => onLoad(img);
                      img.src = url + '?t=' + Date.now();
                    }

                    async function pollState() {
                      try {
                        const r = await fetch(BASE + '/state.json?t=' + Date.now(), { cache: 'no-store' });
                        if (!r.ok) return;
                        const s = await r.json();
                        if (s.hasSkin && !skinLoaded) {
                          skinLoaded = true;
                          loadImg(BASE + '/skin.png', img => { skinTex = makeTexture(img); });
                        }
                        if (s.version !== lastVersion) {
                          lastVersion = s.version;
                          activeSlot = s.slot;
                          document.getElementById('title').textContent = s.name;
                          document.getElementById('status').textContent = 'LIVE · stroke #' + s.version;
                          for (const slot of s.slots) {
                            loadImg(BASE + '/texture/' + slot + '.png', img => {
                              slotTextures[slot] = makeTexture(img);
                              if (slot === activeSlot) {
                                const uvCtx = document.getElementById('uv').getContext('2d');
                                uvCtx.imageSmoothingEnabled = false;
                                uvCtx.clearRect(0, 0, 256, 128);
                                uvCtx.drawImage(img, 0, 0, 256, 128);
                              }
                            });
                          }
                        }
                      } catch (_) {}
                    }
                    pollState();
                    setInterval(pollState, 350);
                  </script>
                </body>
                </html>
                """;
        return html
                .replace("__NAME__", escapeHtml(design.getName()))
                .replace("__BRAND__", escapeHtml(design.getBrand()))
                .replace("__COLLECTION__", escapeHtml(design.getCollection()))
                .replace("__DESIGNER__", escapeHtml(design.getDesignerName()))
                .replace("__SLOT_LABEL__", escapeHtml(design.getSlot().getDisplayName()))
                .replace("__TOKEN__", token)
                .replace("__SLOT_ID__", design.getSlot().getId());
    }
}
