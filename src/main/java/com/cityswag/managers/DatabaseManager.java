package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.closet.ClosetOutfit;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.factory.FactoryLine;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.mannequin.Mannequin;
import com.cityswag.painting.Painting;
import com.cityswag.tailoring.QualityTier;
import com.cityswag.utils.Configuration;
import org.bukkit.Bukkit;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Thread-safe SQLite / MySQL persistence with in-memory caches for live designs,
 * Lookbook upvotes, multi-slot player drafts, garment-UUID Cargo Pockets, and
 * restart-safe CityCorp role permission grants.
 */
public class DatabaseManager extends Manager {

    private final Map<String, Design> designs = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> votesByDesign = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Draft>> draftsByPlayer = new ConcurrentHashMap<>();
    private final Map<String, byte[]> pocketBytesByGarment = new ConcurrentHashMap<>();
    private final Map<String, Integer> pocketCountByGarment = new ConcurrentHashMap<>();
    private final Map<String, FactoryLine> factoriesById = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Integer, ClosetOutfit>> closetByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Mannequin> mannequinsByEntity = new ConcurrentHashMap<>();
    private final Map<UUID, AccessoryLoadout> accessoriesByPlayer = new ConcurrentHashMap<>();
    private final Set<CityCorpHook.CorpPermGrant> savedCorpGrants = ConcurrentHashMap.newKeySet();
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

            // Seamless schema migrations for Phase 1 -> Phase 2/3 databases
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

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_pockets("
                    + "garment_uuid VARCHAR(36) PRIMARY KEY, contents BLOB, item_count INT DEFAULT 0, updated_at BIGINT)");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_corp_perms("
                    + "corp_id BIGINT, position_id BIGINT, perm_id VARCHAR(32), "
                    + "PRIMARY KEY (corp_id, position_id, perm_id))");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_factories("
                    + "id VARCHAR(36) PRIMARY KEY, world VARCHAR(64), loom_x INT, loom_y INT, loom_z INT, "
                    + "input_face VARCHAR(16), owner_uuid VARCHAR(36), owner_name VARCHAR(32), "
                    + "corp_id BIGINT DEFAULT 0, brand_name VARCHAR(64), tier VARCHAR(16), "
                    + "fabric_idx INT DEFAULT 0, jewelry_mat VARCHAR(16) DEFAULT 'GOLD', "
                    + "infusions VARCHAR(128), running INT DEFAULT 0, "
                    + "maint_items INT DEFAULT 0, total_crafted INT DEFAULT 0, created_at BIGINT)");
            addColumnIfMissing(st, "cityswag_factories", "jewelry_mat VARCHAR(16) DEFAULT 'GOLD'");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_closet("
                    + "player_uuid VARCHAR(36), slot_idx INT, name VARCHAR(48), "
                    + "contents BLOB, updated_at BIGINT, PRIMARY KEY (player_uuid, slot_idx))");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_mannequins("
                    + "entity_uuid VARCHAR(36) PRIMARY KEY, world VARCHAR(64), chunk_x INT, chunk_z INT, "
                    + "x DOUBLE, y DOUBLE, z DOUBLE, owner_uuid VARCHAR(36), owner_name VARCHAR(32), "
                    + "corp_id BIGINT DEFAULT 0, brand_name VARCHAR(64), title VARCHAR(64), "
                    + "pose VARCHAR(24) DEFAULT 'CLASSIC', created_at BIGINT)");

            st.execute("CREATE TABLE IF NOT EXISTS cityswag_accessories("
                    + "player_uuid VARCHAR(36) PRIMARY KEY, contents BLOB, "
                    + "visible_csv VARCHAR(64), primary_wedding_uuid VARCHAR(36), updated_at BIGINT)");
            addColumnIfMissing(st, "cityswag_accessories", "primary_wedding_uuid VARCHAR(36)");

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

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_pockets")) {
                while (rs.next()) {
                    String gUuid = rs.getString("garment_uuid");
                    byte[] bytes = rs.getBytes("contents");
                    int cnt = rs.getInt("item_count");
                    if (gUuid != null && bytes != null) {
                        pocketBytesByGarment.put(gUuid, bytes);
                        pocketCountByGarment.put(gUuid, cnt);
                    }
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_corp_perms")) {
                while (rs.next()) {
                    savedCorpGrants.add(new CityCorpHook.CorpPermGrant(
                            rs.getLong("corp_id"),
                            rs.getLong("position_id"),
                            rs.getString("perm_id")
                    ));
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_factories")) {
                while (rs.next()) {
                    BlockFace face;
                    try {
                        face = BlockFace.valueOf(rs.getString("input_face"));
                    } catch (Exception ex) {
                        face = BlockFace.NORTH;
                    }
                    FactoryLine line = new FactoryLine(
                            rs.getString("id"),
                            rs.getString("world"),
                            rs.getInt("loom_x"),
                            rs.getInt("loom_y"),
                            rs.getInt("loom_z"),
                            face,
                            UUID.fromString(rs.getString("owner_uuid")),
                            rs.getString("owner_name"),
                            rs.getLong("corp_id"),
                            rs.getString("brand_name"),
                            QualityTier.fromId(rs.getString("tier")),
                            rs.getInt("fabric_idx"),
                            FactoryLine.parseInfusionsCsv(rs.getString("infusions")),
                            rs.getInt("running") != 0,
                            rs.getInt("maint_items"),
                            rs.getInt("total_crafted"),
                            rs.getLong("created_at")
                    );
                    line.setJewelryMaterial(JewelryMaterial.fromId(rs.getString("jewelry_mat")));
                    factoriesById.put(line.getId(), line);
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_closet")) {
                while (rs.next()) {
                    UUID owner = UUID.fromString(rs.getString("player_uuid"));
                    int slotIdx = rs.getInt("slot_idx");
                    String name = rs.getString("name");
                    byte[] raw = rs.getBytes("contents");
                    ItemStack[] decoded = null;
                    if (raw != null && raw.length > 0) {
                        try {
                            decoded = ItemStack.deserializeItemsFromBytes(raw);
                        } catch (Throwable ex) {
                            plugin.getLogger().log(Level.WARNING, "Could not deserialize closet slot " + slotIdx + " for " + owner, ex);
                        }
                    }
                    ClosetOutfit outfit = new ClosetOutfit(owner, slotIdx, name, decoded, rs.getLong("updated_at"));
                    closetByPlayer.computeIfAbsent(owner, k -> new ConcurrentHashMap<>()).put(slotIdx, outfit);
                }
            }

            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_mannequins")) {
                while (rs.next()) {
                    UUID entityUuid = UUID.fromString(rs.getString("entity_uuid"));
                    Mannequin m = new Mannequin(
                            entityUuid,
                            rs.getString("world"),
                            rs.getInt("chunk_x"),
                            rs.getInt("chunk_z"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            UUID.fromString(rs.getString("owner_uuid")),
                            rs.getString("owner_name"),
                            rs.getLong("corp_id"),
                            rs.getString("brand_name"),
                            rs.getString("title"),
                            Mannequin.PosePreset.fromId(rs.getString("pose")),
                            rs.getLong("created_at")
                    );
                    mannequinsByEntity.put(entityUuid, m);
                }
            }

            int maxVisibleRiders = Configuration.getJewelry() != null
                    ? Configuration.getJewelry().getInt("rider-renderer.max-visible-per-player", 3) : 3;
            try (ResultSet rs = st.executeQuery("SELECT * FROM cityswag_accessories")) {
                while (rs.next()) {
                    UUID owner = UUID.fromString(rs.getString("player_uuid"));
                    AccessoryLoadout loadout = new AccessoryLoadout(owner);
                    byte[] raw = rs.getBytes("contents");
                    if (raw != null && raw.length > 0) {
                        try {
                            loadout.loadFromSerializedArray(ItemStack.deserializeItemsFromBytes(raw));
                        } catch (Throwable ex) {
                            plugin.getLogger().log(Level.WARNING, "Could not deserialize accessories for " + owner, ex);
                        }
                    }
                    loadout.loadVisibleCsv(rs.getString("visible_csv"), maxVisibleRiders);
                    String primRing = rs.getString("primary_wedding_uuid");
                    loadout.setPrimaryWeddingRingUuid((primRing == null || primRing.isBlank()) ? null : primRing);
                    loadout.setUpdatedAt(rs.getLong("updated_at"));
                    accessoriesByPlayer.put(owner, loadout);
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

    // ---- Garment-UUID Cargo Pockets ----

    public int getPocketItemCount(String garmentUuid) {
        if (garmentUuid == null) return 0;
        return pocketCountByGarment.getOrDefault(garmentUuid, 0);
    }

    public ItemStack[] loadPocketItems(String garmentUuid, int capacity) {
        ItemStack[] result = new ItemStack[Math.max(0, capacity)];
        if (garmentUuid == null || capacity <= 0) return result;
        byte[] raw = pocketBytesByGarment.get(garmentUuid);
        if (raw == null || raw.length == 0) return result;
        try {
            ItemStack[] decoded = ItemStack.deserializeItemsFromBytes(raw);
            for (int i = 0; i < Math.min(result.length, decoded.length); i++) {
                ItemStack it = decoded[i];
                if (it != null && !it.getType().isAir()) {
                    result[i] = it.clone();
                }
            }
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "Could not deserialize pocket items for " + garmentUuid, ex);
        }
        return result;
    }

    public int savePocketItems(String garmentUuid, ItemStack[] items) {
        if (garmentUuid == null || items == null) return 0;
        int occupiedSlots = 0;
        ItemStack[] clean = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            ItemStack it = items[i];
            if (it != null && !it.getType().isAir()) {
                clean[i] = it.clone();
                occupiedSlots++;
            }
        }
        if (occupiedSlots == 0) {
            pocketBytesByGarment.remove(garmentUuid);
            pocketCountByGarment.remove(garmentUuid);
            this.execute("DELETE FROM cityswag_pockets WHERE garment_uuid = ?", st -> {
                st.setString(1, garmentUuid);
            }, saved -> {});
            return 0;
        }
        byte[] serialized = ItemStack.serializeItemsAsBytes(clean);
        int finalOccupied = occupiedSlots;
        long now = System.currentTimeMillis();
        pocketBytesByGarment.put(garmentUuid, serialized);
        pocketCountByGarment.put(garmentUuid, finalOccupied);
        this.execute("REPLACE INTO cityswag_pockets(garment_uuid, contents, item_count, updated_at) VALUES (?, ?, ?, ?)", st -> {
            st.setString(1, garmentUuid);
            st.setBytes(2, serialized);
            st.setInt(3, finalOccupied);
            st.setLong(4, now);
        }, saved -> {});
        return finalOccupied;
    }

    // ---- Automated Garment Factories ----

    public Collection<FactoryLine> getFactories() {
        return List.copyOf(factoriesById.values());
    }

    public void saveFactory(FactoryLine line) {
        factoriesById.put(line.getId(), line);
        String face = line.getInputFace().name();
        long corpId = line.getCorpId();
        String brand = line.getBrandName();
        String tier = line.getTier().name();
        int fabIdx = line.getFabricOptionIndex();
        String jMat = (line.getJewelryMaterial() == null ? JewelryMaterial.GOLD : line.getJewelryMaterial()).name();
        String infCsv = line.serializedInfusions();
        int run = line.isRunning() ? 1 : 0;
        int maint = line.getItemsSinceMaintenance();
        int total = line.getTotalCrafted();

        this.execute("REPLACE INTO cityswag_factories("
                + "id, world, loom_x, loom_y, loom_z, input_face, owner_uuid, owner_name, "
                + "corp_id, brand_name, tier, fabric_idx, jewelry_mat, infusions, running, maint_items, total_crafted, created_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", st -> {
            st.setString(1, line.getId());
            st.setString(2, line.getWorldName());
            st.setInt(3, line.getLoomX());
            st.setInt(4, line.getLoomY());
            st.setInt(5, line.getLoomZ());
            st.setString(6, face);
            st.setString(7, line.getOwnerUuid().toString());
            st.setString(8, line.getOwnerName());
            st.setLong(9, corpId);
            st.setString(10, brand);
            st.setString(11, tier);
            st.setInt(12, fabIdx);
            st.setString(13, jMat);
            st.setString(14, infCsv);
            st.setInt(15, run);
            st.setInt(16, maint);
            st.setInt(17, total);
            st.setLong(18, line.getCreatedAt());
        }, s -> {});
    }

    public void deleteFactory(String factoryId) {
        if (factoryId == null) return;
        factoriesById.remove(factoryId);
        this.execute("DELETE FROM cityswag_factories WHERE id = ?", st -> {
            st.setString(1, factoryId);
        }, s -> {});
    }

    // ---- Wardrobe Closet (5 Outfit Slots per Player) ----

    public ClosetOutfit getClosetOutfit(UUID playerUuid, int slotIdx) {
        if (playerUuid == null) return null;
        Map<Integer, ClosetOutfit> map = closetByPlayer.get(playerUuid);
        return map == null ? null : map.get(slotIdx);
    }

    public void saveClosetOutfit(ClosetOutfit outfit) {
        if (outfit == null) return;
        closetByPlayer.computeIfAbsent(outfit.getOwnerUuid(), k -> new ConcurrentHashMap<>())
                .put(outfit.getSlotIndex(), outfit);
        byte[] raw = outfit.isEmpty() ? new byte[0] : ItemStack.serializeItemsAsBytes(outfit.cloneContents());
        String name = outfit.getName();
        long updatedAt = outfit.getUpdatedAt();
        this.execute("REPLACE INTO cityswag_closet(player_uuid, slot_idx, name, contents, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)", st -> {
            st.setString(1, outfit.getOwnerUuid().toString());
            st.setInt(2, outfit.getSlotIndex());
            st.setString(3, name);
            st.setBytes(4, raw);
            st.setLong(5, updatedAt);
        }, s -> {});
    }

    // ---- Storefront Mannequins ----

    public Collection<Mannequin> getMannequins() {
        return List.copyOf(mannequinsByEntity.values());
    }

    public Mannequin getMannequin(UUID entityUuid) {
        return entityUuid == null ? null : mannequinsByEntity.get(entityUuid);
    }

    public void saveMannequin(Mannequin m) {
        if (m == null) return;
        mannequinsByEntity.put(m.getEntityUuid(), m);
        String title = m.getTitle();
        String pose = m.getPose().name();
        this.execute("REPLACE INTO cityswag_mannequins("
                + "entity_uuid, world, chunk_x, chunk_z, x, y, z, owner_uuid, owner_name, "
                + "corp_id, brand_name, title, pose, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", st -> {
            st.setString(1, m.getEntityUuid().toString());
            st.setString(2, m.getWorldName());
            st.setInt(3, m.getChunkX());
            st.setInt(4, m.getChunkZ());
            st.setDouble(5, m.getX());
            st.setDouble(6, m.getY());
            st.setDouble(7, m.getZ());
            st.setString(8, m.getOwnerUuid().toString());
            st.setString(9, m.getOwnerName());
            st.setLong(10, m.getCorpId());
            st.setString(11, m.getBrandName());
            st.setString(12, title);
            st.setString(13, pose);
            st.setLong(14, m.getCreatedAt());
        }, s -> {});
    }

    public void deleteMannequin(UUID entityUuid) {
        if (entityUuid == null) return;
        mannequinsByEntity.remove(entityUuid);
        this.execute("DELETE FROM cityswag_mannequins WHERE entity_uuid = ?", st -> {
            st.setString(1, entityUuid.toString());
        }, s -> {});
    }

    // ---- Phase 6: Equipped Jewelry & Wearable Bags (6 Slots per Player) ----

    public AccessoryLoadout getOrCreateAccessoryLoadout(UUID playerUuid) {
        if (playerUuid == null) return null;
        return accessoriesByPlayer.computeIfAbsent(playerUuid, AccessoryLoadout::new);
    }

    public AccessoryLoadout peekAccessoryLoadout(UUID playerUuid) {
        return playerUuid == null ? null : accessoriesByPlayer.get(playerUuid);
    }

    public void saveAccessoryLoadout(AccessoryLoadout loadout) {
        if (loadout == null) return;
        accessoriesByPlayer.put(loadout.getPlayerUuid(), loadout);
        byte[] raw = loadout.isEmpty() ? new byte[0] : ItemStack.serializeItemsAsBytes(loadout.toSerializedArray());
        String visCsv = loadout.serializeVisibleCsv();
        String primWedding = loadout.getPrimaryWeddingRingUuid();
        long updatedAt = System.currentTimeMillis();
        loadout.setUpdatedAt(updatedAt);
        this.execute("REPLACE INTO cityswag_accessories(player_uuid, contents, visible_csv, primary_wedding_uuid, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)", st -> {
            st.setString(1, loadout.getPlayerUuid().toString());
            st.setBytes(2, raw);
            st.setString(3, visCsv);
            st.setString(4, primWedding);
            st.setLong(5, updatedAt);
        }, s -> {});
    }

    // ---- Restart-Safe CityCorp Role Permission Grants ----

    public Set<CityCorpHook.CorpPermGrant> getSavedCorpGrants() {
        return Set.copyOf(savedCorpGrants);
    }

    /** Diffs live CityCorp role permissions against saved grants and persists any added/removed toggles. */
    public void syncCorpRoleGrants(Set<CityCorpHook.CorpPermGrant> liveGrants) {
        if (liveGrants == null || liveGrants.equals(savedCorpGrants)) return;

        List<CityCorpHook.CorpPermGrant> toAdd = new ArrayList<>();
        for (CityCorpHook.CorpPermGrant g : liveGrants) {
            if (!savedCorpGrants.contains(g)) toAdd.add(g);
        }
        List<CityCorpHook.CorpPermGrant> toRemove = new ArrayList<>();
        for (CityCorpHook.CorpPermGrant g : savedCorpGrants) {
            if (!liveGrants.contains(g)) toRemove.add(g);
        }

        savedCorpGrants.addAll(toAdd);
        toRemove.forEach(savedCorpGrants::remove);

        for (CityCorpHook.CorpPermGrant add : toAdd) {
            this.execute("REPLACE INTO cityswag_corp_perms(corp_id, position_id, perm_id) VALUES (?, ?, ?)", st -> {
                st.setLong(1, add.corpId());
                st.setLong(2, add.positionId());
                st.setString(3, add.permId());
            }, s -> {});
        }
        for (CityCorpHook.CorpPermGrant rem : toRemove) {
            this.execute("DELETE FROM cityswag_corp_perms WHERE corp_id = ? AND position_id = ? AND perm_id = ?", st -> {
                st.setLong(1, rem.corpId());
                st.setLong(2, rem.positionId());
                st.setString(3, rem.permId());
            }, s -> {});
        }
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
