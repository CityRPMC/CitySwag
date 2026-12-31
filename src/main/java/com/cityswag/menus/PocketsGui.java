package com.cityswag.menus;

import com.cityswag.designs.Garment;
import com.cityswag.utils.Text;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Unified Worn Pockets & Wearable Bag InventoryHolder combining Shirt (up to 9 slots),
 * Pants (up to 9 slots), and Wearable Bag (6 / 9 / 18 slots across up to 2 rows),
 * mapped safely so border panes can never be taken or stacked onto, and 0% Frayed items stay withdraw-only.
 */
@Getter
public final class PocketsGui implements InventoryHolder {

    public record SlotBinding(Garment garmentSlot, String garmentUuid, int pocketIndex, boolean frayed) {}

    private final UUID viewerUuid;
    private final String shirtUuid;
    private final int shirtCapacity;
    private final boolean shirtFrayed;
    private final String pantsUuid;
    private final int pantsCapacity;
    private final boolean pantsFrayed;
    private final String bagUuid;
    private final int bagCapacity;
    private final boolean bagFrayed;

    private final Inventory inventory;
    private final Map<Integer, SlotBinding> slotBindings = new LinkedHashMap<>();

    public PocketsGui(
            Player viewer,
            String titleMini,
            String shirtUuid, String shirtName, int shirtCapacity, boolean shirtFrayed, ItemStack[] shirtItems,
            String pantsUuid, String pantsName, int pantsCapacity, boolean pantsFrayed, ItemStack[] pantsItems,
            String bagUuid, String bagName, int bagCapacity, boolean bagFrayed, ItemStack[] bagItems
    ) {
        this.viewerUuid = viewer.getUniqueId();
        this.shirtUuid = shirtUuid;
        this.shirtCapacity = shirtCapacity;
        this.shirtFrayed = shirtFrayed;
        this.pantsUuid = pantsUuid;
        this.pantsCapacity = pantsCapacity;
        this.pantsFrayed = pantsFrayed;
        this.bagUuid = bagUuid;
        this.bagCapacity = bagCapacity;
        this.bagFrayed = bagFrayed;

        boolean hasShirt = shirtUuid != null && shirtCapacity > 0;
        boolean hasPants = pantsUuid != null && pantsCapacity > 0;
        boolean hasBag = bagUuid != null && bagCapacity > 0;
        int bagRows = !hasBag ? 0 : (bagCapacity > 9 ? 2 : 1);

        int contentRows = (hasShirt ? 1 : 0) + (hasPants ? 1 : 0) + bagRows;
        int rows = Math.clamp(contentRows + 2, 3, 6);
        this.inventory = Bukkit.createInventory(this, rows * 9, Text.mini(titleMini));

        ItemStack border = SwagGui.item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, border);
        }

        int currentRow = 1;
        if (hasShirt) {
            placeHeaderBadge(1, Material.LEATHER_CHESTPLATE, shirtName, shirtCapacity, shirtFrayed);
            populatePocketRow(currentRow++, Garment.SHIRT, shirtUuid, 0, Math.min(9, shirtCapacity), shirtFrayed, shirtItems);
        }
        if (hasPants) {
            placeHeaderBadge(4, Material.LEATHER_LEGGINGS, pantsName, pantsCapacity, pantsFrayed);
            populatePocketRow(currentRow++, Garment.PANTS, pantsUuid, 0, Math.min(9, pantsCapacity), pantsFrayed, pantsItems);
        }
        if (hasBag) {
            placeHeaderBadge(7, Material.BUNDLE, bagName, bagCapacity, bagFrayed);
            int firstRowCount = Math.min(9, bagCapacity);
            populatePocketRow(currentRow++, Garment.BACK, bagUuid, 0, firstRowCount, bagFrayed, bagItems);
            if (bagCapacity > 9) {
                populatePocketRow(currentRow, Garment.BACK, bagUuid, 9, Math.min(9, bagCapacity - 9), bagFrayed, bagItems);
            }
        }

        int closeSlot = rows * 9 - 1;
        inventory.setItem(closeSlot, SwagGui.item(Material.BARRIER, "<red>Close"));
    }

    private void placeHeaderBadge(int col, Material mat, String name, int cap, boolean frayed) {
        inventory.setItem(col, SwagGui.item(
                mat,
                "<gold>" + Text.escape(name) + " <gray>(" + cap + " slots)",
                frayed
                        ? "<red>0% condition - take items out or repair at a Loom"
                        : "<gray>Store items in the open slots below"
        ));
    }

    private void populatePocketRow(
            int row,
            Garment slotType,
            String gUuid,
            int indexOffset,
            int rowCap,
            boolean frayed,
            ItemStack[] items
    ) {
        int rowStart = row * 9;
        int startCol = (9 - rowCap) / 2;
        for (int c = 0; c < rowCap; c++) {
            int pocketIdx = indexOffset + c;
            int guiSlot = rowStart + startCol + c;
            inventory.setItem(guiSlot, (items != null && pocketIdx < items.length) ? items[pocketIdx] : null);
            slotBindings.put(guiSlot, new SlotBinding(slotType, gUuid, pocketIdx, frayed));
        }
    }

    public boolean isPocketSlot(int rawSlot) {
        return slotBindings.containsKey(rawSlot);
    }

    public boolean isCloseButton(int rawSlot) {
        return rawSlot == inventory.getSize() - 1;
    }

    public boolean isFrayedSlot(int rawSlot) {
        SlotBinding b = slotBindings.get(rawSlot);
        return b != null && b.frayed();
    }

    public List<Integer> nonFrayedPocketSlots() {
        List<Integer> list = new ArrayList<>();
        for (Map.Entry<Integer, SlotBinding> e : slotBindings.entrySet()) {
            if (!e.getValue().frayed()) list.add(e.getKey());
        }
        return list;
    }

    public Set<String> openGarmentUuids() {
        Set<String> set = new HashSet<>();
        if (shirtUuid != null && shirtCapacity > 0) set.add(shirtUuid);
        if (pantsUuid != null && pantsCapacity > 0) set.add(pantsUuid);
        if (bagUuid != null && bagCapacity > 0) set.add(bagUuid);
        return set;
    }

    public ItemStack[] extractItemsFor(String targetUuid, int capacity) {
        ItemStack[] out = new ItemStack[capacity];
        for (Map.Entry<Integer, SlotBinding> e : slotBindings.entrySet()) {
            SlotBinding b = e.getValue();
            if (b.garmentUuid().equals(targetUuid) && b.pocketIndex() < capacity) {
                ItemStack it = inventory.getItem(e.getKey());
                out[b.pocketIndex()] = (it == null || it.getType().isAir()) ? null : it.clone();
            }
        }
        return out;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
