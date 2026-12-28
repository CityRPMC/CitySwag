package com.olziedev.cityswag.menus;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Design;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziemenu.OlzieMenu;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

public class DesignsMenu extends DesignListMenu {

    public DesignsMenu(ConfigurationSection section, OlzieMenu olzieMenu) {
        super(section, olzieMenu);
    }

    @Override
    protected void onPick(InventoryClickEvent event, Player player, Design design) {
        // Checked again here: the permission may have been taken away while the menu was open.
        if (!player.hasPermission("cityswag.command.copy")) return;

        if (design.isRemoved()) this.refresh(player);
        else if (CitySwag.getDesignManager().giveCopy(player, design)) Utils.send(player, "copied", "%name%", design.getName());
    }
}
