package com.cityswag.designs;

import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;

import java.util.List;
import java.util.Locale;

/**
 * The four wearable clothing types: where each UV box sits on the 128x128 canvas map
 * and where it lands on the 64x32 Minecraft equipment texture.
 */
public enum Garment {
    HAT("humanoid", Material.LEATHER_HELMET, EquipmentSlot.HEAD,
            List.of(
                    new Panel("FRONT", 8, 8, 8, 8, 8, 8, 4, true),
                    new Panel("BACK", 24, 8, 8, 8, 48, 8, 4, true),
                    new Panel("TOP", 8, 0, 8, 8, 88, 8, 4, true),
                    new Panel("R", 0, 8, 8, 8, 8, 60, 4, false),
                    new Panel("L", 16, 8, 8, 8, 48, 60, 4, false)),
            List.of(), List.of()),
    SHIRT("humanoid", Material.LEATHER_CHESTPLATE, EquipmentSlot.CHEST,
            List.of(
                    new Panel("FRONT", 20, 20, 8, 12, 19, 8, 4, true),
                    new Panel("BACK", 32, 20, 8, 12, 19, 68, 4, true),
                    new Panel("ARM", 44, 20, 4, 12, 1, 8, 4, false),
                    new Panel("ARM", 52, 20, 4, 12, 53, 68, 4, false),
                    new Panel("R", 16, 20, 4, 12, 72, 8, 3, false),
                    new Panel("L", 28, 20, 4, 12, 86, 8, 3, false),
                    new Panel("OUT", 40, 20, 4, 12, 100, 8, 3, false),
                    new Panel("IN", 48, 20, 4, 12, 114, 8, 3, false),
                    new Panel("TOP", 44, 16, 4, 4, 72, 68, 3, false),
                    new Panel("NECK", 20, 16, 8, 4, 90, 68, 3, true)),
            List.of(new Copy(2, 53, 8), new Copy(3, 1, 68)),
            List.of(new Caption("SIDES", 72, 47), new Caption("ARM", 100, 47))),
    PANTS("humanoid_leggings", Material.LEATHER_LEGGINGS, EquipmentSlot.LEGS,
            List.of(
                    new Panel("FRONT", 20, 27, 8, 5, 8, 8, 4, true),
                    new Panel("BACK", 32, 27, 8, 5, 48, 8, 4, true),
                    new Panel("", 4, 20, 4, 12, 8, 30, 4, false),
                    new Panel("", 12, 20, 4, 12, 64, 30, 4, false),
                    new Panel("OUT", 0, 20, 4, 12, 92, 8, 3, false),
                    new Panel("IN", 8, 20, 4, 12, 108, 8, 3, false),
                    new Panel("R", 16, 27, 4, 5, 92, 60, 3, false),
                    new Panel("L", 28, 27, 4, 5, 108, 60, 3, false)),
            List.of(new Copy(2, 24, 30), new Copy(3, 48, 30)),
            List.of(new Caption("LEG", 92, 47), new Caption("WAIST", 92, 78))),
    BOOTS("humanoid", Material.LEATHER_BOOTS, EquipmentSlot.FEET,
            List.of(
                    new Panel("FRONT", 4, 25, 4, 7, 8, 10, 6, false),
                    new Panel("BACK", 12, 25, 4, 7, 94, 10, 6, false),
                    new Panel("OUT", 0, 25, 4, 7, 8, 66, 6, false),
                    new Panel("IN", 8, 25, 4, 7, 40, 66, 6, false),
                    new Panel("SOLE", 8, 16, 4, 4, 72, 66, 6, false)),
            List.of(new Copy(0, 34, 10), new Copy(1, 68, 10)),
            List.of());

    /** A box on the 128x128 canvas sheet (x, y, scale) and its 64x32 equipment UV (u, v, w, h). */
    public record Panel(String label, int u, int v, int w, int h, int x, int y, int scale, boolean mirrorable) {}

    /** Mirrored opposite arm or leg shown live on the canvas sheet. */
    public record Copy(int panel, int x, int y) {}

    /** One pixel of the clothing inside its panel, plus whether it came from a mirrored limb copy box. */
    public record Spot(Panel panel, int tx, int ty, boolean mirroredCopy) {
        public Spot(Panel panel, int tx, int ty) {
            this(panel, tx, ty, false);
        }

        public int u() {
            return panel.u() + tx;
        }

        public int v() {
            return panel.v() + ty;
        }

        public boolean sameTexel(Spot other) {
            return other != null && other.panel.equals(panel) && other.tx == tx && other.ty == ty;
        }
    }

    public record Caption(String text, int x, int y) {}

    public final String layer;
    public final Material leatherMaterial;
    public final EquipmentSlot equipmentSlot;
    public final List<Panel> panels;
    public final List<Copy> copies;
    public final List<Caption> captions;

    Garment(String layer, Material leatherMaterial, EquipmentSlot equipmentSlot,
            List<Panel> panels, List<Copy> copies, List<Caption> captions) {
        this.layer = layer;
        this.leatherMaterial = leatherMaterial;
        this.equipmentSlot = equipmentSlot;
        this.panels = panels;
        this.copies = copies;
        this.captions = captions;
    }

    /** Returns the clothing pixel drawn at (x, y) on the 128x128 canvas sheet, or null in margins. */
    public Spot spotAt(int x, int y) {
        for (Panel p : panels) {
            Spot spot = spot(p, p.x(), p.y(), x, y);
            if (spot != null) return spot;
        }
        for (Copy c : copies) {
            Panel p = panels.get(c.panel());
            Spot spot = spot(p, c.x(), c.y(), x, y);
            if (spot != null) return new Spot(p, p.w() - 1 - spot.tx(), spot.ty(), true);
        }
        return null;
    }

    private static Spot spot(Panel p, int left, int top, int x, int y) {
        if (x < left || y < top || x >= left + p.w() * p.scale() || y >= top + p.h() * p.scale()) return null;
        return new Spot(p, (x - left) / p.scale(), (y - top) / p.scale(), false);
    }

    public static Garment fromId(String raw) {
        if (raw == null) return null;
        for (Garment g : values()) {
            if (g.id().equalsIgnoreCase(raw) || g.name().equalsIgnoreCase(raw)) return g;
        }
        return null;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String title() {
        return name().charAt(0) + id().substring(1);
    }
}
