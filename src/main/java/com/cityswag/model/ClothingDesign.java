package com.cityswag.model;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/**
 * Represents a player-created clothing draft or published blueprint.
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
    private int maxEditions; // 0 = unlimited
    private int mintedCount;
    private boolean published;
    private boolean revoked;
    private boolean syncedToNexo;
    private int[] pixels; // 64x32 ARGB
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
            boolean published,
            boolean revoked,
            boolean syncedToNexo,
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
        this.primaryColorRgb = primaryColorRgb;
        this.maxEditions = Math.max(0, maxEditions);
        this.mintedCount = Math.max(0, mintedCount);
        this.published = published;
        this.revoked = revoked;
        this.syncedToNexo = syncedToNexo;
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
        this.maxEditions = Math.max(0, maxEditions);
        touch();
    }

    public int getMintedCount() {
        return mintedCount;
    }

    public void setMintedCount(int mintedCount) {
        this.mintedCount = Math.max(0, mintedCount);
    }

    public boolean canMintMore() {
        return published && !revoked && (maxEditions == 0 || mintedCount < maxEditions);
    }

    public boolean isPublished() {
        return published;
    }

    public void setPublished(boolean published) {
        this.published = published;
        touch();
    }

    public boolean isRevoked() {
        return revoked;
    }

    public void setRevoked(boolean revoked) {
        this.revoked = revoked;
        touch();
    }

    public boolean isSyncedToNexo() {
        return syncedToNexo;
    }

    public void setSyncedToNexo(boolean syncedToNexo) {
        this.syncedToNexo = syncedToNexo;
    }

    public int[] getPixels() {
        return pixels;
    }

    public void setPixels(int[] newPixels) {
        if (newPixels != null && newPixels.length == PIXEL_COUNT) {
            this.pixels = Arrays.copyOf(newPixels, PIXEL_COUNT);
            touch();
        }
    }

    public int getPixel(int x, int y) {
        if (x < 0 || x >= TEX_WIDTH || y < 0 || y >= TEX_HEIGHT) {
            return 0;
        }
        return pixels[y * TEX_WIDTH + x];
    }

    public void setPixel(int x, int y, int argb) {
        if (x < 0 || x >= TEX_WIDTH || y < 0 || y >= TEX_HEIGHT) {
            return;
        }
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

    public byte[] serializePixels() {
        ByteBuffer buf = ByteBuffer.allocate(PIXEL_COUNT * 4);
        for (int p : pixels) {
            buf.putInt(p);
        }
        return buf.array();
    }

    public static int[] deserializePixels(byte[] bytes) {
        int[] out = new int[PIXEL_COUNT];
        if (bytes == null || bytes.length < PIXEL_COUNT * 4) {
            return out;
        }
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        for (int i = 0; i < PIXEL_COUNT; i++) {
            out[i] = buf.getInt();
        }
        return out;
    }

    /**
     * Computes a clean dominant color from painted pixels for auto-tinting the leather armor inventory icon.
     */
    public int computeDominantRgb() {
        long rSum = 0, gSum = 0, bSum = 0, count = 0;
        for (int argb : pixels) {
            int alpha = (argb >>> 24) & 0xFF;
            if (alpha < 128) continue;
            rSum += (argb >>> 16) & 0xFF;
            gSum += (argb >>> 8) & 0xFF;
            bSum += argb & 0xFF;
            count++;
        }
        if (count == 0) {
            return primaryColorRgb != 0 ? primaryColorRgb : 0xA06540; // leather default
        }
        int r = (int) (rSum / count);
        int g = (int) (gSum / count);
        int b = (int) (bSum / count);
        return (r << 16) | (g << 8) | b;
    }
}
