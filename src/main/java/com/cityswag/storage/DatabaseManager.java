package com.cityswag.storage;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DesignStatus;
import com.cityswag.model.FactoryMachine;
import com.cityswag.model.GarmentSlot;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.map.MapView;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * High-performance persistence engine with O(1) main-thread caches and a single
 * serialized background database executor ("CitySwag-Database") so zero SQL I/O
 * ever blocks the Paper server tick thread at runtime.
 */
public class DatabaseManager {
    private final CitySwagPlugin plugin;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CitySwag-Database");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, ClothingDesign> designCache = new ConcurrentHashMap<>();
    private final Map<UUID, PlacedEasel> easelCache = new ConcurrentHashMap<>();
    private final Map<FactoryMachine.BlockKey, FactoryMachine> factoryCache = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Integer>> playerPalettes = new ConcurrentHashMap<>(); // uuid -> (name -> rgb)
    private final Map<UUID, Set<UUID>> brandTrusts = new ConcurrentHashMap<>();               // owner -> trusted employees
    private final Map<String, Map<UUID, Integer>> designVotes = new ConcurrentHashMap<>();    // designId -> (voter -> +1/-1)
    private final Map<UUID, byte[]> inventorySnapshots = new ConcurrentHashMap<>();
    private final Map<String, byte[]> pocketCache = new ConcurrentHashMap<>();                // garmentUuid -> serialized ItemStack[]
    private final Queue<Integer> freeMapIds = new ConcurrentLinkedQueue<>();
    private final Set<Integer> knownMapIds = ConcurrentHashMap.newKeySet();

    private Connection connection;
    private boolean mysql;

    public record PlacedEasel(
            UUID frameUuid,
            String worldName,
            int x,
            int y,
            int z,
            BlockFace facing,
            UUID ownerUuid
    ) {
        public Location toLocation() {
            World world = Bukkit.getWorld(worldName);
            return world != null ? new Location(world, x, y, z) : null;
        }
    }

    public DatabaseManager(CitySwagPlugin plugin) {
        this.plugin = plugin;
    }

    public void init() throws SQLException {
        String type = plugin.getConfig().getString("database.type", "sqlite").toLowerCase(Locale.ROOT);
        this.mysql = type.equals("mysql") || type.equals("mariadb");

        if (mysql) {
            String host = plugin.getConfig().getString("database.mysql.host", "localhost");
            int port = plugin.getConfig().getInt("database.mysql.port", 3306);
            String db = plugin.getConfig().getString("database.mysql.database", "cityswag");
            String user = plugin.getConfig().getString("database.mysql.username", "root");
            String pass = plugin.getConfig().getString("database.mysql.password", "");
            String params = plugin.getConfig().getString("database.mysql.params", "useSSL=false&allowPublicKeyRetrieval=true");
            this.connection = DriverManager.getConnection("jdbc:mysql://" + host + ":" + port + "/" + db + "?" + params, user, pass);
        } else {
            File dataFolder = plugin.getDataFolder();
            if (!dataFolder.exists()) dataFolder.mkdirs();
            File dbFile = new File(dataFolder, plugin.getConfig().getString("database.sqlite.file", "cityswag.db"));
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
            }
        }

        createTables();
        migrateLegacyColumns();
        loadCaches();
    }

    private void createTables() throws SQLException {
        String blobType = mysql ? "MEDIUMBLOB" : "BLOB";
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_designs (
                        id VARCHAR(64) PRIMARY KEY,
                        name VARCHAR(128) NOT NULL,
                        brand VARCHAR(128) NOT NULL,
                        collection VARCHAR(128) NOT NULL,
                        designer_uuid VARCHAR(36) NOT NULL,
                        designer_name VARCHAR(64) NOT NULL,
                        slot VARCHAR(32) NOT NULL,
                        primary_color INT NOT NULL,
                        max_editions INT NOT NULL DEFAULT 0,
                        minted_count INT NOT NULL DEFAULT 0,
                        master_count INT NOT NULL DEFAULT 0,
                        status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
                        synced_to_nexo BOOLEAN NOT NULL DEFAULT 0,
                        likes INT NOT NULL DEFAULT 0,
                        dislikes INT NOT NULL DEFAULT 0,
                        pixels %s NOT NULL,
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    );
                    """.formatted(blobType));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_votes (
                        design_id VARCHAR(64) NOT NULL,
                        voter_uuid VARCHAR(36) NOT NULL,
                        vote INT NOT NULL,
                        PRIMARY KEY (design_id, voter_uuid)
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_palettes (
                        player_uuid VARCHAR(36) NOT NULL,
                        color_name VARCHAR(32) NOT NULL,
                        rgb INT NOT NULL,
                        PRIMARY KEY (player_uuid, color_name)
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_brand_trusts (
                        owner_uuid VARCHAR(36) NOT NULL,
                        trusted_uuid VARCHAR(36) NOT NULL,
                        PRIMARY KEY (owner_uuid, trusted_uuid)
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_map_pool (
                        map_id INT PRIMARY KEY,
                        in_use BOOLEAN NOT NULL DEFAULT 0
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_factories (
                        world_name VARCHAR(64) NOT NULL,
                        x INT NOT NULL,
                        y INT NOT NULL,
                        z INT NOT NULL,
                        owner_uuid VARCHAR(36) NOT NULL,
                        facing VARCHAR(16) NOT NULL,
                        calibration_score INT NOT NULL DEFAULT 0,
                        calibrated_batches INT NOT NULL DEFAULT 0,
                        active_batch_id VARCHAR(64) NOT NULL DEFAULT '',
                        deadline_ms BIGINT NOT NULL DEFAULT 0,
                        active_design_id VARCHAR(64) NOT NULL DEFAULT '',
                        active_quality INT NOT NULL DEFAULT 0,
                        active_infusions VARCHAR(255) NOT NULL DEFAULT '',
                        PRIMARY KEY (world_name, x, y, z)
                    );
                    """);

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_pockets (
                        garment_uuid VARCHAR(36) PRIMARY KEY,
                        contents %s NOT NULL
                    );
                    """.formatted(blobType));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_inventory_snapshots (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        inventory_data %s NOT NULL,
                        saved_at BIGINT NOT NULL
                    );
                    """.formatted(blobType));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS cityswag_easels (
                        frame_uuid VARCHAR(36) PRIMARY KEY,
                        world_name VARCHAR(64) NOT NULL,
                        x INT NOT NULL,
                        y INT NOT NULL,
                        z INT NOT NULL,
                        facing VARCHAR(16) NOT NULL,
                        owner_uuid VARCHAR(36) NOT NULL
                    );
                    """);
        }
    }

    private void migrateLegacyColumns() {
        ensureColumn("cityswag_designs", "master_count", "INT NOT NULL DEFAULT 0");
        ensureColumn("cityswag_designs", "status", "VARCHAR(32) NOT NULL DEFAULT 'DRAFT'");
        ensureColumn("cityswag_designs", "likes", "INT NOT NULL DEFAULT 0");
        ensureColumn("cityswag_designs", "dislikes", "INT NOT NULL DEFAULT 0");
    }

    private void ensureColumn(String table, String column, String definition) {
        try (Statement st = connection.createStatement()) {
            st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException ignored) {
            // Column already exists
        }
    }

    private void loadCaches() throws SQLException {
        designCache.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_designs")) {
            while (rs.next()) {
                DesignStatus status = parseStatus(rs);
                ClothingDesign d = new ClothingDesign(
                        rs.getString("id"),
                        rs.getString("name"),
                        rs.getString("brand"),
                        rs.getString("collection"),
                        UUID.fromString(rs.getString("designer_uuid")),
                        rs.getString("designer_name"),
                        GarmentSlot.fromId(rs.getString("slot")),
                        rs.getInt("primary_color"),
                        rs.getInt("max_editions"),
                        rs.getInt("minted_count"),
                        rs.getInt("master_count"),
                        status,
                        rs.getBoolean("synced_to_nexo"),
                        rs.getInt("likes"),
                        rs.getInt("dislikes"),
                        ClothingDesign.deserializePixels(rs.getBytes("pixels")),
                        rs.getLong("created_at"),
                        rs.getLong("updated_at")
                );
                designCache.put(d.getId(), d);
            }
        }

        designVotes.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_votes")) {
            while (rs.next()) {
                designVotes.computeIfAbsent(rs.getString("design_id"), k -> new ConcurrentHashMap<>())
                        .put(UUID.fromString(rs.getString("voter_uuid")), rs.getInt("vote"));
            }
        }

        playerPalettes.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_palettes")) {
            while (rs.next()) {
                playerPalettes.computeIfAbsent(UUID.fromString(rs.getString("player_uuid")), k -> new ConcurrentHashMap<>())
                        .put(rs.getString("color_name"), rs.getInt("rgb"));
            }
        }

        brandTrusts.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_brand_trusts")) {
            while (rs.next()) {
                brandTrusts.computeIfAbsent(UUID.fromString(rs.getString("owner_uuid")), k -> ConcurrentHashMap.newKeySet())
                        .add(UUID.fromString(rs.getString("trusted_uuid")));
            }
        }

        freeMapIds.clear();
        knownMapIds.clear();
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("UPDATE cityswag_map_pool SET in_use = 0");
            try (ResultSet rs = st.executeQuery("SELECT map_id FROM cityswag_map_pool")) {
                while (rs.next()) {
                    int id = rs.getInt("map_id");
                    knownMapIds.add(id);
                    freeMapIds.add(id);
                }
            }
        }

        factoryCache.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_factories")) {
            while (rs.next()) {
                FactoryMachine.BlockKey key = new FactoryMachine.BlockKey(
                        rs.getString("world_name"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));
                BlockFace facing = BlockFace.NORTH;
                try {
                    facing = BlockFace.valueOf(rs.getString("facing"));
                } catch (IllegalArgumentException ignored) {}
                String rawInf = rs.getString("active_infusions");
                List<String> infs = (rawInf == null || rawInf.isBlank())
                        ? List.of()
                        : Arrays.asList(rawInf.split(","));
                factoryCache.put(key, new FactoryMachine(
                        key,
                        UUID.fromString(rs.getString("owner_uuid")),
                        facing,
                        rs.getInt("calibration_score"),
                        rs.getInt("calibrated_batches"),
                        rs.getString("active_batch_id"),
                        rs.getLong("deadline_ms"),
                        rs.getString("active_design_id"),
                        rs.getInt("active_quality"),
                        infs
                ));
            }
        }

        pocketCache.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_pockets")) {
            while (rs.next()) {
                pocketCache.put(rs.getString("garment_uuid"), rs.getBytes("contents"));
            }
        }

        inventorySnapshots.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT player_uuid, inventory_data FROM cityswag_inventory_snapshots")) {
            while (rs.next()) {
                inventorySnapshots.put(UUID.fromString(rs.getString("player_uuid")), rs.getBytes("inventory_data"));
            }
        }

        easelCache.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_easels")) {
            while (rs.next()) {
                UUID frameUuid = UUID.fromString(rs.getString("frame_uuid"));
                BlockFace facing = BlockFace.NORTH;
                try {
                    facing = BlockFace.valueOf(rs.getString("facing"));
                } catch (IllegalArgumentException ignored) {}
                easelCache.put(frameUuid, new PlacedEasel(
                        frameUuid,
                        rs.getString("world_name"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        facing,
                        UUID.fromString(rs.getString("owner_uuid"))
                ));
            }
        }
    }

    private DesignStatus parseStatus(ResultSet rs) throws SQLException {
        String raw = rs.getString("status");
        if (raw != null && !raw.isBlank()) {
            try {
                return DesignStatus.valueOf(raw);
            } catch (IllegalArgumentException ignored) {}
        }
        return DesignStatus.DRAFT;
    }

    private void executeAsync(SqlTask task) {
        dbExecutor.submit(() -> {
            try {
                task.run(connection);
            } catch (SQLException e) {
                plugin.getLogger().severe("Database write failed: " + e.getMessage());
            }
        });
    }

    @FunctionalInterface
    private interface SqlTask {
        void run(Connection conn) throws SQLException;
    }

    // ---- Designs ----

    public void saveDesign(ClothingDesign design) {
        designCache.put(design.getId(), design);
        byte[] pixelSnapshot = design.serializePixels();
        String id = design.getId();
        String name = design.getName();
        String brand = design.getBrand();
        String collection = design.getCollection();
        String designerUuid = design.getDesignerUuid().toString();
        String designerName = design.getDesignerName();
        String slot = design.getSlot().getId();
        int primaryColor = design.getPrimaryColorRgb();
        int maxEditions = design.getMaxEditions();
        int mintedCount = design.getMintedCount();
        int masterCount = design.getMasterCount();
        String status = design.getStatus().name();
        boolean synced = design.isSyncedToNexo();
        int likes = design.getLikes();
        int dislikes = design.getDislikes();
        long createdAt = design.getCreatedAt();
        long updatedAt = design.getUpdatedAt();

        executeAsync(conn -> {
            String sql = mysql
                    ? """
                      INSERT INTO cityswag_designs (id, name, brand, collection, designer_uuid, designer_name, slot, primary_color,
                          max_editions, minted_count, master_count, status, synced_to_nexo, likes, dislikes, pixels, created_at, updated_at)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                      ON DUPLICATE KEY UPDATE
                          name=VALUES(name), brand=VALUES(brand), collection=VALUES(collection),
                          designer_name=VALUES(designer_name), primary_color=VALUES(primary_color),
                          max_editions=VALUES(max_editions), minted_count=VALUES(minted_count),
                          master_count=VALUES(master_count), status=VALUES(status),
                          synced_to_nexo=VALUES(synced_to_nexo), likes=VALUES(likes),
                          dislikes=VALUES(dislikes), pixels=VALUES(pixels), updated_at=VALUES(updated_at)
                      """
                    : """
                      INSERT OR REPLACE INTO cityswag_designs (id, name, brand, collection, designer_uuid, designer_name, slot, primary_color,
                          max_editions, minted_count, master_count, status, synced_to_nexo, likes, dislikes, pixels, created_at, updated_at)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                      """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, id);
                ps.setString(2, name);
                ps.setString(3, brand);
                ps.setString(4, collection);
                ps.setString(5, designerUuid);
                ps.setString(6, designerName);
                ps.setString(7, slot);
                ps.setInt(8, primaryColor);
                ps.setInt(9, maxEditions);
                ps.setInt(10, mintedCount);
                ps.setInt(11, masterCount);
                ps.setString(12, status);
                ps.setBoolean(13, synced);
                ps.setInt(14, likes);
                ps.setInt(15, dislikes);
                ps.setBytes(16, pixelSnapshot);
                ps.setLong(17, createdAt);
                ps.setLong(18, updatedAt);
                ps.executeUpdate();
            }
        });
    }

    public void deleteDesign(String id) {
        designCache.remove(id);
        designVotes.remove(id);
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM cityswag_designs WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM cityswag_votes WHERE design_id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    public ClothingDesign getDesign(String id) {
        return id == null ? null : designCache.get(id);
    }

    public Collection<ClothingDesign> getAllDesigns() {
        return Collections.unmodifiableCollection(designCache.values());
    }

    public List<ClothingDesign> getDraftsByPlayer(UUID playerUuid) {
        return designCache.values().stream()
                .filter(d -> d.getDesignerUuid().equals(playerUuid) && d.getStatus() == DesignStatus.DRAFT)
                .sorted(Comparator.comparingLong(ClothingDesign::getUpdatedAt).reversed())
                .toList();
    }

    public List<ClothingDesign> getPendingModeration() {
        return designCache.values().stream()
                .filter(d -> d.getStatus() == DesignStatus.PENDING_MODERATION)
                .sorted(Comparator.comparingLong(ClothingDesign::getUpdatedAt))
                .toList();
    }

    public List<ClothingDesign> getApprovedDesigns() {
        return designCache.values().stream()
                .filter(ClothingDesign::isApproved)
                .sorted(Comparator.comparingInt(ClothingDesign::getNetRating).reversed()
                        .thenComparing(Comparator.comparingLong(ClothingDesign::getCreatedAt).reversed()))
                .toList();
    }

    public List<ClothingDesign> getTailorableDesignsFor(UUID playerUuid) {
        return designCache.values().stream()
                .filter(ClothingDesign::isApproved)
                .filter(d -> d.getDesignerUuid().equals(playerUuid) || isBrandTrusted(d.getDesignerUuid(), playerUuid))
                .sorted(Comparator.comparingLong(ClothingDesign::getUpdatedAt).reversed())
                .toList();
    }

    public void markAllApprovedSynced() {
        for (ClothingDesign d : designCache.values()) {
            if (d.isApproved()) {
                d.setSyncedToNexo(true);
            }
        }
        executeAsync(conn -> {
            try (Statement st = conn.createStatement()) {
                st.executeUpdate("UPDATE cityswag_designs SET synced_to_nexo = 1 WHERE status = 'APPROVED'");
            }
        });
    }

    public boolean hasUnsyncedDesigns() {
        return designCache.values().stream().anyMatch(d -> d.isApproved() && !d.isSyncedToNexo());
    }

    // ---- Lookbook Likes / Dislikes & Ratings ----

    public boolean recordVote(String designId, UUID voterUuid, int voteValue) {
        ClothingDesign design = designCache.get(designId);
        if (design == null || !design.isApproved()) return false;

        int normalized = voteValue >= 0 ? 1 : -1;
        Map<UUID, Integer> map = designVotes.computeIfAbsent(designId, k -> new ConcurrentHashMap<>());
        Integer previous = map.put(voterUuid, normalized);
        if (previous != null && previous == normalized) {
            return false; // unchanged
        }

        int likes = 0, dislikes = 0;
        for (int v : map.values()) {
            if (v > 0) likes++;
            else dislikes++;
        }
        design.setVotes(likes, dislikes);
        saveDesign(design);

        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_votes (design_id, voter_uuid, vote) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE vote=VALUES(vote)"
                    : "INSERT OR REPLACE INTO cityswag_votes (design_id, voter_uuid, vote) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, designId);
                ps.setString(2, voterUuid.toString());
                ps.setInt(3, normalized);
                ps.executeUpdate();
            }
        });
        return true;
    }

    public int getDesignerRating(UUID designerUuid) {
        int total = 0;
        for (ClothingDesign d : designCache.values()) {
            if (d.isApproved() && d.getDesignerUuid().equals(designerUuid)) {
                total += d.getNetRating();
            }
        }
        return total;
    }

    public int getDesignerMintedTotal(UUID designerUuid) {
        int total = 0;
        for (ClothingDesign d : designCache.values()) {
            if (d.getDesignerUuid().equals(designerUuid)) {
                total += d.getMintedCount();
            }
        }
        return total;
    }

    // ---- Personal Saved Color Palettes ----

    public Map<String, Integer> getSavedColors(UUID playerUuid) {
        Map<String, Integer> map = playerPalettes.get(playerUuid);
        return map == null ? Map.of() : Collections.unmodifiableMap(map);
    }

    public void saveColorSwatch(UUID playerUuid, String colorName, int rgb) {
        String key = colorName.toLowerCase(Locale.ROOT);
        playerPalettes.computeIfAbsent(playerUuid, k -> new ConcurrentHashMap<>()).put(key, rgb & 0xFFFFFF);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_palettes (player_uuid, color_name, rgb) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE rgb=VALUES(rgb)"
                    : "INSERT OR REPLACE INTO cityswag_palettes (player_uuid, color_name, rgb) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, key);
                ps.setInt(3, rgb & 0xFFFFFF);
                ps.executeUpdate();
            }
        });
    }

    public boolean removeColorSwatch(UUID playerUuid, String colorName) {
        String key = colorName.toLowerCase(Locale.ROOT);
        Map<String, Integer> map = playerPalettes.get(playerUuid);
        if (map == null || map.remove(key) == null) return false;
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM cityswag_palettes WHERE player_uuid = ? AND color_name = ?")) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, key);
                ps.executeUpdate();
            }
        });
        return true;
    }

    // ---- Brand Team Trusts ----

    public boolean isBrandTrusted(UUID ownerUuid, UUID employeeUuid) {
        Set<UUID> set = brandTrusts.get(ownerUuid);
        return set != null && set.contains(employeeUuid);
    }

    public Set<UUID> getBrandTeam(UUID ownerUuid) {
        Set<UUID> set = brandTrusts.get(ownerUuid);
        return set == null ? Set.of() : Collections.unmodifiableSet(set);
    }

    public void addBrandTrust(UUID ownerUuid, UUID employeeUuid) {
        brandTrusts.computeIfAbsent(ownerUuid, k -> ConcurrentHashMap.newKeySet()).add(employeeUuid);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT IGNORE INTO cityswag_brand_trusts (owner_uuid, trusted_uuid) VALUES (?, ?)"
                    : "INSERT OR IGNORE INTO cityswag_brand_trusts (owner_uuid, trusted_uuid) VALUES (?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, ownerUuid.toString());
                ps.setString(2, employeeUuid.toString());
                ps.executeUpdate();
            }
        });
    }

    public boolean removeBrandTrust(UUID ownerUuid, UUID employeeUuid) {
        Set<UUID> set = brandTrusts.get(ownerUuid);
        if (set == null || !set.remove(employeeUuid)) return false;
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM cityswag_brand_trusts WHERE owner_uuid = ? AND trusted_uuid = ?")) {
                ps.setString(1, ownerUuid.toString());
                ps.setString(2, employeeUuid.toString());
                ps.executeUpdate();
            }
        });
        return true;
    }

    // ---- Reusable Map ID Pool (prevents world map_<id>.dat bloat) ----

    @SuppressWarnings("deprecation")
    public MapView acquireEaselMap(World world) {
        Integer reusedId;
        while ((reusedId = freeMapIds.poll()) != null) {
            MapView existing = Bukkit.getMap(reusedId);
            if (existing != null) {
                int finalId = reusedId;
                executeAsync(conn -> {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE cityswag_map_pool SET in_use = 1 WHERE map_id = ?")) {
                        ps.setInt(1, finalId);
                        ps.executeUpdate();
                    }
                });
                return existing;
            }
        }

        MapView created = Bukkit.createMap(world);
        int newId = created.getId();
        knownMapIds.add(newId);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_map_pool (map_id, in_use) VALUES (?, 1) ON DUPLICATE KEY UPDATE in_use=1"
                    : "INSERT OR REPLACE INTO cityswag_map_pool (map_id, in_use) VALUES (?, 1)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, newId);
                ps.executeUpdate();
            }
        });
        return created;
    }

    public void releaseEaselMap(MapView mapView) {
        if (mapView == null) return;
        mapView.getRenderers().forEach(mapView::removeRenderer);
        int id = mapView.getId();
        if (knownMapIds.contains(id) && !freeMapIds.contains(id)) {
            freeMapIds.add(id);
            executeAsync(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE cityswag_map_pool SET in_use = 0 WHERE map_id = ?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }
            });
        }
    }

    // ---- Garment Factory Lines ----

    public Collection<FactoryMachine> getAllFactories() {
        return Collections.unmodifiableCollection(factoryCache.values());
    }

    public FactoryMachine getFactory(FactoryMachine.BlockKey key) {
        return factoryCache.get(key);
    }

    public void saveFactory(FactoryMachine m) {
        factoryCache.put(m.getKey(), m);
        String world = m.getKey().worldName();
        int x = m.getKey().x(), y = m.getKey().y(), z = m.getKey().z();
        String owner = m.getOwnerUuid().toString();
        String facing = m.getFacing().name();
        int calScore = m.getCalibrationScore();
        int calBatches = m.getCalibratedBatchesRemaining();
        String batchId = m.getActiveBatchId();
        long deadline = m.getDeadlineEpochMs();
        String designId = m.getActiveDesignId();
        int quality = m.getActiveQuality();
        String infusions = String.join(",", m.getActiveInfusions());

        executeAsync(conn -> {
            String sql = mysql
                    ? """
                      INSERT INTO cityswag_factories (world_name, x, y, z, owner_uuid, facing, calibration_score, calibrated_batches,
                          active_batch_id, deadline_ms, active_design_id, active_quality, active_infusions)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                      ON DUPLICATE KEY UPDATE
                          owner_uuid=VALUES(owner_uuid), facing=VALUES(facing), calibration_score=VALUES(calibration_score),
                          calibrated_batches=VALUES(calibrated_batches), active_batch_id=VALUES(active_batch_id),
                          deadline_ms=VALUES(deadline_ms), active_design_id=VALUES(active_design_id),
                          active_quality=VALUES(active_quality), active_infusions=VALUES(active_infusions)
                      """
                    : """
                      INSERT OR REPLACE INTO cityswag_factories (world_name, x, y, z, owner_uuid, facing, calibration_score, calibrated_batches,
                          active_batch_id, deadline_ms, active_design_id, active_quality, active_infusions)
                      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                      """;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, world);
                ps.setInt(2, x);
                ps.setInt(3, y);
                ps.setInt(4, z);
                ps.setString(5, owner);
                ps.setString(6, facing);
                ps.setInt(7, calScore);
                ps.setInt(8, calBatches);
                ps.setString(9, batchId);
                ps.setLong(10, deadline);
                ps.setString(11, designId);
                ps.setInt(12, quality);
                ps.setString(13, infusions);
                ps.executeUpdate();
            }
        });
    }

    public void deleteFactory(FactoryMachine.BlockKey key) {
        factoryCache.remove(key);
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM cityswag_factories WHERE world_name = ? AND x = ? AND y = ? AND z = ?")) {
                ps.setString(1, key.worldName());
                ps.setInt(2, key.x());
                ps.setInt(3, key.y());
                ps.setInt(4, key.z());
                ps.executeUpdate();
            }
        });
    }

    // ---- Cargo Deep Pockets ----

    public byte[] getPocketContents(String garmentUuid) {
        return pocketCache.get(garmentUuid);
    }

    public void savePocketContents(String garmentUuid, byte[] serialized) {
        pocketCache.put(garmentUuid, serialized);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_pockets (garment_uuid, contents) VALUES (?, ?) ON DUPLICATE KEY UPDATE contents=VALUES(contents)"
                    : "INSERT OR REPLACE INTO cityswag_pockets (garment_uuid, contents) VALUES (?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, garmentUuid);
                ps.setBytes(2, serialized);
                ps.executeUpdate();
            }
        });
    }

    // ---- Crash-Safe Inventory Snapshots ----

    public void saveInventorySnapshot(UUID playerUuid, byte[] data) {
        inventorySnapshots.put(playerUuid, data);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_inventory_snapshots (player_uuid, inventory_data, saved_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE inventory_data=VALUES(inventory_data), saved_at=VALUES(saved_at)"
                    : "INSERT OR REPLACE INTO cityswag_inventory_snapshots (player_uuid, inventory_data, saved_at) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setBytes(2, data);
                ps.setLong(3, System.currentTimeMillis());
                ps.executeUpdate();
            }
        });
    }

    public byte[] loadInventorySnapshot(UUID playerUuid) {
        return inventorySnapshots.get(playerUuid);
    }

    public void deleteInventorySnapshot(UUID playerUuid) {
        inventorySnapshots.remove(playerUuid);
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM cityswag_inventory_snapshots WHERE player_uuid = ?")) {
                ps.setString(1, playerUuid.toString());
                ps.executeUpdate();
            }
        });
    }

    // ---- Placed Easels ----

    public void saveEasel(PlacedEasel easel) {
        easelCache.put(easel.frameUuid(), easel);
        executeAsync(conn -> {
            String sql = mysql
                    ? "INSERT INTO cityswag_easels (frame_uuid, world_name, x, y, z, facing, owner_uuid) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world_name=VALUES(world_name), x=VALUES(x), y=VALUES(y), z=VALUES(z), facing=VALUES(facing)"
                    : "INSERT OR REPLACE INTO cityswag_easels (frame_uuid, world_name, x, y, z, facing, owner_uuid) VALUES (?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, easel.frameUuid().toString());
                ps.setString(2, easel.worldName());
                ps.setInt(3, easel.x());
                ps.setInt(4, easel.y());
                ps.setInt(5, easel.z());
                ps.setString(6, easel.facing().name());
                ps.setString(7, easel.ownerUuid().toString());
                ps.executeUpdate();
            }
        });
    }

    public void deleteEasel(UUID frameUuid) {
        easelCache.remove(frameUuid);
        executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM cityswag_easels WHERE frame_uuid = ?")) {
                ps.setString(1, frameUuid.toString());
                ps.executeUpdate();
            }
        });
    }

    public boolean isEasel(UUID frameUuid) {
        return easelCache.containsKey(frameUuid);
    }

    public PlacedEasel getEasel(UUID frameUuid) {
        return easelCache.get(frameUuid);
    }

    public Collection<PlacedEasel> getAllEasels() {
        return Collections.unmodifiableCollection(easelCache.values());
    }

    public void close() {
        dbExecutor.shutdown();
        try {
            if (!dbExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Timed out waiting for CitySwag-Database queue to drain.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {}
        }
    }
}
