package com.olziedev.cityswag.menus;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Design;
import com.olziedev.olziemenu.OlzieMenu;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

public class StaffMenu extends DesignListMenu {

    public StaffMenu(ConfigurationSection section, OlzieMenu olzieMenu) {
        super(section, olzieMenu);
    }

    @Override
    protected void onPick(InventoryClickEvent event, Player player, Design design) {
        // A two-button click, so a stray one can't remove someone's work.
        if (event.getClick() != ClickType.SHIFT_RIGHT || !player.hasPermission("cityswag.command.staff")) return;

        CitySwag.getDesignManager().remove(design, player);
        this.refresh(player);
    }
}
