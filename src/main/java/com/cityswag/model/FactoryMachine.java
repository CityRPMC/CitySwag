package com.cityswag.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;

import java.util.List;
import java.util.UUID;

/**
 * Registered Barrel-Loom-Barrel garment factory controller state.
 * Persisted in SQLite/MySQL so active batches and calibration survive restarts.
 */
public class FactoryMachine {
    public record BlockKey(String worldName, int x, int y, int z) {
        public static BlockKey of(Location loc) {
            return new BlockKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }

        public Location toLocation() {
            World w = Bukkit.getWorld(worldName);
            return w == null ? null : new Location(w, x, y, z);
        }

        public boolean isChunkLoaded() {
            World w = Bukkit.getWorld(worldName);
            return w != null && w.isChunkLoaded(x >> 4, z >> 4);
        }

        @Override
        public String toString() {
            return worldName + ":" + x + "," + y + "," + z;
        }
    }

    private final BlockKey key;
    private final UUID ownerUuid;
    private final BlockFace facing; // orientation from Input(-1,0,0) -> Loom(0,0,0) -> Output(1,0,0)
    private int calibrationScore;
    private int calibratedBatchesRemaining;

    // Active batch snapshot (empty/null activeBatchId means idle)
    private String activeBatchId;
    private long deadlineEpochMs;
    private String activeDesignId;
    private int activeQuality;
    private List<String> activeInfusions;

    public FactoryMachine(
            BlockKey key,
            UUID ownerUuid,
            BlockFace facing,
            int calibrationScore,
            int calibratedBatchesRemaining,
            String activeBatchId,
            long deadlineEpochMs,
            String activeDesignId,
            int activeQuality,
            List<String> activeInfusions
    ) {
        this.key = key;
        this.ownerUuid = ownerUuid;
        this.facing = facing;
        this.calibrationScore = calibrationScore;
        this.calibratedBatchesRemaining = Math.max(0, calibratedBatchesRemaining);
        this.activeBatchId = activeBatchId == null ? "" : activeBatchId;
        this.deadlineEpochMs = deadlineEpochMs;
        this.activeDesignId = activeDesignId == null ? "" : activeDesignId;
        this.activeQuality = activeQuality;
        this.activeInfusions = activeInfusions == null ? List.of() : List.copyOf(activeInfusions);
    }

    public BlockKey getKey() {
        return key;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public BlockFace getFacing() {
        return facing;
    }

    public int getCalibrationScore() {
        return calibrationScore;
    }

    public void setCalibration(int score, int batches) {
        this.calibrationScore = Math.max(0, Math.min(100, score));
        this.calibratedBatchesRemaining = Math.max(0, batches);
    }

    public int getCalibratedBatchesRemaining() {
        return calibratedBatchesRemaining;
    }

    public boolean isProcessing() {
        return activeBatchId != null && !activeBatchId.isEmpty();
    }

    public String getActiveBatchId() {
        return activeBatchId;
    }

    public long getDeadlineEpochMs() {
        return deadlineEpochMs;
    }

    public String getActiveDesignId() {
        return activeDesignId;
    }

    public int getActiveQuality() {
        return activeQuality;
    }

    public List<String> getActiveInfusions() {
        return activeInfusions;
    }

    public void startBatch(String batchId, long deadlineMs, String designId, int quality, List<String> infusions) {
        this.activeBatchId = batchId;
        this.deadlineEpochMs = deadlineMs;
        this.activeDesignId = designId;
        this.activeQuality = quality;
        this.activeInfusions = infusions == null ? List.of() : List.copyOf(infusions);
        this.calibratedBatchesRemaining = Math.max(0, this.calibratedBatchesRemaining - 1);
    }

    public void clearActiveBatch() {
        this.activeBatchId = "";
        this.deadlineEpochMs = 0L;
        this.activeDesignId = "";
        this.activeQuality = 0;
        this.activeInfusions = List.of();
    }

    /**
     * Computes rotated offset relative to the Loom controller.
     * For NORTH facing: right = +X, so (-1,0,0) = West (Input), (+1,0,0) = East (Output).
     */
    public BlockKey offsetKey(int relRight, int relY, int relForward) {
        int rx, rz;
        switch (facing) {
            case NORTH -> {
                rx = relRight;
                rz = -relForward;
            }
            case SOUTH -> {
                rx = -relRight;
                rz = relForward;
            }
            case EAST -> {
                rx = relForward;
                rz = relRight;
            }
            case WEST -> {
                rx = -relForward;
                rz = -relRight;
            }
            default -> {
                rx = relRight;
                rz = 0;
            }
        }
        return new BlockKey(key.worldName(), key.x() + rx, key.y() + relY, key.z() + rz);
    }

    public BlockKey inputBarrelKey() {
        return offsetKey(-1, 0, 0);
    }

    public BlockKey outputBarrelKey() {
        return offsetKey(1, 0, 0);
    }
}
