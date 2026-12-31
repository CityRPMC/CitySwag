package com.cityswag.painting;

import com.cityswag.CitySwag;
import com.cityswag.designs.Draft;
import com.cityswag.designs.Garment;
import com.cityswag.designs.ResourcePack;
import com.cityswag.managers.PaintManager;
import com.cityswag.utils.Text;
import com.cityswag.web.TempPackServer;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Equippable;
import lombok.Getter;
import lombok.Setter;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.map.MapView;
import org.bukkit.util.Vector;

import java.awt.Point;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * One player's private 3-map floating studio ([Preview Map] [Canvas Map] [Palette Map]),
 * invisible to everyone else, plus an optional private Test Fit Armor Stand.
 */
@Getter
public class PaintSession {

    private final Player player;
    private final Draft draft;
    private final Location leftBlock;
    private final BlockFace facing;
    private final List<MapView> maps;
    private final Brush brush;
    private final Board board;
    private final List<ItemFrame> frames;
    private final List<PixelRenderer> renderers = List.of(new PixelRenderer(), new PixelRenderer(), new PixelRenderer());
    private final Map<Garment, int[]> outfitBySlot = new EnumMap<>(Garment.class);
    private final Map<Garment, String> outfitKeyBySlot = new EnumMap<>(Garment.class);
    private final Map<Garment, Integer> outfitColorBySlot = new EnumMap<>(Garment.class);

    private int[] playerSkin;
    @Setter
    private boolean dialogOpen = false;

    private UUID activeTestFitPackUuid;
    private String activeTestFitPackId;
    private ArmorStand testFitStand;

    public PaintSession(
            Player player,
            Draft draft,
            Location leftBlock,
            BlockFace facing,
            List<MapView> maps,
            int[] initialSkin,
            Map<Garment, PaintManager.OutfitLayer> initialOutfit
    ) {
        this.player = player;
        this.draft = draft;
        this.leftBlock = leftBlock.clone();
        this.facing = facing;
        this.maps = maps;
        this.playerSkin = initialSkin;
        this.brush = new Brush(draft.getPainting());
        if (initialOutfit != null) {
            initialOutfit.forEach((slot, layer) -> {
                if (layer != null && layer.pixels() != null) {
                    outfitBySlot.put(slot, layer.pixels().clone());
                    outfitKeyBySlot.put(slot, layer.sourceKey());
                    outfitColorBySlot.put(slot, layer.dominantRgb());
                }
            });
        }
        this.board = new Board(leftBlock.toVector(), facing);
        Vector right = Board.rightOf(facing);
        this.frames = List.of(
                spawnFrame(leftBlock, facing, 0),
                spawnFrame(leftBlock.clone().add(right), facing, 1),
                spawnFrame(leftBlock.clone().add(right.clone().multiply(2)), facing, 2)
        );
        this.draw();
    }

    public String getOutfitLayerKey(Garment slot) {
        return brush.isShowOutfit() ? outfitKeyBySlot.get(slot) : null;
    }

    public void setOutfitLayer(Garment slot, PaintManager.OutfitLayer layer) {
        if (slot == draft.getGarment()) return;
        if (layer == null || layer.pixels() == null) {
            outfitBySlot.remove(slot);
            outfitKeyBySlot.remove(slot);
            outfitColorBySlot.remove(slot);
        } else {
            outfitBySlot.put(slot, layer.pixels().clone());
            outfitKeyBySlot.put(slot, layer.sourceKey());
            outfitColorBySlot.put(slot, layer.dominantRgb());
            brush.setShowOutfit(true);
        }
        this.draw();
    }

    public void clearOtherLayers() {
        outfitBySlot.clear();
        outfitKeyBySlot.clear();
        outfitColorBySlot.clear();
        brush.setShowOutfit(false);
        this.draw();
    }

    public void applyOutfit(Map<Garment, PaintManager.OutfitLayer> resolved) {
        outfitBySlot.clear();
        outfitKeyBySlot.clear();
        outfitColorBySlot.clear();
        if (resolved != null) {
            resolved.forEach((slot, layer) -> {
                if (slot != draft.getGarment() && layer != null && layer.pixels() != null) {
                    outfitBySlot.put(slot, layer.pixels().clone());
                    outfitKeyBySlot.put(slot, layer.sourceKey());
                    outfitColorBySlot.put(slot, layer.dominantRgb());
                }
            });
        }
        brush.setShowOutfit(true);
        this.draw();
    }

    public void updatePlayerSkin(int[] skin64) {
        this.playerSkin = skin64;
        this.draw();
    }

    private ItemFrame spawnFrame(Location block, BlockFace facing, int index) {
        MapView map = maps.get(index);
        List.copyOf(map.getRenderers()).forEach(map::removeRenderer);
        map.addRenderer(renderers.get(index));
        map.setTrackingPosition(false);

        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        meta.setMapView(map);
        item.setItemMeta(meta);

        ItemFrame frame = block.getWorld().spawn(block, ItemFrame.class, f -> {
            f.setVisibleByDefault(false);
            f.setPersistent(false);
            f.setFixed(true);
            f.setVisible(false);
            f.setInvulnerable(true);
            f.setFacingDirection(facing, true);
            f.setItem(item, false);
        });
        player.showEntity(CitySwag.getInstance(), frame);
        return frame;
    }

    public Point aim() {
        Location eye = player.getEyeLocation();
        return board.hit(eye.toVector(), eye.getDirection());
    }

    public boolean owns(Entity entity) {
        return frames.contains(entity) || (testFitStand != null && testFitStand.equals(entity));
    }

    /** Returns true if the session should remain open. */
    public boolean tick(int releaseTicks, double maxDistance) {
        Location centerFrame = frames.get(1).getLocation();
        if (!player.isOnline() || player.isDead() || !frames.stream().allMatch(Entity::isValid)
                || !centerFrame.getWorld().equals(player.getWorld())) {
            return false;
        }
        double allowedDist = dialogOpen ? Math.max(maxDistance, 12.0) : maxDistance;
        if (centerFrame.distanceSquared(player.getLocation()) > allowedDist * allowedDist) {
            return false;
        }

        if (brush.tick(this.aim(), releaseTicks)) {
            this.draw();
        }
        return !brush.isDone();
    }

    public void draw() {
        Painting p = brush.getPainting();
        renderers.get(0).show(Sheets.preview(p, outfitBySlot, playerSkin, brush.isShowOutfit()));
        renderers.get(1).show(Sheets.canvas(p, playerSkin, brush.getHoverSpot(), brush.getShapeAnchor(),
                brush.getTool(), brush.getSize(), brush.isMirror(), brush.getColor()));
        renderers.get(2).show(Sheets.palette(brush.getColor(), brush.getCustomColors(),
                brush.getTool(), brush.getSize(), brush.isMirror()));
        maps.forEach(player::sendMap);
    }

    /** Builds a ~5 KB stacked preview pack and equips a real private ArmorStand next to the board. */
    public void triggerTestFit() {
        TempPackServer server = CitySwag.getTempPackServer();
        if (server == null || !server.isRunning()) {
            Text.send(player, "testfit-disabled");
            return;
        }

        Map<Garment, int[]> combined = new EnumMap<>(Garment.class);
        if (brush.isShowOutfit() && outfitBySlot != null) {
            outfitBySlot.forEach((slot, px) -> {
                if (px != null) combined.put(slot, px.clone());
            });
        }
        combined.put(draft.getGarment(), draft.getPainting().rawPixels().clone());

        TempPackServer.PackHandle handle = server.registerTestFitPack(combined);
        if (handle == null) {
            Text.send(player, "testfit-disabled");
            return;
        }

        if (activeTestFitPackUuid != null) {
            player.removeResourcePack(activeTestFitPackUuid);
            server.removePack(activeTestFitPackId);
        }
        activeTestFitPackUuid = handle.packUuid();
        activeTestFitPackId = handle.packId();

        if (testFitStand == null || !testFitStand.isValid()) {
            Vector right = Board.rightOf(facing);
            Location standLoc = leftBlock.clone()
                    .add(0.5, -1.0, 0.5)
                    .subtract(right.clone().multiply(0.95))
                    .add(facing.getDirection().multiply(0.35));
            // Ensure stand rests cleanly above solid floor if leftBlock is only 1 block above ground
            if (!standLoc.getBlock().isPassable()) {
                standLoc.add(0, 1.0, 0);
            }
            standLoc.setYaw(faceToYaw(facing) - 20f);
            standLoc.setPitch(0f);

            testFitStand = leftBlock.getWorld().spawn(standLoc, ArmorStand.class, s -> {
                s.setVisibleByDefault(false);
                s.setPersistent(false);
                s.setGravity(false);
                s.setInvulnerable(true);
                s.setBasePlate(false);
                s.setArms(true);
                s.setSilent(true);
            });
            player.showEntity(CitySwag.getInstance(), testFitStand);
        }

        EntityEquipment eq = testFitStand.getEquipment();
        Map<Garment, ItemStack> previewAccessories = new EnumMap<>(Garment.class);
        boolean hasChest = false;
        if (eq != null) {
            eq.clear();
            for (Map.Entry<Garment, String> e : handle.assetIds().entrySet()) {
                Garment slot = e.getKey();
                ItemStack piece = new ItemStack(slot.leatherMaterial);
                var meta = piece.getItemMeta();
                if (meta instanceof LeatherArmorMeta lm) {
                    int rgb = (slot == draft.getGarment())
                            ? draft.getPainting().dominantRgb()
                            : outfitColorBySlot.getOrDefault(slot, Painting.DEFAULT_LEATHER_RGB);
                    lm.setColor(Color.fromRGB(rgb));
                }
                meta.setUnbreakable(true);
                meta.addItemFlags(ItemFlag.HIDE_DYE, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
                piece.setItemMeta(meta);
                if (slot.isClothing()) {
                    piece.setData(DataComponentTypes.EQUIPPABLE, Equippable.equippable(slot.equipmentSlot)
                            .assetId(Key.key(ResourcePack.NAMESPACE, e.getValue()))
                            .build());
                    eq.setItem(slot.equipmentSlot, piece);
                    if (slot == Garment.SHIRT) hasChest = true;
                } else {
                    piece.setData(DataComponentTypes.ITEM_MODEL, Key.key(ResourcePack.NAMESPACE, e.getValue()));
                    if (slot == draft.getGarment() || eq.getItemInMainHand().getType().isAir()) {
                        eq.setItemInMainHand(piece.clone());
                    }
                    if (slot.supports3dRider) {
                        previewAccessories.put(slot, piece);
                    }
                }
            }
            if (!handle.assetIds().containsKey(Garment.HAT)) {
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta sm = (SkullMeta) head.getItemMeta();
                sm.setOwningPlayer(player);
                head.setItemMeta(sm);
                eq.setHelmet(head);
            }
        }
        if (CitySwag.getRiderRenderer() != null) {
            CitySwag.getRiderRenderer().showTestFitRiders(player, testFitStand, previewAccessories, hasChest);
        }

        player.addResourcePack(handle.packUuid(), handle.url(), handle.sha1(),
                "CitySwag Test Fit: loading live preview of your clothing.", false);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_LEATHER, 0.8f, 1.15f);
        Text.send(player, "testfit-pushed");
    }

    private static float faceToYaw(BlockFace face) {
        return switch (face) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> 0f;
        };
    }

    public void close() {
        brush.release();
        frames.forEach(Entity::remove);
        if (testFitStand != null && testFitStand.isValid()) {
            if (CitySwag.getRiderRenderer() != null) {
                CitySwag.getRiderRenderer().clearTestFitRiders(player, testFitStand);
            }
            testFitStand.remove();
        }
        testFitStand = null;
        if (activeTestFitPackUuid != null) {
            if (player.isOnline()) {
                player.removeResourcePack(activeTestFitPackUuid);
            }
            TempPackServer server = CitySwag.getTempPackServer();
            if (server != null) server.removePack(activeTestFitPackId);
            activeTestFitPackUuid = null;
            activeTestFitPackId = null;
        }
    }
}
