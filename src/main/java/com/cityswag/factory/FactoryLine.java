package com.cityswag.factory;

import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.tailoring.QualityTier;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Persistent state for a horizontal 3-block [Input Barrel] - [Loom] - [Output Barrel] garment factory.
 */
@Getter
@Setter
public final class FactoryLine {

    public record BlockKey(String world, int x, int y, int z) {
        public static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    private final String id;
    private final String worldName;
    private final int loomX;
    private final int loomY;
    private final int loomZ;
    private BlockFace inputFace;

    private final UUID ownerUuid;
    private final String ownerName;
    /** 0 for Personal factory; >0 for a CityCorp company factory. */
    private long corpId;
    private String brandName;

    private QualityTier tier;
    private int fabricOptionIndex;
    private JewelryMaterial jewelryMaterial = JewelryMaterial.GOLD;
    private final List<String> infusionIds = new ArrayList<>();

    private boolean running;
    private int progressSeconds;
    private int itemsSinceMaintenance;
    private int totalCrafted;
    private final long createdAt;

    private transient String liveStatus = "Idle";

    public FactoryLine(
            String id,
            String worldName,
            int loomX,
            int loomY,
            int loomZ,
            BlockFace inputFace,
            UUID ownerUuid,
            String ownerName,
            long corpId,
            String brandName,
            QualityTier tier,
            int fabricOptionIndex,
            List<String> infusionIds,
            boolean running,
            int itemsSinceMaintenance,
            int totalCrafted,
            long createdAt
    ) {
        this.id = id;
        this.worldName = worldName;
        this.loomX = loomX;
        this.loomY = loomY;
        this.loomZ = loomZ;
        this.inputFace = normalizeHorizontal(inputFace);
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.corpId = corpId;
        this.brandName = (brandName == null || brandName.isBlank()) ? "Personal" : brandName;
        this.tier = tier == null ? QualityTier.STANDARD : tier;
        this.fabricOptionIndex = Math.max(0, fabricOptionIndex);
        if (infusionIds != null) {
            for (String inf : infusionIds) {
                String clean = inf.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty() && !this.infusionIds.contains(clean)) {
                    this.infusionIds.add(clean);
                }
            }
        }
        this.running = running;
        this.itemsSinceMaintenance = Math.max(0, itemsSinceMaintenance);
        this.totalCrafted = Math.max(0, totalCrafted);
        this.createdAt = createdAt;
        this.liveStatus = running ? "Ready" : "Paused";
    }

    public static BlockFace normalizeHorizontal(BlockFace face) {
        if (face == BlockFace.NORTH || face == BlockFace.SOUTH || face == BlockFace.EAST || face == BlockFace.WEST) {
            return face;
        }
        return BlockFace.NORTH;
    }

    public BlockFace outputFace() {
        return inputFace.getOppositeFace();
    }

    public boolean isCorporate() {
        return corpId > 0;
    }

    public World world() {
        return Bukkit.getWorld(worldName);
    }

    /** Checks whether all 3 blocks' chunks are currently loaded without loading any unloaded chunk. */
    public boolean areChunksLoaded() {
        World w = world();
        if (w == null) return false;
        int inX = loomX + inputFace.getModX();
        int inZ = loomZ + inputFace.getModZ();
        int outX = loomX + outputFace().getModX();
        int outZ = loomZ + outputFace().getModZ();
        return w.isChunkLoaded(loomX >> 4, loomZ >> 4)
                && w.isChunkLoaded(inX >> 4, inZ >> 4)
                && w.isChunkLoaded(outX >> 4, outZ >> 4);
    }

    public Location loomLocation() {
        World w = world();
        return w == null ? null : new Location(w, loomX, loomY, loomZ);
    }

    public Block loomBlock() {
        World w = world();
        return w == null ? null : w.getBlockAt(loomX, loomY, loomZ);
    }

    public Block inputBlock() {
        World w = world();
        return w == null ? null : w.getBlockAt(loomX + inputFace.getModX(), loomY, loomZ + inputFace.getModZ());
    }

    public Block outputBlock() {
        BlockFace out = outputFace();
        World w = world();
        return w == null ? null : w.getBlockAt(loomX + out.getModX(), loomY, loomZ + out.getModZ());
    }

    public List<BlockKey> allBlockKeys() {
        BlockFace out = outputFace();
        return List.of(
                new BlockKey(worldName, loomX + inputFace.getModX(), loomY, loomZ + inputFace.getModZ()),
                new BlockKey(worldName, loomX, loomY, loomZ),
                new BlockKey(worldName, loomX + out.getModX(), loomY, loomZ + out.getModZ())
        );
    }

    public void cycleTier() {
        this.tier = this.tier.next();
        this.fabricOptionIndex = 0;
        this.progressSeconds = 0;
    }

    public void cycleJewelryMaterial() {
        this.jewelryMaterial = (this.jewelryMaterial == null ? JewelryMaterial.GOLD : this.jewelryMaterial).next();
        this.progressSeconds = 0;
    }

    public void toggleInfusion(String infusionId, int maxAllowed) {
        String clean = infusionId.toLowerCase(Locale.ROOT);
        if (!infusionIds.remove(clean)) {
            if (infusionIds.size() >= maxAllowed) {
                infusionIds.removeFirst();
            }
            infusionIds.add(clean);
        }
        this.progressSeconds = 0;
    }

    public String serializedInfusions() {
        return String.join(",", infusionIds);
    }

    public static List<String> parseInfusionsCsv(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        List<String> list = new ArrayList<>();
        for (String p : csv.split(",")) {
            String t = p.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty() && !list.contains(t)) list.add(t);
        }
        return list;
    }
}
