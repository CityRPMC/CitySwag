package com.cityswag.painting;

import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;

import java.awt.Point;

/**
 * The flat 3-map floating surface ([Preview Map] [Canvas Map] [Palette Map] = 384x128 pixels)
 * and exact ray-plane intersection for where the player's crosshair is aiming.
 */
public class Board {

    public static final int MAPS = 3;
    public static final int WIDTH = Sheets.SIZE * MAPS; // 384
    public static final int HEIGHT = Sheets.SIZE;        // 128

    /** Invisible ItemFrames render maps 1/128th of a block in front of the block's back face. */
    private static final double DEPTH = 1.0 / 128.0;

    private final Vector corner;
    private final Vector right;
    private final Vector facing;

    /**
     * @param leftBlock minimum corner of the left-most map block (Preview Map);
     *                  facing points from the board toward the viewer.
     */
    public Board(Vector leftBlock, BlockFace facing) {
        this.facing = facing.getDirection();
        this.right = rightOf(facing);
        this.corner = leftBlock.clone().add(new Vector(0.5, 1.0, 0.5))
                .subtract(right.clone().multiply(0.5))
                .subtract(this.facing.clone().multiply(0.5 - DEPTH));
    }

    /** Unit vector pointing to the viewer's right when looking at a board facing {@code facing}. */
    public static Vector rightOf(BlockFace facing) {
        return new Vector(facing.getModZ(), 0, -facing.getModX());
    }

    /** Returns the pixel (0..383, 0..127) under the crosshair, or null when looking outside the 3-map board. */
    public Point hit(Vector eye, Vector direction) {
        double towards = direction.dot(facing);
        double distance = eye.clone().subtract(corner).dot(facing);
        if (towards >= -1e-6 || distance <= 0) return null;

        Vector offset = eye.clone().add(direction.clone().multiply(distance / -towards)).subtract(corner);
        int x = (int) Math.floor(offset.dot(right) * Sheets.SIZE);
        int y = (int) Math.floor(-offset.getY() * Sheets.SIZE);
        return (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) ? null : new Point(x, y);
    }
}
