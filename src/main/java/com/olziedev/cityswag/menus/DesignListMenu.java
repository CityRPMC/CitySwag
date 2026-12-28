package com.olziedev.cityswag.menus;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Design;
import com.olziedev.cityswag.utils.Utils;
import com.olziedev.olziemenu.OlzieMenu;
import com.olziedev.olziemenu.framework.menu.FrameworkMenu;
import com.olziedev.olziemenu.framework.menu.PaginationMenuAdapter;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** A paginated list of designs; the bottom row holds the page buttons. */
public abstract class DesignListMenu extends PaginationMenuAdapter {

    protected final ConfigurationSection section;
    private final Map<UUID, String> filters = new ConcurrentHashMap<>();

    public DesignListMenu(ConfigurationSection section, OlzieMenu olzieMenu) {
        super(section.getInt("size") / 9, Utils.color(section.getString("title")), bottomRow(section.getInt("size")), olzieMenu);
        this.section = section;
    }

    private static List<Integer> bottomRow(int size) {
        return java.util.stream.IntStream.range(size - 9, size).boxed().collect(java.util.stream.Collectors.toList());
    }

    @Override
    public void load() {}

    protected abstract void onPick(InventoryClickEvent event, Player player, Design design);

    /** Opens the list, optionally limited to one designer's work. */
    public void show(Player player, String designer) {
        if (designer == null) filters.remove(player.getUniqueId());
        else filters.put(player.getUniqueId(), designer);

        List<Design> designs = CitySwag.getDatabaseManager().getDesigns().stream()
                .filter(x -> designer == null || x.getDesignerName().equalsIgnoreCase(designer))
                .toList();
        if (designs.isEmpty()) {
            player.closeInventory();
            Utils.send(player, "no-designs");
            return;
        }
        this.resetCache(player);
        List<PageItem> items = this.getItems(player);
        items.clear();
        for (Design design : designs) {
            items.add(new PageItem<>(() -> this.icon(design),
                    (event, item) -> this.onPick(event, (Player) event.getWhoClicked(), design), design));
        }
        FrameworkMenu menu = super.build();
        this.button(menu, "previous");
        this.button(menu, "next");
        this.open(player, items, menu);
    }

    protected void refresh(Player player) {
        String designer = filters.get(player.getUniqueId());
        this.removeDataAndDontClose(player);
        org.bukkit.Bukkit.getScheduler().runTask(CitySwag.getInstance(), () -> this.show(player, designer));
    }

    private ItemStack icon(Design design) {
        ItemStack item = new ItemStack(switch (design.getType()) {
            case HAT -> Material.LEATHER_HELMET;
            case SHIRT -> Material.LEATHER_CHESTPLATE;
            case PANTS -> Material.LEATHER_LEGGINGS;
            case BOOTS -> Material.LEATHER_BOOTS;
        });
        ItemMeta meta = item.getItemMeta();
        meta.displayName(net.kyori.adventure.text.Component.text(design.getName()));
        meta.setLore(section.getStringList("icon-lore").stream()
                .map(line -> Utils.color(line)
                        .replace("%designer%", design.getDesignerName())
                        .replace("%uuid%", design.getDesignerUuid().toString())
                        .replace("%type%", design.getType().title())
                        .replace("%date%", CitySwag.getDesignManager().replace("%date%", design))
                        .replace("%id%", design.getId()))
                .toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_DYE);
        item.setItemMeta(meta);
        return item;
    }

    private void button(FrameworkMenu menu, String key) {
        ConfigurationSection button = section.getConfigurationSection("clickable-items." + key);
        if (button == null) return;

        ItemStack item = new ItemStack(Material.valueOf(button.getString("material", "ARROW")));
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(Utils.color(button.getString("name")));
        item.setItemMeta(meta);
        menu.setItem(button.getInt("slot"), item);
    }

    @Override
    public boolean onMenuClick(InventoryClickEvent event, FrameworkMenu menu) {
        Player player = (Player) event.getWhoClicked();
        if (event.getClickedInventory() != event.getView().getTopInventory()) return true;

        if (event.getSlot() == section.getInt("clickable-items.next.slot")) this.nextPage(player);
        else if (event.getSlot() == section.getInt("clickable-items.previous.slot")) this.previousPage(player);
        else super.onMenuClick(event, menu);
        return true;
    }
}
