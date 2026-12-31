package com.cityswag.jewelry;

import com.cityswag.designs.Garment;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Persistent 6-slot equipped Jewelry & Wearable Bag loadout for one player
 * (FACE, NECK, BACK, WRIST, FINGER, PIN), plus the player's choice of which up-to-3
 * 3D-capable slots (FACE, NECK, BACK, WRIST) are visibly rendered on their body.
 */
@Getter
public final class AccessoryLoadout {

    public static final List<Garment> SLOTS = Garment.accessoryValues();
    public static final List<Garment> RIDER_ELIGIBLE = List.of(
            Garment.BACK, Garment.NECK, Garment.FACE, Garment.WRIST
    );

    private final UUID playerUuid;
    private final EnumMap<Garment, ItemStack> equipped = new EnumMap<>(Garment.class);
    /** Subset of RIDER_ELIGIBLE (at most maxVisible, default 3) chosen to render in 3D. */
    private final EnumSet<Garment> visible3dSlots = EnumSet.of(Garment.BACK, Garment.NECK, Garment.FACE);
    /**
     * Unique garment_uuid of the single Wedding Ring designated as this player's Primary Protected Ring.
     * Players with multiple spouses can only protect ONE primary wedding ring at a time.
     */
    @Setter
    private String primaryWeddingRingUuid = null;
    @Setter
    private long updatedAt;

    public AccessoryLoadout(UUID playerUuid) {
        this.playerUuid = playerUuid;
        this.updatedAt = System.currentTimeMillis();
    }

    public ItemStack get(Garment slot) {
        if (slot == null || !slot.isAccessory()) return null;
        ItemStack it = equipped.get(slot);
        return (it == null || it.getType().isAir()) ? null : it.clone();
    }

    public void set(Garment slot, ItemStack stack) {
        if (slot == null || !slot.isAccessory()) return;
        if (stack == null || stack.getType().isAir()) {
            equipped.remove(slot);
        } else {
            ItemStack copy = stack.clone();
            copy.setAmount(1);
            equipped.put(slot, copy);
        }
        this.updatedAt = System.currentTimeMillis();
    }

    public boolean isEmpty() {
        for (ItemStack it : equipped.values()) {
            if (it != null && !it.getType().isAir()) return false;
        }
        return true;
    }

    public boolean isVisible3d(Garment slot) {
        return slot != null && slot.supports3dRider && visible3dSlots.contains(slot);
    }

    /**
     * Toggles 3D visibility for {@code slot}. If turning on would exceed {@code maxVisible},
     * rotates out one of the other enabled slots so the player never exceeds the 3-rider cap.
     */
    public boolean toggleVisible3d(Garment slot, int maxVisible) {
        if (slot == null || !slot.supports3dRider) return false;
        if (visible3dSlots.contains(slot)) {
            visible3dSlots.remove(slot);
            this.updatedAt = System.currentTimeMillis();
            return false;
        }
        int cap = Math.clamp(maxVisible, 1, RIDER_ELIGIBLE.size());
        while (visible3dSlots.size() >= cap) {
            // Prefer dropping an unequipped slot first, else drop the last in RIDER_ELIGIBLE order
            Garment toDrop = null;
            for (int i = RIDER_ELIGIBLE.size() - 1; i >= 0; i--) {
                Garment cand = RIDER_ELIGIBLE.get(i);
                if (visible3dSlots.contains(cand) && get(cand) == null) {
                    toDrop = cand;
                    break;
                }
            }
            if (toDrop == null) {
                for (int i = RIDER_ELIGIBLE.size() - 1; i >= 0; i--) {
                    Garment cand = RIDER_ELIGIBLE.get(i);
                    if (visible3dSlots.contains(cand)) {
                        toDrop = cand;
                        break;
                    }
                }
            }
            if (toDrop == null) break;
            visible3dSlots.remove(toDrop);
        }
        visible3dSlots.add(slot);
        this.updatedAt = System.currentTimeMillis();
        return true;
    }

    /** Active equipped items that should render as 3D riders (never exceeding {@code maxVisible}). */
    public EnumMap<Garment, ItemStack> resolveVisibleRiders(int maxVisible) {
        int cap = Math.clamp(maxVisible, 1, 4);
        EnumMap<Garment, ItemStack> out = new EnumMap<>(Garment.class);
        for (Garment slot : RIDER_ELIGIBLE) {
            if (out.size() >= cap) break;
            if (!visible3dSlots.contains(slot)) continue;
            ItemStack item = get(slot);
            if (item != null) {
                out.put(slot, item);
            }
        }
        return out;
    }

    public ItemStack[] toSerializedArray() {
        ItemStack[] arr = new ItemStack[SLOTS.size()];
        for (int i = 0; i < SLOTS.size(); i++) {
            ItemStack it = equipped.get(SLOTS.get(i));
            if (it != null && !it.getType().isAir()) {
                arr[i] = it.clone();
            }
        }
        return arr;
    }

    public void loadFromSerializedArray(ItemStack[] arr) {
        equipped.clear();
        if (arr == null) return;
        for (int i = 0; i < Math.min(SLOTS.size(), arr.length); i++) {
            ItemStack it = arr[i];
            if (it != null && !it.getType().isAir()) {
                ItemStack copy = it.clone();
                copy.setAmount(1);
                equipped.put(SLOTS.get(i), copy);
            }
        }
    }

    public boolean isPrimaryWeddingRingUuid(String garmentUuid) {
        return garmentUuid != null && !garmentUuid.isBlank()
                && garmentUuid.equals(primaryWeddingRingUuid);
    }

    public String serializeVisibleCsv() {
        return String.join(",", visible3dSlots.stream().map(Enum::name).toList());
    }

    public void loadVisibleCsv(String csv, int maxVisible) {
        if (csv == null) return;
        visible3dSlots.clear();
        int cap = Math.clamp(maxVisible, 1, 4);
        for (String token : csv.split(",")) {
            if (visible3dSlots.size() >= cap) break;
            Garment g = Garment.fromId(token.trim());
            if (g != null && g.supports3dRider) {
                visible3dSlots.add(g);
            }
        }
    }
}
