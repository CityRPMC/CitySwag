package com.olziedev.cityswag.painting;

import com.olziedev.cityswag.CitySwag;
import lombok.Getter;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;

import java.awt.Point;
import java.util.List;

/** One player's canvas and palette, floating in front of them and invisible to everyone else. */
@Getter
public class PaintSession {

    private static final double MAX_DISTANCE = 5;

    private final Player player;
    private final List<MapView> maps;
    private final Brush brush;
    private final Board board;
    private final List<ItemFrame> frames;
    private final List<PixelRenderer> renderers = List.of(new PixelRenderer(), new PixelRenderer());

    public PaintSession(Player player, Painting painting, Location block, BlockFace facing, List<MapView> maps) {
        this.player = player;
        this.maps = maps;
        this.brush = new Brush(painting);
        this.board = new Board(block.toVector(), facing);
        this.frames = List.of(this.frame(block, facing, 0), this.frame(besides(block, facing), facing, 1));
        this.draw();
    }

    /** The block to the viewer's right, which holds the palette. */
    public static Location besides(Location block, BlockFace facing) {
        return block.clone().add(Board.rightOf(facing));
    }

    private ItemFrame frame(Location block, BlockFace facing, int index) {
        MapView map = maps.get(index);
        List.copyOf(map.getRenderers()).forEach(map::removeRenderer);
        map.addRenderer(renderers.get(index));
        map.setTrackingPosition(false);

        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        meta.setMapView(map);
        item.setItemMeta(meta);

        ItemFrame frame = block.getWorld().spawn(block, ItemFrame.class, x -> {
            x.setVisibleByDefault(false);
            x.setPersistent(false);
            x.setFixed(true);
            x.setVisible(false);
            x.setInvulnerable(true);
            x.setFacingDirection(facing, true);
            x.setItem(item, false);
        });
        player.showEntity(CitySwag.getInstance(), frame);
        return frame;
    }

    public Point aim() {
        Location eye = player.getEyeLocation();
        return board.hit(eye.toVector(), eye.getDirection());
    }

    public boolean owns(Entity entity) {
        return frames.contains(entity);
    }

    /** Returns whether the painting should stay open. */
    public boolean tick(int releaseTicks) {
        Location frame = frames.getFirst().getLocation();
        if (!player.isOnline() || player.isDead() || !frames.stream().allMatch(Entity::isValid)
                || !frame.getWorld().equals(player.getWorld())
                || frame.distanceSquared(player.getLocation()) > MAX_DISTANCE * MAX_DISTANCE) return false;

        if (brush.tick(this.aim(), releaseTicks)) this.draw();
        return !brush.isDone();
    }

    /** Sent right away: the server on its own only refreshes framed maps twice a second. */
    private void draw() {
        renderers.get(0).show(Sheets.canvas(brush.getPainting()));
        renderers.get(1).show(Sheets.palette(brush.getColor(), brush.getTool(), brush.getSize()));
        maps.forEach(player::sendMap);
    }

    public void close() {
        brush.release();
        frames.forEach(Entity::remove);
    }
}
