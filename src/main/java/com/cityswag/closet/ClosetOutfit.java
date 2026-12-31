package com.cityswag.closet;

import com.cityswag.tailoring.GarmentItem;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One saved wardrobe slot (1..5) for a citizen.
 * Stores 10 reserved equipment indices (0..3 = Hat, Shirt, Pants, Boots; 4..9 = Phase 6 Jewelry & Bags)
 * so Phase 6 accessories slot directly in without a schema migration.
 */
@Getter
public final class ClosetOutfit {

    public static final int MAX_OUTFITS = 5;
    public static final int TOTAL_SLOTS = 10;
    public static final int IDX_HAT = 0;
    public static final int IDX_SHIRT = 1;
    public static final int IDX_PANTS = 2;
    public static final int IDX_BOOTS = 3;

    private final UUID ownerUuid;
    private final int slotIndex; // 0..4
    @Setter
    private String name;
    private final ItemStack[] items = new ItemStack[TOTAL_SLOTS];
    @Setter
    private long updatedAt;

    public ClosetOutfit(UUID ownerUuid, int slotIndex, String name, ItemStack[] loaded, long updatedAt) {
        this.ownerUuid = ownerUuid;
        this.slotIndex = slotIndex;
        this.name = (name == null || name.isBlank()) ? defaultName(slotIndex) : name;
        this.updatedAt = updatedAt;
        if (loaded != null) {
            for (int i = 0; i < Math.min(TOTAL_SLOTS, loaded.length); i++) {
                ItemStack it = loaded[i];
                if (it != null && !it.getType().isAir()) {
                    this.items[i] = it.clone();
                }
            }
        }
    }

    public static String defaultName(int slotIndex) {
        return "Outfit " + (slotIndex + 1);
    }

    public static int armorSlotToIndex(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> IDX_HAT;
            case CHEST -> IDX_SHIRT;
            case LEGS -> IDX_PANTS;
            case FEET -> IDX_BOOTS;
            default -> -1;
        };
    }

    public static EquipmentSlot indexToArmorSlot(int index) {
        return switch (index) {
            case IDX_HAT -> EquipmentSlot.HEAD;
            case IDX_SHIRT -> EquipmentSlot.CHEST;
            case IDX_PANTS -> EquipmentSlot.LEGS;
            case IDX_BOOTS -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    public ItemStack getItem(int index) {
        if (index < 0 || index >= TOTAL_SLOTS) return null;
        ItemStack it = items[index];
        return (it == null || it.getType().isAir()) ? null : it.clone();
    }

    public void setItem(int index, ItemStack stack) {
        if (index < 0 || index >= TOTAL_SLOTS) return;
        this.items[index] = (stack == null || stack.getType().isAir()) ? null : stack.clone();
    }

    public boolean isEmpty() {
        for (ItemStack it : items) {
            if (it != null && !it.getType().isAir()) return false;
        }
        return true;
    }

    public int pieceCount() {
        int count = 0;
        for (ItemStack it : items) {
            if (it != null && !it.getType().isAir()) count++;
        }
        return count;
    }

    public List<String> summaryLines() {
        List<String> lines = new ArrayList<>();
        String[] labels = {"Hat", "Shirt", "Pants", "Boots"};
        for (int i = 0; i < 4; i++) {
            ItemStack piece = items[i];
            if (GarmentItem.isGarment(piece)) {
                lines.add("<gray>" + labels[i] + ": <white>" + GarmentItem.getDesignName(piece)
                        + " <dark_gray>(" + GarmentItem.getBrandName(piece) + ")");
            } else {
                lines.add("<dark_gray>" + labels[i] + ": Empty");
            }
        }
        String[] accLabels = {"Eyewear", "Neck", "Bag", "Wrist", "Ring", "Pin"};
        for (int i = 4; i < TOTAL_SLOTS; i++) {
            ItemStack piece = items[i];
            if (GarmentItem.isGarment(piece)) {
                lines.add("<gray>" + accLabels[i - 4] + ": <light_purple>" + GarmentItem.getDesignName(piece)
                        + " <dark_gray>(" + GarmentItem.getBrandName(piece) + ")");
            }
        }
        return lines;
    }

    public ItemStack[] cloneContents() {
        ItemStack[] copy = new ItemStack[TOTAL_SLOTS];
        for (int i = 0; i < TOTAL_SLOTS; i++) {
            if (items[i] != null && !items[i].getType().isAir()) {
                copy[i] = items[i].clone();
            }
        }
        return copy;
    }
}
