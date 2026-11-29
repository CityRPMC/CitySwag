package com.cityswag;

import com.cityswag.command.CitySwagCommand;
import com.cityswag.economy.EconomyHook;
import com.cityswag.gui.MenuManager;
import com.cityswag.item.AntiTamperListener;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.nexo.NexoPackExporter;
import com.cityswag.storage.DatabaseManager;
import com.cityswag.studio.EaselListener;
import com.cityswag.studio.StudioManager;
import com.cityswag.web.WebPreviewServer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;

/**
 * CitySwag — ArtMap-style in-game custom clothing studio for Paper/Purpur 26.3+
 * with live 3D mannequin preview, Nexo external_packs export, and designer economy.
 */
public class CitySwagPlugin extends JavaPlugin {
    private DatabaseManager databaseManager;
    private NexoPackExporter nexoPackExporter;
    private ClothingItemFactory itemFactory;
    private EconomyHook economyHook;
    private StudioManager studioManager;
    private MenuManager menuManager;
    private WebPreviewServer webPreviewServer;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.databaseManager = new DatabaseManager(this);
        try {
            databaseManager.init();
        } catch (SQLException e) {
            getLogger().severe("Failed to initialize database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.nexoPackExporter = new NexoPackExporter(this);
        this.nexoPackExporter.ensurePackScaffold();
        this.itemFactory = new ClothingItemFactory(this);
        this.economyHook = new EconomyHook(this);
        this.studioManager = new StudioManager(this);
        this.menuManager = new MenuManager(this);
        this.webPreviewServer = new WebPreviewServer(this);
        this.webPreviewServer.start();

        // Register listeners
        var pm = getServer().getPluginManager();
        pm.registerEvents(new EaselListener(this), this);
        pm.registerEvents(new AntiTamperListener(this), this);
        pm.registerEvents(menuManager, this);

        // Register main command
        var cmd = getCommand("cityswag");
        if (cmd != null) {
            CitySwagCommand executor = new CitySwagCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        // Optional scheduled Nexo pack sync (disabled by default: 0 minutes)
        long intervalMinutes = getConfig().getLong("nexo.auto-sync-interval-minutes", 0);
        if (intervalMinutes > 0) {
            long ticks = intervalMinutes * 60L * 20L;
            Bukkit.getScheduler().runTaskTimer(this, () -> {
                boolean onlyIfDirty = getConfig().getBoolean("nexo.auto-sync-only-if-dirty", true);
                if (!onlyIfDirty || nexoPackExporter.isDirty()) {
                    nexoPackExporter.triggerSync();
                }
            }, ticks, ticks);
            getLogger().info("Scheduled Nexo auto-sync every " + intervalMinutes + " minutes.");
        }

        getLogger().info("CitySwag enabled! Loaded " + databaseManager.getAllDesigns().size() + " clothing designs.");
    }

    @Override
    public void onDisable() {
        if (studioManager != null) {
            studioManager.shutdownAll();
        }
        if (webPreviewServer != null) {
            webPreviewServer.stop();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
    }

    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public NexoPackExporter getNexoPackExporter() {
        return nexoPackExporter;
    }

    public ClothingItemFactory getItemFactory() {
        return itemFactory;
    }

    public EconomyHook getEconomyHook() {
        return economyHook;
    }

    public StudioManager getStudioManager() {
        return studioManager;
    }

    public MenuManager getMenuManager() {
        return menuManager;
    }

    public WebPreviewServer getWebPreviewServer() {
        return webPreviewServer;
    }
}
