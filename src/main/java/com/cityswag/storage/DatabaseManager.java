package com.cityswag.storage;

import com.cityswag.CitySwagPlugin;
import com.cityswag.model.ClothingDesign;
import com.cityswag.model.GarmentSlot;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistence layer supporting SQLite (default) and MySQL/MariaDB,
 * with an in-memory cache of designs for fast main-thread lookups.
 */
public class DatabaseManager {
    private final CitySwagPlugin plugin;
    private final Map<String, ClothingDesign> designCache = new ConcurrentHashMap<>();
    private final Map<UUID, PlacedEasel> easelCache = new ConcurrentHashMap<>();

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

    public synchronized void init() throws SQLException {
        String type = plugin.getConfig().getString("database.type", "sqlite").toLowerCase(Locale.ROOT);
        this.mysql = type.equals("mysql") || type.equals("mariadb");

        if (mysql) {
            String host = plugin.getConfig().getString("database.mysql.host", "localhost");
            int port = plugin.getConfig().getInt("database.mysql.port", 3306);
            String db = plugin.getConfig().getString("database.mysql.database", "cityswag");
            String user = plugin.getConfig().getString("database.mysql.username", "root");
            String pass = plugin.getConfig().getString("database.mysql.password", "");
            String params = plugin.getConfig().getString("database.mysql.params", "useSSL=false&allowPublicKeyRetrieval=true");
            String url = "jdbc:mysql://" + host + ":" + port + "/" + db + "?" + params;
            this.connection = DriverManager.getConnection(url, user, pass);
        } else {
            File dataFolder = plugin.getDataFolder();
            if (!dataFolder.exists()) {
                dataFolder.mkdirs();
            }
            String fileName = plugin.getConfig().getString("database.sqlite.file", "cityswag.db");
            File dbFile = new File(dataFolder, fileName);
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
            }
        }

        createTables();
        loadCaches();
    }

    private void createTables() throws SQLException {
        String blobType = mysql ? "MEDIUMBLOB" : "BLOB";
        String designsSql = """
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
                    published BOOLEAN NOT NULL DEFAULT 0,
                    revoked BOOLEAN NOT NULL DEFAULT 0,
                    synced_to_nexo BOOLEAN NOT NULL DEFAULT 0,
                    pixels %s NOT NULL,
                    created_at BIGINT NOT NULL,
                    updated_at BIGINT NOT NULL
                );
                """.formatted(blobType);

        String snapshotsSql = """
                CREATE TABLE IF NOT EXISTS cityswag_inventory_snapshots (
                    player_uuid VARCHAR(36) PRIMARY KEY,
                    inventory_data %s NOT NULL,
                    saved_at BIGINT NOT NULL
                );
                """.formatted(blobType);

        String easelsSql = """
                CREATE TABLE IF NOT EXISTS cityswag_easels (
                    frame_uuid VARCHAR(36) PRIMARY KEY,
                    world_name VARCHAR(64) NOT NULL,
                    x INT NOT NULL,
                    y INT NOT NULL,
                    z INT NOT NULL,
                    facing VARCHAR(16) NOT NULL,
                    owner_uuid VARCHAR(36) NOT NULL
                );
                """;

        try (Statement st = connection.createStatement()) {
            st.execute(designsSql);
            st.execute(snapshotsSql);
            st.execute(easelsSql);
        }
    }

    private void loadCaches() throws SQLException {
        designCache.clear();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM cityswag_designs")) {
            while (rs.next()) {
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
                        rs.getBoolean("published"),
                        rs.getBoolean("revoked"),
                        rs.getBoolean("synced_to_nexo"),
                        ClothingDesign.deserializePixels(rs.getBytes("pixels")),
                        rs.getLong("created_at"),
                        rs.getLong("updated_at")
                );
                designCache.put(d.getId(), d);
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
                } catch (IllegalArgumentException ignored) {
                }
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

    public synchronized void saveDesign(ClothingDesign design) {
        designCache.put(design.getId(), design);
        String sql = mysql
                ? """
                  INSERT INTO cityswag_designs (id, name, brand, collection, designer_uuid, designer_name, slot, primary_color,
                      max_editions, minted_count, published, revoked, synced_to_nexo, pixels, created_at, updated_at)
                  VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                  ON DUPLICATE KEY UPDATE
                      name=VALUES(name), brand=VALUES(brand), collection=VALUES(collection),
                      designer_name=VALUES(designer_name), primary_color=VALUES(primary_color),
                      max_editions=VALUES(max_editions), minted_count=VALUES(minted_count),
                      published=VALUES(published), revoked=VALUES(revoked),
                      synced_to_nexo=VALUES(synced_to_nexo), pixels=VALUES(pixels),
                      updated_at=VALUES(updated_at)
                  """
                : """
                  INSERT OR REPLACE INTO cityswag_designs (id, name, brand, collection, designer_uuid, designer_name, slot, primary_color,
                      max_editions, minted_count, published, revoked, synced_to_nexo, pixels, created_at, updated_at)
                  VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                  """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, design.getId());
            ps.setString(2, design.getName());
            ps.setString(3, design.getBrand());
            ps.setString(4, design.getCollection());
            ps.setString(5, design.getDesignerUuid().toString());
            ps.setString(6, design.getDesignerName());
            ps.setString(7, design.getSlot().getId());
            ps.setInt(8, design.getPrimaryColorRgb());
            ps.setInt(9, design.getMaxEditions());
            ps.setInt(10, design.getMintedCount());
            ps.setBoolean(11, design.isPublished());
            ps.setBoolean(12, design.isRevoked());
            ps.setBoolean(13, design.isSyncedToNexo());
            ps.setBytes(14, design.serializePixels());
            ps.setLong(15, design.getCreatedAt());
            ps.setLong(16, design.getUpdatedAt());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to save design " + design.getId() + ": " + e.getMessage());
        }
    }

    public synchronized void deleteDesign(String id) {
        designCache.remove(id);
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM cityswag_designs WHERE id = ?")) {
            ps.setString(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to delete design " + id + ": " + e.getMessage());
        }
    }

    public ClothingDesign getDesign(String id) {
        return id == null ? null : designCache.get(id);
    }

    public Collection<ClothingDesign> getAllDesigns() {
        return Collections.unmodifiableCollection(designCache.values());
    }

    public List<ClothingDesign> getDesignsByDesigner(UUID designerUuid) {
        return designCache.values().stream()
                .filter(d -> d.getDesignerUuid().equals(designerUuid) && !d.isRevoked())
                .sorted(Comparator.comparingLong(ClothingDesign::getUpdatedAt).reversed())
                .toList();
    }

    public synchronized void markAllPublishedSynced() {
        for (ClothingDesign d : designCache.values()) {
            if (d.isPublished() && !d.isRevoked()) {
                d.setSyncedToNexo(true);
            }
        }
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("UPDATE cityswag_designs SET synced_to_nexo = 1 WHERE published = 1 AND revoked = 0");
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to mark designs synced: " + e.getMessage());
        }
    }

    public boolean hasUnsyncedDesigns() {
        return designCache.values().stream()
                .anyMatch(d -> d.isPublished() && !d.isRevoked() && !d.isSyncedToNexo());
    }

    // ---- Crash-safe Inventory Snapshots ----

    public synchronized void saveInventorySnapshot(UUID playerUuid, byte[] data) {
        String sql = mysql
                ? "INSERT INTO cityswag_inventory_snapshots (player_uuid, inventory_data, saved_at) VALUES (?, ?, ?) " +
                  "ON DUPLICATE KEY UPDATE inventory_data=VALUES(inventory_data), saved_at=VALUES(saved_at)"
                : "INSERT OR REPLACE INTO cityswag_inventory_snapshots (player_uuid, inventory_data, saved_at) VALUES (?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerUuid.toString());
            ps.setBytes(2, data);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to save inventory snapshot for " + playerUuid + ": " + e.getMessage());
        }
    }

    public synchronized byte[] loadInventorySnapshot(UUID playerUuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT inventory_data FROM cityswag_inventory_snapshots WHERE player_uuid = ?")) {
            ps.setString(1, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBytes("inventory_data");
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to load inventory snapshot for " + playerUuid + ": " + e.getMessage());
        }
        return null;
    }

    public synchronized void deleteInventorySnapshot(UUID playerUuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM cityswag_inventory_snapshots WHERE player_uuid = ?")) {
            ps.setString(1, playerUuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to delete inventory snapshot for " + playerUuid + ": " + e.getMessage());
        }
    }

    // ---- Placed Easels ----

    public synchronized void saveEasel(PlacedEasel easel) {
        easelCache.put(easel.frameUuid(), easel);
        String sql = mysql
                ? "INSERT INTO cityswag_easels (frame_uuid, world_name, x, y, z, facing, owner_uuid) VALUES (?, ?, ?, ?, ?, ?, ?) " +
                  "ON DUPLICATE KEY UPDATE world_name=VALUES(world_name), x=VALUES(x), y=VALUES(y), z=VALUES(z), facing=VALUES(facing)"
                : "INSERT OR REPLACE INTO cityswag_easels (frame_uuid, world_name, x, y, z, facing, owner_uuid) VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, easel.frameUuid().toString());
            ps.setString(2, easel.worldName());
            ps.setInt(3, easel.x());
            ps.setInt(4, easel.y());
            ps.setInt(5, easel.z());
            ps.setString(6, easel.facing().name());
            ps.setString(7, easel.ownerUuid().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to save easel " + easel.frameUuid() + ": " + e.getMessage());
        }
    }

    public synchronized void deleteEasel(UUID frameUuid) {
        easelCache.remove(frameUuid);
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM cityswag_easels WHERE frame_uuid = ?")) {
            ps.setString(1, frameUuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to delete easel " + frameUuid + ": " + e.getMessage());
        }
    }

    public PlacedEasel getEasel(UUID frameUuid) {
        return easelCache.get(frameUuid);
    }

    public boolean isEasel(UUID frameUuid) {
        return easelCache.containsKey(frameUuid);
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
