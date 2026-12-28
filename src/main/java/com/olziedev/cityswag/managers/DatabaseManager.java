package com.olziedev.cityswag.managers;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Design;
import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.painting.Painting;
import com.olziedev.cityswag.utils.Configuration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

public class DatabaseManager extends Manager {

    private final Map<String, Design> designs = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Connection connection;

    public DatabaseManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() throws Exception {
        try (Statement statement = this.getConnection().createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS cityswag_designs(id VARCHAR(64) PRIMARY KEY, name VARCHAR(255),"
                    + " type VARCHAR(16), designer_uuid VARCHAR(36), designer_name VARCHAR(32), created_at BIGINT,"
                    + " removed_at BIGINT, removed_by VARCHAR(32))");
            statement.execute("CREATE TABLE IF NOT EXISTS cityswag_drafts(player_uuid VARCHAR(36), type VARCHAR(16),"
                    + " pixels BLOB, edited_at BIGINT, PRIMARY KEY (player_uuid, type))");
            try (ResultSet result = statement.executeQuery("SELECT * FROM cityswag_designs")) {
                while (result.next()) {
                    Design design = new Design(result.getString("id"), result.getString("name"),
                            Garment.valueOf(result.getString("type")), UUID.fromString(result.getString("designer_uuid")),
                            result.getString("designer_name"), result.getLong("created_at"),
                            result.getLong("removed_at"), result.getString("removed_by"));
                    designs.put(design.getId(), design);
                }
            }
        }
    }

    public Connection getConnection() throws Exception {
        if (connection != null && connection.isValid(5)) return connection;

        ConfigurationSection section = Configuration.getConfig().getConfigurationSection("settings.database");
        if (!"mysql".equalsIgnoreCase(section.getString("type"))) {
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

    /** Live designs, newest first. */
    public List<Design> getDesigns() {
        List<Design> live = new ArrayList<>(designs.values());
        live.removeIf(Design::isRemoved);
        live.sort(Comparator.comparingLong(Design::getCreatedAt).reversed());
        return live;
    }

    public Design getDesign(String id) {
        return designs.get(id);
    }

    public void addDesign(Design design, Consumer<Boolean> done) {
        this.execute("INSERT INTO cityswag_designs VALUES (?, ?, ?, ?, ?, ?, ?, ?)", statement -> {
            statement.setString(1, design.getId());
            statement.setString(2, design.getName());
            statement.setString(3, design.getType().name());
            statement.setString(4, design.getDesignerUuid().toString());
            statement.setString(5, design.getDesignerName());
            statement.setLong(6, design.getCreatedAt());
            statement.setLong(7, design.getRemovedAt());
            statement.setString(8, design.getRemovedBy());
        }, saved -> {
            if (saved) designs.put(design.getId(), design);
            done.accept(saved);
        });
    }

    /** Removed designs stay in the table as a record of who made and who removed them. */
    public void removeDesign(Design design, String staff) {
        design.remove(staff);
        this.execute("UPDATE cityswag_designs SET removed_at = ?, removed_by = ? WHERE id = ?", statement -> {
            statement.setLong(1, design.getRemovedAt());
            statement.setString(2, design.getRemovedBy());
            statement.setString(3, design.getId());
        }, saved -> {});
    }

    public void saveDraft(UUID player, Painting painting) {
        byte[] pixels = painting.toBytes();
        this.execute("REPLACE INTO cityswag_drafts VALUES (?, ?, ?, ?)", statement -> {
            statement.setString(1, player.toString());
            statement.setString(2, painting.getGarment().name());
            statement.setBytes(3, pixels);
            statement.setLong(4, System.currentTimeMillis());
        }, saved -> {});
    }

    public void deleteDraft(UUID player, Garment garment) {
        this.execute("DELETE FROM cityswag_drafts WHERE player_uuid = ? AND type = ?", statement -> {
            statement.setString(1, player.toString());
            statement.setString(2, garment.name());
        }, saved -> {});
    }

    /**
     * Loads the player's newest draft, of one type when given. Hands over null when there is none, and calls
     * failed instead when the database can't be read, so a saved draft isn't mistaken for a missing one.
     */
    public void loadDraft(UUID player, Garment garment, Consumer<Painting> done, Runnable failed) {
        executor.execute(() -> {
            Runnable next;
            try (PreparedStatement statement = this.getConnection().prepareStatement("SELECT type, pixels FROM cityswag_drafts"
                    + " WHERE player_uuid = ?" + (garment == null ? "" : " AND type = ?") + " ORDER BY edited_at DESC LIMIT 1")) {
                statement.setString(1, player.toString());
                if (garment != null) statement.setString(2, garment.name());
                try (ResultSet result = statement.executeQuery()) {
                    Painting painting = result.next()
                            ? new Painting(Garment.valueOf(result.getString("type")), result.getBytes("pixels")) : null;
                    next = () -> done.accept(painting);
                }
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Could not load a draft", ex);
                next = failed;
            }
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, next);
        });
    }

    private interface Binder {
        void bind(PreparedStatement statement) throws SQLException;
    }

    private void execute(String sql, Binder binder, Consumer<Boolean> done) {
        executor.execute(() -> {
            boolean saved = false;
            try (PreparedStatement statement = this.getConnection().prepareStatement(sql)) {
                binder.bind(statement);
                statement.executeUpdate();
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
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) plugin.getLogger().warning("Database writes unfinished.");
            if (connection != null) connection.close();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (SQLException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not close the database", ex);
        }
    }
}
