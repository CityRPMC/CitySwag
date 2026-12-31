package com.cityswag.mannequin;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.util.EulerAngle;

import java.util.Locale;
import java.util.UUID;

/**
 * Registered non-ticking Storefront Mannequin backed by an ArmorStand UUID.
 * Physical CitySwag garments live directly on the ArmorStand's equipment slots (zero item duplication).
 */
@Getter
@AllArgsConstructor
public final class Mannequin {

    @Getter
    public enum PosePreset {
        CLASSIC("Classic Stand",
                deg(0, 0, 0), deg(-10, 0, -10), deg(-15, 0, 10), deg(-1, 0, -1), deg(1, 0, 1)),
        HANDS_ON_HIPS("Hands on Hips",
                deg(-4, 8, 0), deg(-35, -20, 28), deg(-35, 20, -28), deg(-4, 0, -4), deg(4, 0, 4)),
        RUNWAY_STRIDE("Runway Stride",
                deg(0, -6, 0), deg(22, 0, 8), deg(-24, 0, -8), deg(-22, 0, -2), deg(22, 0, 2)),
        ARMS_CROSSED("Crossed Arms",
                deg(3, 0, 0), deg(-48, -36, 12), deg(-48, 36, -12), deg(0, 0, -3), deg(0, 0, 3));

        private final String title;
        private final EulerAngle head;
        private final EulerAngle rightArm;
        private final EulerAngle leftArm;
        private final EulerAngle rightLeg;
        private final EulerAngle leftLeg;

        PosePreset(String title, EulerAngle head, EulerAngle rightArm, EulerAngle leftArm,
                   EulerAngle rightLeg, EulerAngle leftLeg) {
            this.title = title;
            this.head = head;
            this.rightArm = rightArm;
            this.leftArm = leftArm;
            this.rightLeg = rightLeg;
            this.leftLeg = leftLeg;
        }

        public String title() {
            return title;
        }

        public PosePreset next() {
            PosePreset[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static PosePreset fromId(String raw) {
            if (raw == null) return CLASSIC;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return CLASSIC;
            }
        }

        private static EulerAngle deg(double x, double y, double z) {
            return new EulerAngle(Math.toRadians(x), Math.toRadians(y), Math.toRadians(z));
        }
    }

    public record ChunkKey(String world, int chunkX, int chunkZ) {}

    private final UUID entityUuid;
    private final String worldName;
    private final int chunkX;
    private final int chunkZ;
    private final double x;
    private final double y;
    private final double z;
    private final UUID ownerUuid;
    private final String ownerName;
    private final long corpId;
    private final String brandName;
    @Setter
    private String title;
    @Setter
    private PosePreset pose;
    private final long createdAt;

    public boolean isCorporate() {
        return corpId > 0;
    }

    public ChunkKey chunkKey() {
        return new ChunkKey(worldName, chunkX, chunkZ);
    }
}
