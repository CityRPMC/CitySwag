package com.cityswag.model;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/**
 * Represents a clothing draft, pending moderation entry, or approved blueprint.
 */
public class ClothingDesign {
    public static final int TEX_WIDTH = 64;
    public static final int TEX_HEIGHT = 32;
    public static final int PIXEL_COUNT = TEX_WIDTH * TEX_HEIGHT;

    private final String id;
    private String name;
    private String brand;
    private String collection;
    private final UUID designerUuid;
    private String designerName;
    private final GarmentSlot slot;
    private int primaryColorRgb;
    private int maxEditions; // 0 = unlimited (factory-eligible); >0 = Limited Edition (hand-tailored only)
    private int mintedCount;
    private int masterCount;
    private DesignStatus status;
    private boolean syncedToNexo;
    private int likes;
    private int dislikes;
    private int[] pixels;
    private final long createdAt;
    private long updatedAt;

    public ClothingDesign(
            String id,
            String name,
            String brand,
            String collection,
            UUID designerUuid,
            String designerName,
            GarmentSlot slot,
            int primaryColorRgb,
            int maxEditions,
            int mintedCount,
            int masterCount,
            DesignStatus status,
            boolean syncedToNexo,
            int likes,
            int dislikes,
            int[] pixels,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.name = name;
        this.brand = brand;
        this.collection = collection;
        this.designerUuid = designerUuid;
        this.designerName = designerName;
        this.slot = slot;
        this.primaryColorRgb = primaryColorRgb & 0xFFFFFF;
        this.maxEditions = Math.max(0, maxEditions);
        this.mintedCount = Math.max(0, mintedCount);
        this.masterCount = Math.max(0, masterCount);
        this.status = status == null ? DesignStatus.DRAFT : status;
        this.syncedToNexo = syncedToNexo;
        this.likes = Math.max(0, likes);
        this.dislikes = Math.max(0, dislikes);
        this.pixels = (pixels != null && pixels.length == PIXEL_COUNT)
                ? Arrays.copyOf(pixels, PIXEL_COUNT)
                : new int[PIXEL_COUNT];
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        touch();
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
        touch();
    }

    public String getCollection() {
        return collection;
    }

    public void setCollection(String collection) {
        this.collection = collection;
        touch();
    }

    public UUID getDesignerUuid() {
        return designerUuid;
    }

    public String getDesignerName() {
        return designerName;
    }

    public void setDesignerName(String designerName) {
        this.designerName = designerName;
    }

    public GarmentSlot getSlot() {
        return slot;
    }

    public int getPrimaryColorRgb() {
        return primaryColorRgb;
    }

    public void setPrimaryColorRgb(int primaryColorRgb) {
        this.primaryColorRgb = primaryColorRgb & 0xFFFFFF;
    }

    public int getMaxEditions() {
        return maxEditions;
    }

    public void setMaxEditions(int maxEditions) {
        if (!isLocked()) {
            this.maxEditions = Math.max(0, maxEditions);
            touch();
        }
    }

    public boolean isLimitedEdition() {
        return maxEditions > 0;
    }

    public int getMintedCount() {
        return mintedCount;
    }

    public void setMintedCount(int mintedCount) {
        this.mintedCount = Math.max(0, mintedCount);
    }

    public int getMasterCount() {
        return masterCount;
    }

    public void setMasterCount(int masterCount) {
        this.masterCount = Math.max(0, masterCount);
    }

    /**
     * Once any garment or Master Pattern has been produced, the design's pixels and edition cap are permanently locked.
     */
    public boolean isLocked() {
        return mintedCount > 0 || masterCount > 0;
    }

    public boolean canMintMore() {
        return status == DesignStatus.APPROVED && (maxEditions == 0 || mintedCount < maxEditions);
    }

    public DesignStatus getStatus() {
        return status;
    }

    public void setStatus(DesignStatus status) {
        this.status = status;
        touch();
    }

    public boolean isApproved() {
        return status == DesignStatus.APPROVED;
    }

    public boolean isRevoked() {
        return status == DesignStatus.REVOKED;
    }

    public boolean isSyncedToNexo() {
        return syncedToNexo;
    }

    public void setSyncedToNexo(boolean syncedToNexo) {
        this.syncedToNexo = syncedToNexo;
    }

    public int getLikes() {
        return likes;
    }

    public int getDislikes() {
        return dislikes;
    }

    public int getNetRating() {
        return likes - dislikes;
    }

    public void setVotes(int likes, int dislikes) {
        this.likes = Math.max(0, likes);
        this.dislikes = Math.max(0, dislikes);
    }

    public int[] getPixels() {
        return pixels;
    }

    public void setPixels(int[] newPixels) {
        if (!isLocked() && newPixels != null && newPixels.length == PIXEL_COUNT) {
            this.pixels = Arrays.copyOf(newPixels, PIXEL_COUNT);
            touch();
        }
    }

    public void clearPixels() {
        if (!isLocked()) {
            Arrays.fill(this.pixels, 0);
            touch();
        }
    }

    public int getPixel(int x, int y) {
        if (x < 0 || x >= TEX_WIDTH || y < 0 || y >= TEX_HEIGHT) return 0;
        return pixels[y * TEX_WIDTH + x];
    }

    public void setPixel(int x, int y, int argb) {
        if (isLocked() || x < 0 || x >= TEX_WIDTH || y < 0 || y >= TEX_HEIGHT) return;
        pixels[y * TEX_WIDTH + x] = argb;
        touch();
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void touch() {
        this.updatedAt = System.currentTimeMillis();
    }

    /**
     * Computes the fraction (0.0-1.0) of primary UV region pixels that are painted (alpha >= 128).
     */
    public double computeUvCoverage() {
        int total = 0;
        int painted = 0;
        // First two regions of every GarmentSlot are the primary Front & Back faces
        var regions = slot.getRegions();
        int count = Math.min(2, regions.size());
        for (int r = 0; r < count; r++) {
            UvRegion reg = regions.get(r);
            for (int dy = 0; dy < reg.uvHeight(); dy++) {
                for (int dx = 0; dx < reg.uvWidth(); dx++) {
                    total++;
                    int argb = getPixel(reg.uvX() + dx, reg.uvY() + dy);
                    if (((argb >>> 24) & 0xFF) >= 128) {
                        painted++;
                    }
                }
            }
        }
        return total == 0 ? 0.0 : (double) painted / total;
    }

    public byte[] serializePixels() {
        ByteBuffer buf = ByteBuffer.allocate(PIXEL_COUNT * 4);
        for (int p : pixels) buf.putInt(p);
        return buf.array();
    }

    public static int[] deserializePixels(byte[] bytes) {
        int[] out = new int[PIXEL_COUNT];
        if (bytes == null || bytes.length < PIXEL_COUNT * 4) return out;
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        for (int i = 0; i < PIXEL_COUNT; i++) out[i] = buf.getInt();
        return out;
    }

    public int computeDominantRgb() {
        long rSum = 0, gSum = 0, bSum = 0, count = 0;
        for (int argb : pixels) {
            if (((argb >>> 24) & 0xFF) < 128) continue;
            rSum += (argb >>> 16) & 0xFF;
            gSum += (argb >>> 8) & 0xFF;
            bSum += argb & 0xFF;
            count++;
        }
        if (count == 0) {
            return primaryColorRgb != 0 ? primaryColorRgb : 0xA06540;
        }
        return (int) (((rSum / count) << 16) | ((gSum / count) << 8) | (bSum / count));
    }
}
