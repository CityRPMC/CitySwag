package com.olziedev.cityswag;

import com.olziedev.cityswag.managers.DatabaseManager;
import com.olziedev.cityswag.managers.DesignManager;
import com.olziedev.cityswag.managers.MenuManager;
import com.olziedev.cityswag.managers.PaintManager;
import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziecommand.v1_3_3.OlzieCommand;
import com.olziedev.olziecommand.v1_3_3.framework.action.CommandActionType;
import lombok.Getter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

public class CitySwag extends JavaPlugin {

    @Getter
    private static CitySwag instance;

    private DatabaseManager databaseManager;
    private DesignManager designManager;
    private MenuManager menuManager;
    private PaintManager paintManager;

    @Override
    public void onEnable() {
        instance = this;
        Configuration.load(this);
        try {
            this.databaseManager = new DatabaseManager(this);
            this.databaseManager.setup();
            this.designManager = new DesignManager(this);
            this.designManager.setup();
            this.menuManager = new MenuManager(this);
            this.menuManager.setup();
            this.paintManager = new PaintManager(this);
            this.paintManager.setup();
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "CitySwag could not start", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        new OlzieCommand(this, getClass()).getActionRegister()
                .registerAction(CommandActionType.CMD_NO_PERMISSION, cmd -> {
                    Utils.send(cmd.getSender(), "no-permission");
                })
                .registerAction(CommandActionType.CMD_NOT_PLAYER, cmd -> {
                    Utils.send(cmd.getSender(), "player-only");
                }).buildActions().registerCommands();
    }

    public void reload() {
        Configuration.load(this);
        this.menuManager.close();
        this.menuManager.setup();
    }

    @Override
    public void onDisable() {
        if (this.menuManager != null) this.menuManager.close();
        // Saves open paintings, so it has to come before the database closes.
        if (this.paintManager != null) this.paintManager.close();
        if (this.designManager != null) this.designManager.close();
        if (this.databaseManager != null) this.databaseManager.close();
        instance = null;
    }

    public static DatabaseManager getDatabaseManager() {
        return instance.databaseManager;
    }

    public static DesignManager getDesignManager() {
        return instance.designManager;
    }

    public static MenuManager getMenuManager() {
        return instance.menuManager;
    }

    public static PaintManager getPaintManager() {
        return instance.paintManager;
    }
}
