package com.olziedev.cityswag.managers;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.menus.DesignsMenu;
import com.olziedev.cityswag.menus.StaffMenu;
import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.olziemenu.OlzieMenu;
import com.olziedev.olziemenu.framework.action.MenuActionType;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryDragEvent;

@Getter
public class MenuManager extends Manager implements Listener {

    private final OlzieMenu olzieMenu;
    private DesignsMenu designsMenu;
    private StaffMenu staffMenu;

    public MenuManager(CitySwag plugin) {
        super(plugin);
        this.olzieMenu = new OlzieMenu(plugin).getActionRegister()
                .registerAction(MenuActionType.MENU_CLICK_NOTHING, x -> true)
                .buildActions();
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** The menu library only guards clicks, so dragging items into a menu is blocked here. */
    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (olzieMenu.isOlzieMenu(event.getView().getTopInventory())) event.setCancelled(true);
    }

    @Override
    public void setup() {
        this.designsMenu = new DesignsMenu(Configuration.getGuis().getConfigurationSection("designsmenu"), olzieMenu);
        this.staffMenu = new StaffMenu(Configuration.getGuis().getConfigurationSection("staffmenu"), olzieMenu);
    }

    @Override
    public void close() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (olzieMenu.isOlzieMenu(player.getOpenInventory().getTopInventory())) player.closeInventory();
        }
    }
}
