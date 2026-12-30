package com.cityswag.managers;

import com.cityswag.CitySwag;
import com.cityswag.designs.Design;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.PublishForm;
import com.cityswag.designs.ResourcePack;
import com.cityswag.hooks.CityCorpHook;
import com.cityswag.hooks.DiscordWebhook;
import com.cityswag.hooks.VaultHook;
import com.cityswag.painting.Painting;
import com.cityswag.utils.Configuration;
import com.cityswag.utils.Text;
import com.cityswag.web.TempPackServer;
import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Handles instant design publishing with anti-spam guards, CityCorp brand linking,
 * Discord webhook PNG auditing, and automatic unsynced texture pack delivery until
 * Nexo rebuilds plugins/Nexo/pack/pack.zip (on /nexo reload or server restart).
 */
public class DesignManager extends Manager implements Listener {

    private final Map<UUID, Long> lastPublishMs = new ConcurrentHashMap<>();
    private BukkitTask reloadTask;
    private BukkitTask packWatchTask;
    private long lastObservedNexoPackMtime = -1L;

    public DesignManager(CitySwag plugin) {
        super(plugin);
    }

    @Override
    public void setup() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        checkNexoCompiledPackMtime();
        refreshUnsyncedBundle();
        // Poll plugins/Nexo/pack/pack.zip mtime every 10s (1 stat syscall) so async PackSquash builds
        // from either server startup or /nexo reload automatically retire temporary stacked packs.
        this.packWatchTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkNexoCompiledPackMtime, 100L, 200L);
    }

    @Override
    public void close() {
        if (packWatchTask != null) {
            packWatchTask.cancel();
            packWatchTask = null;
        }
        if (reloadTask != null) {
            reloadTask.cancel();
            reloadTask = null;
        }
    }

    public void refreshUnsyncedBundle() {
        TempPackServer temp = CitySwag.getTempPackServer();
        if (temp != null && temp.isRunning()) {
            temp.rebuildUnsyncedBundle(CitySwag.getDatabaseManager().getUnsyncedDesigns());
        }
    }

    /** Validates anti-spam guards, charges optional Vault/CityCorp fee, stages Nexo assets, and logs to Discord. */
    public boolean publish(Player player, PublishForm form) {
        Draft draft = form.getDraft();
        Painting painting = draft.getPainting();
        Garment garment = painting.getGarment();

        int maxName = Configuration.getConfig().getInt("settings.max-name-length", 32);
        String name = form.getName() == null ? "" : form.getName().trim();
        if (name.isEmpty() || name.length() > maxName) {
            Text.send(player, "name-too-long", "%max%", String.valueOf(maxName));
            return false;
        }

        boolean bypass = player.hasPermission("cityswag.bypass.limits");

        // 1. Minimum painted UV coverage check
        double minCov = Configuration.getConfig().getDouble("settings.publishing.min-uv-coverage", 0.15);
        double cov = painting.uvCoverage();
        if (!bypass && cov < minCov) {
            Text.send(player, "coverage-too-low",
                    "%current%", String.valueOf(Math.round(cov * 100)),
                    "%min%", String.valueOf(Math.round(minCov * 100)));
            return false;
        }

        // 2. Per-player publish cooldown
        long cooldownSec = Configuration.getConfig().getLong("settings.publishing.cooldown-seconds", 30);
        long now = System.currentTimeMillis();
        if (!bypass && cooldownSec > 0) {
            long prev = lastPublishMs.getOrDefault(player.getUniqueId(), 0L);
            long remSec = ((prev + cooldownSec * 1000L) - now + 999L) / 1000L;
            if (remSec > 0) {
                Text.send(player, "publish-cooldown", "%seconds%", String.valueOf(remSec));
                return false;
            }
        }

        // 3. CityCorp membership & active design count cap
        long corpId = form.getCorpId();
        String brandName = "Independent";
        if (corpId > 0) {
            CityCorpHook.CorpSummary corp = CityCorpHook.getCorporation(corpId, player.getUniqueId());
            if (corp == null || !CityCorpHook.isMember(corpId, player.getUniqueId())) {
                Text.send(player, "corp-not-member");
                return false;
            }
            brandName = corp.name();
            int maxCorp = Configuration.getConfig().getInt("settings.publishing.max-designs-per-corp", 75);
            if (!bypass && maxCorp > 0 && CitySwag.getDatabaseManager().countActiveByCorp(corpId) >= maxCorp) {
                Text.send(player, "design-cap-reached", "%max%", String.valueOf(maxCorp));
                return false;
            }
        } else {
            int maxSolo = Configuration.getConfig().getInt("settings.publishing.max-designs-per-player", 25);
            if (!bypass && maxSolo > 0 && CitySwag.getDatabaseManager().countActiveBySoloPlayer(player.getUniqueId()) >= maxSolo) {
                Text.send(player, "design-cap-reached", "%max%", String.valueOf(maxSolo));
                return false;
            }
        }

        // 4. Optional blueprint registration fee (Corp treasury if corporate, personal Vault if Independent)
        double fee = Configuration.getConfig().getDouble("settings.publishing.registration-fee", 0.0);
        if (!bypass && fee > 0) {
            if (corpId > 0) {
                if (!CityCorpHook.withdrawCorporation(corpId, player, fee)) {
                    Text.send(player, "insufficient-corp-funds", "%fee%", VaultHook.format(fee), "%brand%", brandName);
                    return false;
                }
            } else if (VaultHook.isAvailable()) {
                if (!VaultHook.withdraw(player, fee)) {
                    Text.send(player, "insufficient-funds", "%fee%", VaultHook.format(fee));
                    return false;
                }
            }
        }

        lastPublishMs.put(player.getUniqueId(), now);

        int dominantRgb = painting.dominantRgb();
        String collection = (form.getCollection() == null || form.getCollection().isBlank()) ? "Core" : form.getCollection().trim();
        Design design = new Design(
                garment.id() + "_" + UUID.randomUUID().toString().substring(0, 8),
                name,
                garment,
                player.getUniqueId(),
                player.getName(),
                brandName,
                corpId,
                collection,
                Math.max(0, form.getMaxEditions()),
                0,
                false,
                0,
                dominantRgb,
                now,
                0L,
                null
        );

        try {
            this.pack().write(design, painting.toTexture());
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Could not write Nexo assets for " + player.getName(), ex);
            Text.send(player, "create-failed");
            return false;
        }

        int[] designerSkin = CitySwag.getPaintManager().getSkinCache().getOrDefault(player.getUniqueId());
        Text.send(player, "creating");

        CitySwag.getDatabaseManager().addDesign(design, saved -> {
            if (!saved) {
                Text.send(player, "create-failed");
                return;
            }
            CitySwag.getDatabaseManager().deleteDraft(player.getUniqueId(), draft.getId());
            plugin.getLogger().info(player.getName() + " published " + design.getId()
                    + " (" + design.getName() + " | Brand: " + design.getBrandName() + ")");
            Text.send(player, "created", "%name%", design.getName(), "%brand%", design.getBrandName());

            // Post async Front/Back + UV audit card to Discord
            DiscordWebhook.sendPublishedAudit(plugin, design, painting, designerSkin);

            // Rebuild combined unsynced pack and push immediately to the designer
            refreshUnsyncedBundle();
            if (player.isOnline()) {
                if (Configuration.getConfig().getBoolean("settings.give-designer-first-copy", true)) {
                    this.giveCopy(player, design);
                }
                TempPackServer temp = CitySwag.getTempPackServer();
                if (temp != null && temp.isRunning()
                        && Configuration.getConfig().getLong("settings.pack-reload-delay-seconds", 0) <= 0) {
                    temp.ensurePlayerHasUnsyncedPack(player);
                }
            }
            if (this.scheduleReload()) {
                Text.send(player, "pack-pending");
            }
        });
        return true;
    }

    public int[] readDesignPixels(Design design) {
        return design == null ? null : this.pack().readPixels(design);
    }

    public boolean giveCopy(Player player, Design design) {
        if (design.isRemoved()) return false;
        if (design.isSoldOut()) {
            Text.send(player, "sold-out", "%name%", design.getName());
            return false;
        }
        if (player.getInventory().firstEmpty() == -1) {
            Text.send(player, "inventory-full");
            return false;
        }
        CitySwag.getDatabaseManager().incrementMintedCount(design);
        int editionNumber = design.getMintedCount();
        player.getInventory().addItem(this.createItem(design, player, editionNumber));
        return true;
    }

    public ItemStack createItem(Design design, Player recipient, int editionNumber) {
        ItemStack item = new ItemStack(design.getType().leatherMaterial);
        LeatherArmorMeta meta = (LeatherArmorMeta) item.getItemMeta();
        meta.setColor(Color.fromRGB(design.getDominantRgb() & 0xFFFFFF));
        meta.addItemFlags(ItemFlag.HIDE_DYE);

        String dateStr = formatDate(design.getCreatedAt());
        String editionStr = design.isLimitedEdition()
                ? ("#" + editionNumber + " of " + design.getMaxEditions())
                : ("#" + editionNumber + " (Unlimited)");

        meta.lore(Text.miniList(Configuration.getConfig().getStringList("lang.item-lore"),
                "%name%", design.getName(),
                "%brand%", design.getBrandName(),
                "%collection%", design.getCollection(),
                "%edition%", editionStr,
                "%designer%", design.getDesignerName(),
                "%uuid%", design.getDesignerUuid().toString(),
                "%type%", design.getType().title(),
                "%date%", dateStr,
                "%id%", design.getId(),
                "%copier%", recipient.getName()));

        PersistentDataContainer data = meta.getPersistentDataContainer();
        setStr(data, "design_id", design.getId());
        setStr(data, "design_name", design.getName());
        setStr(data, "brand_name", design.getBrandName());
        setStr(data, "collection", design.getCollection());
        setStr(data, "designer_uuid", design.getDesignerUuid().toString());
        setStr(data, "designer_name", design.getDesignerName());
        setStr(data, "copier_uuid", recipient.getUniqueId().toString());
        setStr(data, "copier_name", recipient.getName());
        data.set(new NamespacedKey(plugin, "corp_id"), PersistentDataType.LONG, design.getCorpId());
        data.set(new NamespacedKey(plugin, "edition"), PersistentDataType.INTEGER, editionNumber);
        data.set(new NamespacedKey(plugin, "max_editions"), PersistentDataType.INTEGER, design.getMaxEditions());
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
        refreshUnsyncedBundle();
        plugin.getLogger().info(staff.getName() + " removed " + design.getId() + " by " + design.getDesignerName());
        Text.send(staff, "removed", "%name%", design.getName(), "%designer%", design.getDesignerName());
        this.scheduleReload();
        return true;
    }

    /**
     * Checks the lastModified timestamp of Nexo's compiled pack.zip (e.g. plugins/Nexo/pack/pack.zip).
     * Any design staged before Nexo finished compiling pack.zip is already inside Nexo's main pack,
     * so its temporary unsynced pack entry is retired automatically — surviving /plugman reload cleanly.
     */
    public void checkNexoCompiledPackMtime() {
        File packZip = resolveNexoCompiledPackZip();
        if (packZip == null || !packZip.isFile()) return;
        long mtime = packZip.lastModified();
        if (mtime <= 0 || mtime == lastObservedNexoPackMtime) return;
        lastObservedNexoPackMtime = mtime;

        // Subtract a 30s safety buffer so a design published mid-PackSquash compile isn't retired early
        if (CitySwag.getDatabaseManager().markDesignsSyncedUpTo(mtime - 30_000L)) {
            refreshUnsyncedBundle();
            plugin.getLogger().info("Nexo pack.zip updated — retired temporary packs for newly synced designs.");
        }
    }

    private File resolveNexoCompiledPackZip() {
        Path externalDir = Path.of(Configuration.getConfig().getString("settings.pack-dir",
                "plugins/Nexo/pack/external_packs/CitySwag"));
        // plugins/Nexo/pack/external_packs/CitySwag -> parent.parent is plugins/Nexo/pack
        Path parent = externalDir.getParent();
        Path nexoPackRoot = (parent != null && parent.getParent() != null) ? parent.getParent() : Path.of("plugins/Nexo/pack");
        return nexoPackRoot.resolve("pack.zip").toFile();
    }

    // ---- Automatic Unsynced Texture Delivery When Wearing Unsynced Garments ----

    @EventHandler
    public void onArmorEquip(PlayerArmorChangeEvent event) {
        ItemStack newItem = event.getNewItem();
        if (isUnsyncedGarment(newItem)) {
            TempPackServer temp = CitySwag.getTempPackServer();
            if (temp != null) temp.ensurePlayerHasUnsyncedPack(event.getPlayer());
        }
    }

    @EventHandler
    public void onJoinCheckWornArmor(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            if (isUnsyncedGarment(armor)) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    TempPackServer temp = CitySwag.getTempPackServer();
                    if (temp != null && player.isOnline()) temp.ensurePlayerHasUnsyncedPack(player);
                }, 25L);
                break;
            }
        }
    }

    @EventHandler
    public void onQuitCleanup(PlayerQuitEvent event) {
        TempPackServer temp = CitySwag.getTempPackServer();
        if (temp != null) temp.forgetPlayer(event.getPlayer().getUniqueId());
    }

    private boolean isUnsyncedGarment(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return false;
        String id = stack.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(plugin, "design_id"), PersistentDataType.STRING);
        if (id == null) return false;
        Design design = CitySwag.getDatabaseManager().getDesign(id);
        return design != null && !design.isRemoved() && !design.isSyncedToNexo();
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
