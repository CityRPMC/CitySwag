package com.cityswag.web;

import com.cityswag.CitySwag;
import com.cityswag.designs.Garment;
import com.cityswag.designs.ResourcePack;
import com.cityswag.managers.Manager;
import com.cityswag.utils.Configuration;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Lightweight embedded HTTP server hosting tiny (~5 KB) temporary per-player stacked resource packs
 * for in-game "TEST FIT" previews and newly published unsynced garments.
 */
public class TempPackServer extends Manager {

    private static final long PACK_TTL_MS = 25L * 60_000L;

    private final Map<String, HostedPack> packs = new ConcurrentHashMap<>();
    private HttpServer server;

    private record HostedPack(byte[] zipBytes, long expiresAt) {}

    public record PackHandle(
            UUID packUuid,
            String packId,
            String url,
            byte[] sha1,
            Map<Garment, String> assetIds
    ) {}

    public TempPackServer(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        if (!Configuration.getConfig().getBoolean("settings.temp-pack-server.enabled", true)) {
            return;
        }
        String host = Configuration.getConfig().getString("settings.temp-pack-server.bind-host", "0.0.0.0");
        int port = Configuration.getConfig().getInt("settings.temp-pack-server.port", 8765);
        try {
            server = HttpServer.create(new InetSocketAddress(host, port), 0);
            server.createContext("/packs/", this::handlePackRequest);
            server.setExecutor(Executors.newFixedThreadPool(2));
            server.start();
            plugin.getLogger().info("Temp pack server listening on " + host + ":" + port);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not bind temp pack server on port " + port, ex);
            server = null;
        }
    }

    public boolean isRunning() {
        return server != null;
    }

    private String publicBaseUrl() {
        String base = Configuration.getConfig().getString("settings.temp-pack-server.public-url", "http://localhost:8765");
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    /** Registers a temporary Test Fit pack for an outfit and returns its downloadable handle. */
    public PackHandle registerTestFitPack(Map<Garment, int[]> outfitPixels) {
        if (server == null || outfitPixels == null || outfitPixels.isEmpty()) return null;
        UUID packUuid = UUID.randomUUID();
        String packId = packUuid.toString().replace("-", "").substring(0, 12);

        Map<Garment, String> assetIds = new EnumMap<>(Garment.class);
        Map<String, AssetSpec> specs = new ConcurrentHashMap<>();
        for (Map.Entry<Garment, int[]> e : outfitPixels.entrySet()) {
            if (e.getValue() == null) continue;
            String assetId = "testfit_" + packId + "_" + e.getKey().id();
            assetIds.put(e.getKey(), assetId);
            specs.put(assetId, new AssetSpec(e.getKey().layer, e.getValue()));
        }
        return hostSpecs(packUuid, packId, specs, assetIds);
    }

    /** Registers a single-design temporary pack using its real published assetId (cityswag:<designId>). */
    public PackHandle registerPublishedDesignPack(Garment garment, String designId, int[] pixels64x32) {
        if (server == null || garment == null || designId == null || pixels64x32 == null) return null;
        UUID packUuid = UUID.randomUUID();
        String packId = "pub_" + designId;
        Map<Garment, String> assetIds = Map.of(garment, designId);
        Map<String, AssetSpec> specs = Map.of(designId, new AssetSpec(garment.layer, pixels64x32));
        return hostSpecs(packUuid, packId, specs, assetIds);
    }

    private PackHandle hostSpecs(UUID packUuid, String packId, Map<String, AssetSpec> specs, Map<Garment, String> assetIds) {
        try {
            byte[] zip = buildZipFromSpecs(specs);
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
            long now = System.currentTimeMillis();
            packs.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
            packs.put(packId, new HostedPack(zip, now + PACK_TTL_MS));
            return new PackHandle(packUuid, packId, publicBaseUrl() + "/packs/" + packId + ".zip", sha1, assetIds);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to build temporary preview pack", ex);
            return null;
        }
    }

    public void removePack(String packId) {
        if (packId != null) packs.remove(packId);
    }

    public record AssetSpec(String layer, int[] pixels64x32) {}

    /** Pure static ZIP generator for JUnit verification. */
    public static byte[] buildTestFitZip(String packId, Map<Garment, int[]> outfitPixels) throws IOException {
        Map<String, AssetSpec> specs = new ConcurrentHashMap<>();
        for (Map.Entry<Garment, int[]> e : outfitPixels.entrySet()) {
            if (e.getValue() == null) continue;
            specs.put("testfit_" + packId + "_" + e.getKey().id(), new AssetSpec(e.getKey().layer, e.getValue()));
        }
        return buildZipFromSpecs(specs);
    }

    public static byte[] buildZipFromSpecs(Map<String, AssetSpec> specs) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            String mcmeta = "{\"pack\":{\"pack_format\":55,\"supported_formats\":[46,99],\"description\":\"CitySwag Preview\"}}";
            putEntry(zos, "pack.mcmeta", mcmeta.getBytes(StandardCharsets.UTF_8));

            for (Map.Entry<String, AssetSpec> e : specs.entrySet()) {
                String assetId = e.getKey();
                AssetSpec spec = e.getValue();

                BufferedImage img = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
                img.setRGB(0, 0, 64, 32, spec.pixels64x32(), 0, 64);
                ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
                ImageIO.write(img, "PNG", pngOut);

                String ns = ResourcePack.NAMESPACE;
                putEntry(zos, "assets/" + ns + "/textures/entity/equipment/" + spec.layer() + "/" + assetId + ".png",
                        pngOut.toByteArray());

                String eqJson = "{\"layers\":{\"" + spec.layer() + "\":[{\"texture\":\"" + ns + ":" + assetId + "\"}]}}";
                putEntry(zos, "assets/" + ns + "/equipment/" + assetId + ".json",
                        eqJson.getBytes(StandardCharsets.UTF_8));
            }
        }
        return baos.toByteArray();
    }

    private static void putEntry(ZipOutputStream zos, String path, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(path);
        entry.setTime(0L);
        zos.putNextEntry(entry);
        zos.write(bytes);
        zos.closeEntry();
    }

    private void handlePackRequest(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Cache-Control", "no-store, max-age=0");
        String path = ex.getRequestURI().getPath();
        String name = path.substring("/packs/".length());
        if (!name.endsWith(".zip")) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        String packId = name.substring(0, name.length() - 4);
        HostedPack hosted = packs.get(packId);
        if (hosted == null || hosted.expiresAt() < System.currentTimeMillis()) {
            packs.remove(packId);
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        ex.getResponseHeaders().set("Content-Type", "application/zip");
        ex.sendResponseHeaders(200, hosted.zipBytes().length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(hosted.zipBytes());
        }
    }

    @Override
    public void close() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        packs.clear();
    }
}
