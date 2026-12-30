package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.painting.Painting;
import com.cityswag.utils.Configuration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Thread-safe SQLite / MySQL persistence with in-memory caches for live designs,
 * Lookbook upvotes, and multi-slot player drafts.
 */
public class DatabaseManager extends Manager {

    private final Map<String, Design> designs = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> votesByDesign = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Draft>> draftsByPlayer = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Connection connection;

    public DatabaseManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() throws Exception {
        try (Statement st = this.getConnection().createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS cityswag_designs("
                    + "id VARCHAR(64) PRIMARY KEY, name VARCHAR(255), type VARCHAR(16), "
                    + "designer_uuid VARCHAR(36), designer_name VARCHAR(32), "
                    + "brand_name VARCHAR(64) DEFAULT 'Independent', corp_id BIGINT DEFAULT 0, "
                    + "collection VARCHAR(64) DEFAULT 'Core', max_editions INT DEFAULT 0, "
                    + "minted_count INT DEFAULT 0, synced_to_nexo INT DEFAULT 0, upvotes INT DEFAULT 0, "
                    + "dominant_rgb INT DEFAULT 10511680, created_at BIGINT, removed_at BIGINT, removed_by VARCHAR(32))");

            // Seamless schema migrations for Phase 1 -> Phase 2 databases
            addColumnIfMissing(st, "cityswag_designs", "dominant_rgb INT DEFAULT 10511680");
            addColumnIfMissing(st, "cityswag_designs", "brand_name VARCHAR(64) DEFAULT 'Independent'");
            addColumnIfMissing(st, "cityswag_designs", "corp_id BIGINT DEFAULT 0");
            addColumnIfMissing(st, "cityswag_designs", "collection VARCHAR(64) DEFAULT 'Core'");
            addColumnIfMissing(st, "cityswag_designs", "max_editions INT DEFAULT 0");
            addColumnIfMissing(st, "cityswag_designs", "minted_count INT DEFAULT 0");
            addColumnIfMissing(st, "cityswag_designs", "synced_to_nexo INT DEFAULT 0");
            addColumnIfMissing(st, "cityswag_designs", "upvotes INT DEFAULT 0");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_votes("
                    + "design_id VARCHAR(64), voter_uuid VARCHAR(36), created_at BIGINT, "
                    + "PRIMARY KEY (design_id, voter_uuid))");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_drafts_v2("
                    + "id VARCHAR(36) PRIMARY KEY, player_uuid VARCHAR(36), name VARCHAR(64), "
                    + "collection VARCHAR(64), type VARCHAR(16), pixels BLOB, edited_at BIGINT)");

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_votes")) {
                while (rs.next()) {
                    String designId = rs.getString("design_id");
                    UUID voter = UUID.fromString(rs.getString("voter_uuid"));
                    votesByDesign.computeIfAbsent(designId, k -> ConcurrentHashMap.newKeySet()).add(voter);
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_designs")) {
                while (rs.next()) {
                    String id = rs.getString("id");
                    String brand = rs.getString("brand_name");
                    String col = rs.getString("collection");
                    int voteCount = votesByDesign.getOrDefault(id, Set.of()).size();
                    Design design = new Design(
                            id,
                            rs.getString("name"),
                            Garment.valueOf(rs.getString("type")),
                            UUID.fromString(rs.getString("designer_uuid")),
                            rs.getString("designer_name"),
                            (brand == null || brand.isBlank()) ? "Independent" : brand,
                            rs.getLong("corp_id"),
                            (col == null || col.isBlank()) ? "Core" : col,
                            rs.getInt("max_editions"),
                            rs.getInt("minted_count"),
                            rs.getInt("synced_to_nexo") != 0,
                            voteCount,
                            rs.getInt("dominant_rgb"),
                            rs.getLong("created_at"),
                            rs.getLong("removed_at"),
                            rs.getString("removed_by")
                    );
                    designs.put(design.getId(), design);
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_drafts_v2")) {
                while (rs.next()) {
                    Garment garment = Garment.valueOf(rs.getString("type"));
                    UUID owner = UUID.fromString(rs.getString("player_uuid"));
                    Draft draft = new Draft(
                            rs.getString("id"),
                            owner,
                            rs.getString("name"),
                            rs.getString("collection"),
                            garment,
                            new Painting(garment, rs.getBytes("pixels")),
                            rs.getLong("edited_at")
                    );
                    draftsByPlayer.computeIfAbsent(owner, k -> new ConcurrentHashMap<>()).put(draft.getId(), draft);
                }
            }
        }
    }

    private static void addColumnIfMissing(Statement st, String table, String columnDef) {
        try {
            st.execute("ALTER TABLE " + table + " ADD COLUMN " + columnDef);
        } catch (SQLException ignored) {}
    }

    public Connection getConnection() throws Exception {
        if (connection != null && connection.isValid(5)) return connection;

        ConfigurationSection section = Configuration.getConfig().getConfigurationSection("settings.database");
        if (section == null || !"mysql".equalsIgnoreCase(section.getString("type"))) {
            Class.forName("org.sqlite.JDBC");
            plugin.getDataFolder().mkdirs();
            return connection = DriverManager.getConnection("jdbc:sqlite:" + plugin.getDataFolder() + "/designs.db");
        }
        Class.forName("com.mysql.cj.jdbc.Driver");
        return connection = DriverManager.getConnection("jdbc:mysql://" + section.getString("mysql.hostname") + ":"
                        + section.getInt("mysql.port") + "/" + section.getString("mysql.database")
                        + section.getString("mysql.arguments"),
                section.getString("mysql.username"), section.getString("mysql.password"));
    }

    /** Live published designs, newest first. */
    public List<Design> getDesigns() {
        List<Design> live = new ArrayList<>(designs.values());
        live.removeIf(Design::isRemoved);
        live.sort(Comparator.comparingLong(Design::getCreatedAt).reversed());
        return live;
    }

    /** Live designs not yet synced into the global Nexo resource pack. */
    public List<Design> getUnsyncedDesigns() {
        List<Design> list = new ArrayList<>();
        for (Design d : designs.values()) {
            if (!d.isRemoved() && !d.isSyncedToNexo()) list.add(d);
        }
        return list;
    }

    public int countActiveBySoloPlayer(UUID designerUuid) {
        int count = 0;
        for (Design d : designs.values()) {
            if (!d.isRemoved() && d.getCorpId() == 0 && d.getDesignerUuid().equals(designerUuid)) count++;
        }
        return count;
    }

    public int countActiveByCorp(long corpId) {
        int count = 0;
        for (Design d : designs.values()) {
            if (!d.isRemoved() && d.getCorpId() == corpId) count++;
        }
        return count;
    }

    public Design getDesign(String id) {
        return id == null ? null : designs.get(id);
    }

    public void addDesign(Design design, Consumer<Boolean> done) {
        this.execute("INSERT INTO cityswag_designs("
                + "id, name, type, designer_uuid, designer_name, brand_name, corp_id, collection, "
                + "max_editions, minted_count, synced_to_nexo, upvotes, dominant_rgb, created_at, removed_at, removed_by) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", st -> {
            st.setString(1, design.getId());
            st.setString(2, design.getName());
            st.setString(3, design.getType().name());
            st.setString(4, design.getDesignerUuid().toString());
            st.setString(5, design.getDesignerName());
            st.setString(6, design.getBrandName());
            st.setLong(7, design.getCorpId());
            st.setString(8, design.getCollection());
            st.setInt(9, design.getMaxEditions());
            st.setInt(10, design.getMintedCount());
            st.setInt(11, design.isSyncedToNexo() ? 1 : 0);
            st.setInt(12, design.getUpvotes());
            st.setInt(13, design.getDominantRgb());
            st.setLong(14, design.getCreatedAt());
            st.setLong(15, design.getRemovedAt());
            st.setString(16, design.getRemovedBy());
        }, saved -> {
            if (saved) designs.put(design.getId(), design);
            done.accept(saved);
        });
    }

    public void incrementMintedCount(Design design) {
        int next = design.getMintedCount() + 1;
        design.setMintedCount(next);
        this.execute("UPDATE cityswag_designs SET minted_count = ? WHERE id = ?", st -> {
            st.setInt(1, next);
            st.setString(2, design.getId());
        }, saved -> {});
    }

    /**
     * Marks any unsynced live designs created at or before {@code packBuiltAtMs} (the lastModified
     * timestamp of Nexo's compiled pack.zip) as synced, returning true if at least one design flipped.
     */
    public boolean markDesignsSyncedUpTo(long packBuiltAtMs) {
        if (packBuiltAtMs <= 0) return false;
        boolean changed = false;
        for (Design d : designs.values()) {
            if (!d.isRemoved() && !d.isSyncedToNexo() && d.getCreatedAt() <= packBuiltAtMs) {
                d.setSyncedToNexo(true);
                changed = true;
            }
        }
        if (changed) {
            this.execute("UPDATE cityswag_designs SET synced_to_nexo = 1 "
                    + "WHERE removed_at = 0 AND synced_to_nexo = 0 AND created_at <= ?", st -> {
                st.setLong(1, packBuiltAtMs);
            }, saved -> {});
        }
        return changed;
    }

    public boolean hasUpvoted(String designId, UUID voterUuid) {
        Set<UUID> set = votesByDesign.get(designId);
        return set != null && set.contains(voterUuid);
    }

    /** Toggles a player's upvote on a design and returns true if now upvoted, false if un-upvoted. */
    public boolean toggleUpvote(Design design, UUID voterUuid) {
        Set<UUID> set = votesByDesign.computeIfAbsent(design.getId(), k -> ConcurrentHashMap.newKeySet());
        boolean added = set.add(voterUuid);
        if (!added) {
            set.remove(voterUuid);
        }
        int newTotal = set.size();
        design.setUpvotes(newTotal);

        if (added) {
            this.execute("REPLACE INTO cityswag_votes(design_id, voter_uuid, created_at) VALUES (?, ?, ?)", st -> {
                st.setString(1, design.getId());
                st.setString(2, voterUuid.toString());
                st.setLong(3, System.currentTimeMillis());
            }, saved -> {});
        } else {
            this.execute("DELETE FROM cityswag_votes WHERE design_id = ? AND voter_uuid = ?", st -> {
                st.setString(1, design.getId());
                st.setString(2, voterUuid.toString());
            }, saved -> {});
        }
        this.execute("UPDATE cityswag_designs SET upvotes = ? WHERE id = ?", st -> {
            st.setInt(1, newTotal);
            st.setString(2, design.getId());
        }, saved -> {});
        return added;
    }

    public void removeDesign(Design design, String staff) {
        design.remove(staff);
        this.execute("UPDATE cityswag_designs SET removed_at = ?, removed_by = ? WHERE id = ?", st -> {
            st.setLong(1, design.getRemovedAt());
            st.setString(2, design.getRemovedBy());
            st.setString(3, design.getId());
        }, saved -> {});
    }

    // ---- Multi-Slot Named Drafts ----

    public List<Draft> getDrafts(UUID playerUuid) {
        Map<String, Draft> map = draftsByPlayer.get(playerUuid);
        if (map == null || map.isEmpty()) return List.of();
        List<Draft> list = new ArrayList<>(map.values());
        list.sort(Comparator.comparingLong(Draft::getUpdatedAt).reversed());
        return list;
    }

    public Draft getDraft(UUID playerUuid, String draftId) {
        Map<String, Draft> map = draftsByPlayer.get(playerUuid);
        return (map == null || draftId == null) ? null : map.get(draftId);
    }

    public void saveDraft(Draft draft) {
        draft.setUpdatedAt(System.currentTimeMillis());
        draftsByPlayer.computeIfAbsent(draft.getOwnerUuid(), k -> new ConcurrentHashMap<>()).put(draft.getId(), draft);
        byte[] bytes = draft.getPainting().toBytes();
        String name = draft.getName();
        String collection = draft.getCollection();
        long editedAt = draft.getUpdatedAt();

        this.execute("REPLACE INTO cityswag_drafts_v2(id, player_uuid, name, collection, type, pixels, edited_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)", st -> {
            st.setString(1, draft.getId());
            st.setString(2, draft.getOwnerUuid().toString());
            st.setString(3, name);
            st.setString(4, collection);
            st.setString(5, draft.getGarment().name());
            st.setBytes(6, bytes);
            st.setLong(7, editedAt);
        }, saved -> {});
    }

    public void deleteDraft(UUID playerUuid, String draftId) {
        Map<String, Draft> map = draftsByPlayer.get(playerUuid);
        if (map != null) map.remove(draftId);
        this.execute("DELETE FROM cityswag_drafts_v2 WHERE id = ? AND player_uuid = ?", st -> {
            st.setString(1, draftId);
            st.setString(2, playerUuid.toString());
        }, saved -> {});
    }

    private interface Binder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private void execute(String sql, Binder binder, Consumer<Boolean> done) {
        executor.execute(() -> {
            boolean saved = false;
            try (PreparedStatement st = this.getConnection().prepareStatement(sql)) {
                binder.bind(st);
                st.executeUpdate();
                saved = true;
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Database write failed", ex);
            }
            boolean result = saved;
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> done.accept(result));
        });
    }

    @Override
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Database writes unfinished on shutdown.");
            }
            if (connection != null) connection.close();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (SQLException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not close database", ex);
        }
    }
}
