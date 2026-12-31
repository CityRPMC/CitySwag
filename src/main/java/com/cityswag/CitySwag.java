package com.cityswag;

import com.cityswag.commands.SwagCommand;
import com.cityswag.managers.DatabaseManager;
import com.cityswag.managers.DesignManager;
import com.cityswag.managers.MenuManager;
import com.cityswag.managers.PaintManager;
import com.cityswag.managers.TailorManager;
import com.cityswag.utils.Configuration;
import com.cityswag.web.TempPackServer;
import lombok.Getter;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

public class CitySwag extends JavaPlugin {

    @Getter
    private static CitySwag instance;

    private DatabaseManager databaseManager;
    private TempPackServer tempPackServer;
    private DesignManager designManager;
    private TailorManager tailorManager;
    private MenuManager menuManager;
    private PaintManager paintManager;

    @Override
    public void onEnable() {
        instance = this;
        Configuration.load(this);
        try {
            this.databaseManager = new DatabaseManager(this);
            this.databaseManager.setup();
            this.tempPackServer = new TempPackServer(this);
            this.tempPackServer.setup();
            this.designManager = new DesignManager(this);
            this.designManager.setup();
            this.tailorManager = new TailorManager(this);
            this.tailorManager.setup();
            this.menuManager = new MenuManager(this);
            this.menuManager.setup();
            this.paintManager = new PaintManager(this);
            this.paintManager.setup();
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "CitySwag could not start", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PluginCommand cmd = getCommand("swag");
        if (cmd != null) {
            SwagCommand executor = new SwagCommand();
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }
    }

    public void reload() {
        Configuration.load(this);
        if (this.menuManager != null) {
            this.menuManager.close();
        }
        if (this.tailorManager != null) {
            this.tailorManager.reloadConfigs();
        }
        if (this.tempPackServer != null) {
            this.tempPackServer.close();
            this.tempPackServer.setup();
        }
    }

    @Override
    public void onDisable() {
        if (this.menuManager != null) this.menuManager.close();
        // Saves open paintings and pockets before database closes
        if (this.paintManager != null) this.paintManager.close();
        if (this.tailorManager != null) this.tailorManager.close();
        if (this.designManager != null) this.designManager.close();
        if (this.tempPackServer != null) this.tempPackServer.close();
        if (this.databaseManager != null) this.databaseManager.close();
        instance = null;
    }

    public static DatabaseManager getDatabaseManager() {
        return instance.databaseManager;
    }

    public static TempPackServer getTempPackServer() {
        return instance.tempPackServer;
    }

    public static DesignManager getDesignManager() {
        return instance.designManager;
    }

    public static TailorManager getTailorManager() {
        return instance.tailorManager;
    }

    public static MenuManager getMenuManager() {
        return instance.menuManager;
    }

    public static PaintManager getPaintManager() {
        return instance.paintManager;
    }
}
