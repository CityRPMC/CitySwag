package com.cityswag.web;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.ResourcePack;
import com.cityswag.managers.Manager;
import com.cityswag.utils.Configuration;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Lightweight embedded HTTP server hosting:
 *  1. Private per-session "TEST FIT" stacked resource packs while painting.
 *  2. A single combined stacked resource pack containing all newly published designs that have
 *     not yet been globally synced into Nexo, loaded manually on demand via /swag sync.
 */
public class TempPackServer extends Manager {

    private static final long PACK_TTL_MS = 30L * 60_000L;
    private static final long UNSYNCED_TTL_MS = 24L * 3600_000L;

    private final Map<String, HostedPack> packs = new ConcurrentHashMap<>();
    private final Map<UUID, LoadedUnsynced> playerUnsyncedState = new ConcurrentHashMap<>();
    private final AtomicInteger unsyncedRevision = new AtomicInteger(0);
    private volatile PackHandle currentUnsyncedBundle;
    private volatile int currentUnsyncedRev = 0;

    private HttpServer server;

    private record HostedPack(byte[] zipBytes, long expiresAt) {}
    private record LoadedUnsynced(int revision, UUID packUuid) {}

    public record PackHandle(
            UUID packUuid,
            String packId,
            String url,
            byte[] sha1,
            Map<Garment, String> assetIds
    ) {}

    public record AssetSpec(String layer, int[] pixels64x32, boolean itemSprite16) {
        public AssetSpec(String layer, int[] pixels64x32) {
            this(layer, pixels64x32, layer == null);
        }
    }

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
        Map<String, AssetSpec> specs = new HashMap<>();
        for (Map.Entry<Garment, int[]> e : outfitPixels.entrySet()) {
            if (e.getValue() == null) continue;
            String assetId = "testfit_" + packId + "_" + e.getKey().id();
            assetIds.put(e.getKey(), assetId);
            specs.put(assetId, new AssetSpec(e.getKey().layer, e.getValue()));
        }
        return hostSpecs(packUuid, packId, specs, assetIds, PACK_TTL_MS);
    }

    /** Rebuilds the single combined stacked pack for all currently unsynced live designs. */
    public void rebuildUnsyncedBundle(List<Design> unsyncedDesigns) {
        if (server == null) return;
        if (unsyncedDesigns == null || unsyncedDesigns.isEmpty()) {
            clearUnsyncedBundle();
            return;
        }

        Map<String, AssetSpec> specs = new HashMap<>();
        for (Design d : unsyncedDesigns) {
            int[] px = CitySwag.getDesignManager().readDesignPixels(d);
            if (px != null) {
                specs.put(d.getId(), new AssetSpec(d.getType().layer, px));
            }
        }
        if (specs.isEmpty()) {
            clearUnsyncedBundle();
            return;
        }

        int rev = unsyncedRevision.incrementAndGet();
        String oldPackId = currentUnsyncedBundle != null ? currentUnsyncedBundle.packId() : null;
        UUID packUuid = UUID.randomUUID();
        String packId = "unsynced_v" + rev + "_" + packUuid.toString().replace("-", "").substring(0, 6);

        PackHandle built = hostSpecs(packUuid, packId, specs, Map.of(), UNSYNCED_TTL_MS);
        if (built != null) {
            this.currentUnsyncedBundle = built;
            this.currentUnsyncedRev = rev;
            if (oldPackId != null) packs.remove(oldPackId);
        }
    }

    public boolean hasUnsyncedBundle() {
        return server != null && currentUnsyncedBundle != null && currentUnsyncedRev > 0;
    }

    public boolean hasPlayerLoadedCurrentRevision(Player player) {
        int rev = this.currentUnsyncedRev;
        if (rev <= 0) return true;
        if (player == null) return false;
        LoadedUnsynced prev = playerUnsyncedState.get(player.getUniqueId());
        return prev != null && prev.revision() == rev;
    }

    /** Sends a clickable /swag sync chat hint if new unsynced designs exist and the player hasn't synced them yet. */
    public void notifySyncHintIfNeeded(Player player) {
        if (player == null || !player.isOnline() || !hasUnsyncedBundle()) return;
        if (hasPlayerLoadedCurrentRevision(player)) return;
        com.cityswag.utils.Text.send(player, "sync-hint");
    }

    /** Pushes the current combined unsynced pack to {@code player} if they don't already have this revision loaded. */
    public boolean ensurePlayerHasUnsyncedPack(Player player) {
        return syncPlayerUnsyncedPack(player, false);
    }

    /**
     * Manually pushes the current combined unsynced pack to {@code player}.
     * When {@code force} is true (e.g. {@code /swag sync}), re-sends the pack even if the revision was already sent.
     */
    public boolean syncPlayerUnsyncedPack(Player player, boolean force) {
        PackHandle bundle = this.currentUnsyncedBundle;
        int rev = this.currentUnsyncedRev;
        if (server == null || bundle == null || rev <= 0 || player == null || !player.isOnline()) {
            return false;
        }

        LoadedUnsynced prev = playerUnsyncedState.get(player.getUniqueId());
        if (!force && prev != null && prev.revision() == rev) {
            return false;
        }
        if (prev != null) {
            player.removeResourcePack(prev.packUuid());
        }
        playerUnsyncedState.put(player.getUniqueId(), new LoadedUnsynced(rev, bundle.packUuid()));
        player.addResourcePack(bundle.packUuid(), bundle.url(), bundle.sha1(),
                "CitySwag: loading newly published textures.", false);
        return true;
    }

    public void forgetPlayer(UUID playerUuid) {
        playerUnsyncedState.remove(playerUuid);
    }

    /** Clears the unsynced bundle after a global Nexo sync and unloads temp packs from online players. */
    public void clearUnsyncedBundle() {
        PackHandle old = this.currentUnsyncedBundle;
        this.currentUnsyncedBundle = null;
        this.currentUnsyncedRev = 0;
        if (old != null) packs.remove(old.packId());

        for (Map.Entry<UUID, LoadedUnsynced> e : List.copyOf(playerUnsyncedState.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && p.isOnline()) {
                p.removeResourcePack(e.getValue().packUuid());
            }
        }
        playerUnsyncedState.clear();
    }

    private PackHandle hostSpecs(UUID packUuid, String packId, Map<String, AssetSpec> specs, Map<Garment, String> assetIds, long ttlMs) {
        try {
            byte[] zip = buildZipFromSpecs(specs);
            byte[] sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
            long now = System.currentTimeMillis();
            packs.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
            packs.put(packId, new HostedPack(zip, now + ttlMs));
            return new PackHandle(packUuid, packId, publicBaseUrl() + "/packs/" + packId + ".zip", sha1, assetIds);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to build temporary preview pack", ex);
            return null;
        }
    }

    public void removePack(String packId) {
        if (packId != null) packs.remove(packId);
    }

    /** Pure static ZIP generator for JUnit verification. */
    public static byte[] buildTestFitZip(String packId, Map<Garment, int[]> outfitPixels) throws IOException {
        Map<String, AssetSpec> specs = new HashMap<>();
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

                String ns = ResourcePack.NAMESPACE;
                if (spec.itemSprite16() || spec.layer() == null) {
                    BufferedImage img16 = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
                    for (int y = 0; y < 16; y++) {
                        for (int x = 0; x < 16; x++) {
                            img16.setRGB(x, y, spec.pixels64x32()[y * 64 + x]);
                        }
                    }
                    ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
                    ImageIO.write(img16, "PNG", pngOut);
                    putEntry(zos, "assets/" + ns + "/textures/item/" + assetId + ".png", pngOut.toByteArray());

                    String modelJson = "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\""
                            + ns + ":item/" + assetId + "\"}}";
                    putEntry(zos, "assets/" + ns + "/models/item/" + assetId + ".json",
                            modelJson.getBytes(StandardCharsets.UTF_8));

                    String itemDefJson = "{\"model\":{\"type\":\"minecraft:model\",\"model\":\""
                            + ns + ":item/" + assetId + "\"}}";
                    putEntry(zos, "assets/" + ns + "/items/" + assetId + ".json",
                            itemDefJson.getBytes(StandardCharsets.UTF_8));
                    continue;
                }

                BufferedImage img = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
                img.setRGB(0, 0, 64, 32, spec.pixels64x32(), 0, 64);
                ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
                ImageIO.write(img, "PNG", pngOut);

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
        playerUnsyncedState.clear();
        currentUnsyncedBundle = null;
        currentUnsyncedRev = 0;
    }
}
