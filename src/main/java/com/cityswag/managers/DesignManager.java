package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.designs.ResourcePack;
import com.cityswag.painting.Painting;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import com.cityswag.web.TempPackServer;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.UUID;
import java.util.logging.Level;

public class DesignManager extends Manager {

    private BukkitTask reloadTask;

    public DesignManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {}

    /** Registers a painting as a live design, writes Nexo assets, and pushes a temp stacked pack if unsynced. */
    public void create(Player player, String name, Painting painting, String completedDraftId) {
        Garment garment = painting.getGarment();
        int dominantRgb = painting.dominantRgb();
        int[] snapshotPixels = painting.rawPixels().clone();

        Design design = new Design(
                garment.id() + "_" + UUID.randomUUID().toString().substring(0, 8),
                name,
                garment,
                player.getUniqueId(),
                player.getName(),
                dominantRgb,
                System.currentTimeMillis(),
                0L,
                null
        );

        try {
            this.pack().write(design, painting.toTexture());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not write Nexo assets for " + player.getName(), ex);
            Text.send(player, "create-failed");
            return;
        }

        Text.send(player, "creating");
        CitySwag.getDatabaseManager().addDesign(design, saved -> {
            if (!saved) {
                Text.send(player, "create-failed");
                return;
            }
            if (completedDraftId != null) {
                CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), completedDraftId);
            }
            plugin.getLogger().info(player.getName() + " published " + design.getId() + " (" + design.getName() + ")");
            Text.send(player, "created", "%name%", design.getName());

            if (player.isOnline()) {
                if (Configuration.getConfig().getBoolean("settings.give-designer-first-copy", true)) {
                    this.giveCopy(player, design);
                }
                // Push immediate per-player stacked pack so the designer sees their new garment right away
                // without reloading Nexo for the rest of the server!
                TempPackServer tempServer = CitySwag.getTempPackServer();
                if (tempServer != null && tempServer.isRunning()
                        && Configuration.getConfig().getLong("settings.pack-reload-delay-seconds", 0) <= 0) {
                    TempPackServer.PackHandle handle = tempServer.registerPublishedDesignPack(garment, design.getId(), snapshotPixels);
                    if (handle != null) {
                        player.addResourcePack(handle.packUuid(), handle.url(), handle.sha1(),
                                "CitySwag: loading your newly published clothing texture.", false);
                    }
                }
            }
            if (this.scheduleReload()) {
                Text.send(player, "pack-pending");
            }
        });
    }

    public int[] readDesignPixels(Design design) {
        return design == null ? null : this.pack().readPixels(design);
    }

    public boolean giveCopy(Player player, Design design) {
        if (design.isRemoved()) return false;
        if (player.getInventory().firstEmpty() == -1) {
            Text.send(player, "inventory-full");
            return false;
        }
        player.getInventory().addItem(this.createItem(design, player));
        return true;
    }

    public ItemStack createItem(Design design, Player recipient) {
        ItemStack item = new ItemStack(design.getType().leatherMaterial);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(design.getDominantRgb() & 0xFFFFFF));
        meta.addItemFlags(ItemFlag.HIDE_DYE);

        String dateStr = formatDate(design.getCreatedAt());
        meta.lore(Text.miniList(Configuration.getConfig().getStringList("lang.item-lore"),
                "%name%", design.getName(),
                "%designer%", design.getDesignerName(),
                "%uuid%", design.getDesignerUuid().toString(),
                "%type%", design.getType().title(),
                "%date%", dateStr,
                "%id%", design.getId(),
                "%copier%", recipient.getName()));

        PersistentDataContainer data = meta.getPersistentDataContainer();
        setStr(data, "design_id", design.getId());
        setStr(data, "design_name", design.getName());
        setStr(data, "designer_uuid", design.getDesignerUuid().toString());
        setStr(data, "designer_name", design.getDesignerName());
        setStr(data, "copier_uuid", recipient.getUniqueId().toString());
        setStr(data, "copier_name", recipient.getName());
        data.set(new NamespacedKey(plugin, "designed_at"), PersistentDataType.LONG, design.getCreatedAt());
        data.set(new NamespacedKey(plugin, "copied_at"), PersistentDataType.LONG, System.currentTimeMillis());
        item.setItemMeta(meta);

        item.setData(DataComponentTypes.ITEM_NAME, Component.text(design.getName()));
        item.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(design.getType().equipmentSlot)
                .assetId(Key.key(ResourcePack.NAMESPACE, design.getId()))
                .build());
        return item;
    }

    private void setStr(PersistentDataContainer data, String key, String value) {
        data.set(new NamespacedKey(plugin, key), PersistentDataType.STRING, value);
    }

    public String formatDate(long epochMs) {
        String fmt = Configuration.getConfig().getString("settings.date-format", "dd MMM yyyy");
        return new SimpleDateFormat(fmt).format(new Date(epochMs));
    }

    public boolean remove(Design design, Player staff) {
        if (design.isRemoved()) return false;
        try {
            this.pack().revertToLeather(design);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not remove " + design.getId(), ex);
            Text.send(staff, "remove-failed");
            return false;
        }
        CitySwag.getDatabaseManager().removeDesign(design, staff.getName());
        plugin.getLogger().info(staff.getName() + " removed " + design.getId() + " by " + design.getDesignerName());
        Text.send(staff, "removed", "%name%", design.getName(), "%designer%", design.getDesignerName());
        this.scheduleReload();
        return true;
    }

    private ResourcePack pack() {
        return new ResourcePack(Path.of(Configuration.getConfig().getString("settings.pack-dir",
                "plugins/Nexo/pack/external_packs/CitySwag")));
    }

    private boolean scheduleReload() {
        long delay = Configuration.getConfig().getLong("settings.pack-reload-delay-seconds", 0);
        if (delay <= 0) return false;
        if (reloadTask == null) {
            reloadTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                reloadTask = null;
                String cmd = Configuration.getConfig().getString("settings.pack-reload-command", "nexo reload pack");
                if (cmd != null && !cmd.isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                }
            }, delay * 20L);
        }
        return true;
    }
}
