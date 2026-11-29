package com.cityswag;

import com.cityswag.command.CitySwagCommand;
import com.cityswag.economy.EconomyHook;
import com.cityswag.effect.GarmentEffectManager;
import com.cityswag.factory.FactoryManager;
import com.cityswag.gui.GuideManager;
import com.cityswag.gui.MenuManager;
import com.cityswag.hook.CitySwagExpansion;
import com.cityswag.hook.DiscordWebhook;
import com.cityswag.hook.NexoHook;
import com.cityswag.item.AntiTamperListener;
import com.cityswag.item.ClothingItemFactory;
import com.cityswag.nexo.NexoPackExporter;
import com.cityswag.recipe.InfusionRegistry;
import com.cityswag.storage.DatabaseManager;
import com.cityswag.studio.EaselListener;
import com.cityswag.studio.StudioManager;
import com.cityswag.tailoring.TailoringManager;
import com.cityswag.web.WebPreviewServer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;

/**
 * CitySwag v2 — Custom clothing design, CIE LAB proportional dye recipes,
 * 2-stage Loom tailoring, Nexo infusions, and Barrel-Loom-Barrel factories.
 */
public class CitySwagPlugin extends JavaPlugin {
    private DatabaseManager databaseManager;
    private NexoHook nexoHook;
    private InfusionRegistry infusionRegistry;
    private NexoPackExporter nexoPackExporter;
    private ClothingItemFactory itemFactory;
    private EconomyHook economyHook;
    private DiscordWebhook discordWebhook;
    private GarmentEffectManager effectManager;
    private StudioManager studioManager;
    private GuideManager guideManager;
    private MenuManager menuManager;
    private TailoringManager tailoringManager;
    private FactoryManager factoryManager;
    private WebPreviewServer webPreviewServer;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.databaseManager = new DatabaseManager(this);
        try {
            databaseManager.init();
        } catch (SQLException e) {
            getLogger().severe("Database initialization failed: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.nexoHook = new NexoHook(this);
        this.infusionRegistry = new InfusionRegistry(this);
        this.infusionRegistry.load();

        this.nexoPackExporter = new NexoPackExporter(this);
        this.nexoPackExporter.ensurePackScaffold();
        this.itemFactory = new ClothingItemFactory(this);
        this.economyHook = new EconomyHook(this);
        this.discordWebhook = new DiscordWebhook(this);
        this.effectManager = new GarmentEffectManager(this);
        this.studioManager = new StudioManager(this);
        this.guideManager = new GuideManager(this);
        this.menuManager = new MenuManager(this);
        this.tailoringManager = new TailoringManager(this);
        this.factoryManager = new FactoryManager(this);
        this.factoryManager.startScanner();
        this.webPreviewServer = new WebPreviewServer(this);
        this.webPreviewServer.start();

        var pm = getServer().getPluginManager();
        pm.registerEvents(new EaselListener(this), this);
        pm.registerEvents(new AntiTamperListener(this), this);
        pm.registerEvents(effectManager, this);
        pm.registerEvents(guideManager, this);
        pm.registerEvents(menuManager, this);
        pm.registerEvents(tailoringManager, this);
        pm.registerEvents(factoryManager, this);

        var cmd = getCommand("cityswag");
        if (cmd != null) {
            CitySwagCommand executor = new CitySwagCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        if (pm.getPlugin("PlaceholderAPI") != null) {
            new CitySwagExpansion(this).register();
            getLogger().info("Registered PlaceholderAPI expansion (%cityswag_*%).");
        }

        long intervalMinutes = getConfig().getLong("nexo.auto-sync-interval-minutes", 0);
        if (intervalMinutes > 0) {
            long ticks = intervalMinutes * 60L * 20L;
            Bukkit.getScheduler().runTaskTimer(this, () -> {
                boolean onlyIfDirty = getConfig().getBoolean("nexo.auto-sync-only-if-dirty", true);
                if (!onlyIfDirty || nexoPackExporter.isDirty()) {
                    nexoPackExporter.triggerSync();
                }
            }, ticks, ticks);
        }

        effectManager.refreshAllOnline();
        getLogger().info("CitySwag enabled (" + databaseManager.getAllDesigns().size()
                + " designs, " + databaseManager.getAllFactories().size() + " factories).");
    }

    public void reloadAllConfigs() {
        reloadConfig();
        infusionRegistry.load();
        factoryManager.startScanner();
        effectManager.refreshAllOnline();
    }

    @Override
    public void onDisable() {
        if (studioManager != null) studioManager.shutdownAll();
        if (tailoringManager != null) tailoringManager.shutdown();
        if (factoryManager != null) factoryManager.shutdown();
        if (effectManager != null) effectManager.clearAllAttributes();
        if (webPreviewServer != null) webPreviewServer.stop();
        if (databaseManager != null) databaseManager.close();
    }

    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public NexoHook getNexoHook() { return nexoHook; }
    public InfusionRegistry getInfusionRegistry() { return infusionRegistry; }
    public NexoPackExporter getNexoPackExporter() { return nexoPackExporter; }
    public ClothingItemFactory getItemFactory() { return itemFactory; }
    public EconomyHook getEconomyHook() { return economyHook; }
    public DiscordWebhook getDiscordWebhook() { return discordWebhook; }
    public GarmentEffectManager getEffectManager() { return effectManager; }
    public StudioManager getStudioManager() { return studioManager; }
    public GuideManager getGuideManager() { return guideManager; }
    public MenuManager getMenuManager() { return menuManager; }
    public TailoringManager getTailoringManager() { return tailoringManager; }
    public FactoryManager getFactoryManager() { return factoryManager; }
    public WebPreviewServer getWebPreviewServer() { return webPreviewServer; }
}
