package com.olziedev.cityswag.managers;

import com.olziedev.cityswag.CitySwag;
import com.olziedev.cityswag.designs.Garment;
import com.olziedev.cityswag.painting.PaintSession;
import com.olziedev.cityswag.painting.Painting;
import com.olziedev.cityswag.utils.Configuration;
import com.olziedev.cityswag.utils.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.map.MapView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/** Opens canvases, passes clicks to them and saves unfinished paintings. */
public class PaintManager extends Manager implements Listener {

    private final Map<UUID, PaintSession> sessions = new HashMap<>();
    /** Every map ever created stays in the world's data, so finished ones are used again. */
    private final Deque<Integer> freeMaps = new ArrayDeque<>();
    private final List<Integer> allMaps = new ArrayList<>();
    private final File mapsFile;

    public PaintManager(CitySwag plugin) {
        super(plugin);
        this.mapsFile = new File(plugin.getDataFolder(), "maps.yml");
    }

    @Override
    public void setup() {
        allMaps.addAll(YamlConfiguration.loadConfiguration(mapsFile).getIntegerList("maps"));
        freeMaps.addAll(allMaps);
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    /** Opens the player's draft of this type, or a blank one. */
    public void open(Player player, Garment garment) {
        CitySwag.getDatabaseManager().loadDraft(player.getUniqueId(), garment, draft -> {
            if (!player.isOnline()) return;

            PaintSession current = sessions.get(player.getUniqueId());
            Painting painting = draft;
            if (current != null) {
                // The open canvas is newer than the draft that was just loaded.
                if (current.getBrush().getPainting().getGarment() == garment) painting = current.getBrush().getPainting();
                this.close(current);
            }
            this.show(player, painting == null ? new Painting(garment) : painting);
        }, () -> Utils.send(player, "draft-failed"));
    }

    private void show(Player player, Painting painting) {
        BlockFace facing = player.getFacing().getOppositeFace();
        Location block = player.getEyeLocation().getBlock().getRelative(player.getFacing()).getLocation();
        if (!block.getBlock().isPassable() || !PaintSession.besides(block, facing).getBlock().isPassable()) {
            Utils.send(player, "no-space");
            return;
        }
        List<MapView> maps = List.of(this.takeMap(player.getWorld()), this.takeMap(player.getWorld()));
        sessions.put(player.getUniqueId(), new PaintSession(player, painting, block, facing, maps));
        Utils.send(player, "painting");
    }

    /** Turns the open painting, or else the newest draft, into a design. */
    public void finish(Player player, String name) {
        PaintSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            this.close(session);
            CitySwag.getDesignManager().create(player, name, session.getBrush().getPainting());
            return;
        }
        CitySwag.getDatabaseManager().loadDraft(player.getUniqueId(), null, draft -> {
            if (draft == null) Utils.send(player, "no-drafts");
            else CitySwag.getDesignManager().create(player, name, draft);
        }, () -> Utils.send(player, "draft-failed"));
    }

    private void tick() {
        int releaseTicks = Configuration.getConfig().getInt("settings.release-ticks");
        for (PaintSession session : List.copyOf(sessions.values())) {
            if (session.tick(releaseTicks)) continue;
            this.close(session);
            Utils.send(session.getPlayer(), "draft-saved", "%type%", session.getBrush().getPainting().getGarment().id());
        }
    }

    private void close(PaintSession session) {
        if (!sessions.remove(session.getPlayer().getUniqueId(), session)) return;
        session.close();
        session.getMaps().forEach(map -> freeMaps.add(map.getId()));
        if (session.getBrush().isChanged()) {
            CitySwag.getDatabaseManager().saveDraft(session.getPlayer().getUniqueId(), session.getBrush().getPainting());
        }
    }

    @SuppressWarnings("deprecation")
    private MapView takeMap(World world) {
        while (!freeMaps.isEmpty()) {
            MapView map = Bukkit.getMap(freeMaps.poll());
            if (map != null) return map;
        }
        MapView map = Bukkit.createMap(world);
        allMaps.add(map.getId());
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("maps", allMaps);
        try {
            yaml.save(mapsFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Could not save maps.yml", ex);
        }
        return map;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClickFrame(PlayerInteractEntityEvent event) {
        PaintSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null || !session.owns(event.getRightClicked())) return;

        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) session.getBrush().click();
    }

    /** Catches clicks that slip past the frames, so painting near an edge doesn't use the item in hand. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent event) {
        PaintSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session == null || !event.getAction().isRightClick() || session.aim() == null) return;

        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND) session.getBrush().click();
    }

    @EventHandler
    public void onDamage(EntityDamageEvent event) {
        this.protect(event.getEntity(), event);
    }

    @EventHandler
    public void onBreak(HangingBreakEvent event) {
        this.protect(event.getEntity(), event);
    }

    private void protect(Entity entity, Cancellable event) {
        if (sessions.values().stream().anyMatch(x -> x.owns(entity))) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        PaintSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null) this.close(session);
    }

    @Override
    public void close() {
        List.copyOf(sessions.values()).forEach(this::close);
    }
}
