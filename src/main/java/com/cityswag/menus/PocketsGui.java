package com.cityswag.menus;

import com.cityswag.utils.Text;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * Unified Worn Cargo Pockets InventoryHolder combining Shirt (up to 9 slots) and Pants (up to 9 slots),
 * mapped safely so border panes can never be taken or stacked onto, and 0% Frayed garments stay withdraw-only.
 */
@Getter
public final class PocketsGui implements InventoryHolder {

    public record SlotBinding(EquipmentSlot armorSlot, String garmentUuid, int pocketIndex, boolean frayed) {}

    private final UUID viewerUuid;
    private final String shirtUuid;
    private final int shirtCapacity;
    private final boolean shirtFrayed;
    private final String pantsUuid;
    private final int pantsCapacity;
    private final boolean pantsFrayed;

    private final Inventory inventory;
    private final Map<Integer, SlotBinding> slotBindings = new LinkedHashMap<>();

    public PocketsGui(
            Player viewer,
            String titleMini,
            String shirtUuid, String shirtName, int shirtCapacity, boolean shirtFrayed, ItemStack[] shirtItems,
            String pantsUuid, String pantsName, int pantsCapacity, boolean pantsFrayed, ItemStack[] pantsItems
    ) {
        this.viewerUuid = viewer.getUniqueId();
        this.shirtUuid = shirtUuid;
        this.shirtCapacity = shirtCapacity;
        this.shirtFrayed = shirtFrayed;
        this.pantsUuid = pantsUuid;
        this.pantsCapacity = pantsCapacity;
        this.pantsFrayed = pantsFrayed;

        boolean hasShirt = shirtUuid != null && shirtCapacity > 0;
        boolean hasPants = pantsUuid != null && pantsCapacity > 0;

        // Compact 3 rows if only one pocketed piece is worn, 4 rows if both Shirt + Pants have Cargo Pockets
        int rows = (hasShirt && hasPants) ? 4 : 3;
        this.inventory = Bukkit.createInventory(this, rows * 9, Text.mini(titleMini));

        ItemStack border = SwagGui.item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, border);
        }

        int currentRow = 1;
        if (hasShirt) {
            populateGarmentRow(currentRow, EquipmentSlot.CHEST, Material.LEATHER_CHESTPLATE,
                    shirtUuid, shirtName, shirtCapacity, shirtFrayed, shirtItems);
            currentRow++;
        }
        if (hasPants) {
            populateGarmentRow(currentRow, EquipmentSlot.LEGS, Material.LEATHER_LEGGINGS,
                    pantsUuid, pantsName, pantsCapacity, pantsFrayed, pantsItems);
        }

        // Top-left header badge on slot 0 or bottom-right Close badge
        int closeSlot = rows * 9 - 1;
        inventory.setItem(closeSlot, SwagGui.item(Material.BARRIER, "<red>Save & Close"));
    }

    private void populateGarmentRow(
            int row,
            EquipmentSlot eqSlot,
            Material badgeMat,
            String gUuid,
            String gName,
            int cap,
            boolean frayed,
            ItemStack[] items
    ) {
        int labelSlot = (row - 1) * 9; // Above the row on row 0 if row == 1, or let's put badge on top border!
        //Wait: 9 pocket slots fit across columns 0..8 of `row`! Put the garment label badge right above it on row 0 (col 0 for Shirt, col 4 for Pants)!
        int headerCol = (eqSlot == EquipmentSlot.CHEST) ? 1 : 5;
        inventory.setItem(headerCol, SwagGui.item(
                badgeMat,
                "<gold><bold>" + Text.escape(gName) + " <gray>(" + cap + " slots)",
                frayed
                        ? "<red>0% Frayed — Withdraw-only until Steam Repaired"
                        : "<green>Active Cargo Pockets"
        ));

        int rowStart = row * 9;
        // Center the unlocked pocket slots across the 9 columns
        int startCol = (9 - cap) / 2;
        for (int idx = 0; idx < cap; idx++) {
            int guiSlot = rowStart + startCol + idx;
            inventory.setItem(guiSlot, (items != null && idx < items.length) ? items[idx] : null);
            slotBindings.put(guiSlot, new SlotBinding(eqSlot, gUuid, idx, frayed));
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
