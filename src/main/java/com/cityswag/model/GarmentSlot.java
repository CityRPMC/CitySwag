package com.cityswag.model;

import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;

import java.util.List;

/**
 * Supported wearable clothing slots, with exact vanilla 64x32 armor UV mappings
 * and zoomed-in 128x128 easel canvas layouts.
 */
public enum GarmentSlot {
    HELMET(
            "helmet",
            "Headwear",
            Material.LEATHER_HELMET,
            EquipmentSlot.HEAD,
            "humanoid",
            List.of(
                    // Scale 4: 8x8 -> 32x32 on canvas
                    new UvRegion("FRONT", 8, 8, 8, 8, 12, 12, 4, true),
                    new UvRegion("BACK", 24, 8, 8, 8, 52, 12, 4, true),
                    new UvRegion("TOP", 8, 0, 8, 8, 92, 12, 4, true),
                    new UvRegion("RIGHT", 0, 8, 8, 8, 12, 56, 4, false),
                    new UvRegion("LEFT", 16, 8, 8, 8, 52, 56, 4, false),
                    new UvRegion("UNDER", 16, 0, 8, 8, 92, 56, 4, true)
            )
    ),
    CHESTPLATE(
            "chestplate",
            "Top / Jacket",
            Material.LEATHER_CHESTPLATE,
            EquipmentSlot.CHEST,
            "humanoid",
            List.of(
                    // Torso Front & Back (8x12 @ scale 4 -> 32x48)
                    new UvRegion("FRONT", 20, 20, 8, 12, 6, 10, 4, true),
                    new UvRegion("BACK", 32, 20, 8, 12, 44, 10, 4, true),
                    // Torso Sides (4x12 @ scale 4 -> 16x48)
                    new UvRegion("R-SIDE", 16, 20, 4, 12, 82, 10, 4, false),
                    new UvRegion("L-SIDE", 28, 20, 4, 12, 104, 10, 4, false),
                    // Sleeve Faces (4x12 @ scale 3 -> 12x36)
                    new UvRegion("SLV-F", 44, 20, 4, 12, 6, 70, 3, true),
                    new UvRegion("SLV-B", 52, 20, 4, 12, 24, 70, 3, true),
                    new UvRegion("SLV-O", 40, 20, 4, 12, 42, 70, 3, false),
                    new UvRegion("SLV-I", 48, 20, 4, 12, 60, 70, 3, false),
                    // Shoulders & Torso Top (scale 3)
                    new UvRegion("SHLDR", 44, 16, 4, 4, 80, 70, 3, true),
                    new UvRegion("NECK", 20, 16, 8, 4, 98, 70, 3, true)
            )
    ),
    LEGGINGS(
            "leggings",
            "Bottoms / Pants",
            Material.LEATHER_LEGGINGS,
            EquipmentSlot.LEGS,
            "humanoid_leggings",
            List.of(
                    // Waistband Front & Back (8x5 lower torso @ scale 4 -> 32x20)
                    new UvRegion("WAIST-F", 20, 27, 8, 5, 10, 10, 4, true),
                    new UvRegion("WAIST-B", 32, 27, 8, 5, 50, 10, 4, true),
                    new UvRegion("WAIST-S", 16, 27, 4, 5, 92, 10, 4, false),
                    // Leg Panels (4x12 @ scale 4 -> 16x48)
                    new UvRegion("LEG-F", 4, 20, 4, 12, 10, 46, 4, true),
                    new UvRegion("LEG-B", 12, 20, 4, 12, 34, 46, 4, true),
                    new UvRegion("LEG-O", 0, 20, 4, 12, 58, 46, 4, false),
                    new UvRegion("LEG-I", 8, 20, 4, 12, 82, 46, 4, false),
                    new UvRegion("LEG-T", 4, 16, 4, 4, 106, 46, 4, true)
            )
    ),
    BOOTS(
            "boots",
            "Footwear",
            Material.LEATHER_BOOTS,
            EquipmentSlot.FEET,
            "humanoid",
            List.of(
                    // Lower leg / shoe (4x7 from y=25..31 @ scale 5 -> 20x35)
                    new UvRegion("FRONT", 4, 25, 4, 7, 10, 14, 5, true),
                    new UvRegion("BACK", 12, 25, 4, 7, 38, 14, 5, true),
                    new UvRegion("OUTER", 0, 25, 4, 7, 66, 14, 5, false),
                    new UvRegion("INNER", 8, 25, 4, 7, 94, 14, 5, false),
                    // Sole (4x4 @ scale 5 -> 20x20)
                    new UvRegion("SOLE", 8, 16, 4, 4, 52, 66, 5, true)
            )
    );

    private final String id;
    private final String displayName;
    private final Material leatherMaterial;
    private final EquipmentSlot equipmentSlot;
    private final String equipmentLayer;
    private final List<UvRegion> regions;

    GarmentSlot(
            String id,
            String displayName,
            Material leatherMaterial,
            EquipmentSlot equipmentSlot,
            String equipmentLayer,
            List<UvRegion> regions
    ) {
        this.id = id;
        this.displayName = displayName;
        this.leatherMaterial = leatherMaterial;
        this.equipmentSlot = equipmentSlot;
        this.equipmentLayer = equipmentLayer;
        this.regions = regions;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Material getLeatherMaterial() {
        return leatherMaterial;
    }

    public EquipmentSlot getEquipmentSlot() {
        return equipmentSlot;
    }

    /**
     * Minecraft 1.21.4+/26.3+ equipment layer key: "humanoid" or "humanoid_leggings".
     */
    public String getEquipmentLayer() {
        return equipmentLayer;
    }

    public List<UvRegion> getRegions() {
        return regions;
    }

    public UvRegion findRegionAtCanvas(int mx, int my) {
        for (UvRegion region : regions) {
            if (region.containsCanvasPoint(mx, my)) {
                return region;
            }
        }
        return null;
    }

    public static GarmentSlot fromId(String id) {
        for (GarmentSlot slot : values()) {
            if (slot.id.equalsIgnoreCase(id) || slot.name().equalsIgnoreCase(id)) {
                return slot;
            }
        }
        return CHESTPLATE;
    }
}
