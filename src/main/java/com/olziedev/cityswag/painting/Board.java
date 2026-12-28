package com.olziedev.cityswag.painting;

import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;

import java.awt.Point;

/** The flat surface made by the canvas and the palette beside it, and where on it a player is aiming. */
public class Board {

    public static final int WIDTH = 256;
    public static final int HEIGHT = 128;

    /** Maps in invisible frames are drawn this far in front of the wall. */
    private static final double DEPTH = 1.0 / 128;

    private final Vector corner;
    private final Vector right;
    private final Vector facing;

    /** @param block minimum corner of the canvas block; facing points from the board to the player. */
    public Board(Vector block, BlockFace facing) {
        this.facing = facing.getDirection();
        this.right = rightOf(facing);
        this.corner = block.clone().add(new Vector(0.5, 1, 0.5))
                .subtract(right.clone().multiply(0.5))
                .subtract(this.facing.clone().multiply(0.5 - DEPTH));
    }

    /** The direction to the viewer's right when looking at the board. */
    public static Vector rightOf(BlockFace facing) {
        return new Vector(facing.getModZ(), 0, -facing.getModX());
    }

    /** The pixel under the crosshair, or null when the player looks past the board. */
    public Point hit(Vector eye, Vector direction) {
        double towards = direction.dot(facing);
        double distance = eye.clone().subtract(corner).dot(facing);
        if (towards >= -1e-6 || distance <= 0) return null;

        Vector offset = eye.clone().add(direction.clone().multiply(distance / -towards)).subtract(corner);
        int x = (int) Math.floor(offset.dot(right) * 128);
        int y = (int) Math.floor(-offset.getY() * 128);
        return x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT ? null : new Point(x, y);
    }
}
