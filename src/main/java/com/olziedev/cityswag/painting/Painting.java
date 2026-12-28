package com.olziedev.cityswag.painting;

import com.olziedev.cityswag.designs.Garment;
import lombok.Getter;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/**
 * A piece of clothing being painted. Works on the pixels that end up on the player, so the canvas shows
 * exactly what will be worn. Points are positions on the 128x128 sheet.
 */
public class Painting {

    public static final int BLANK = 0xFFFFFFFF;
    public static final int CLEAR = 0;

    private static final int WIDTH = 64;
    private static final int HEIGHT = 32;
    private static final int MAX_UNDO = 50;

    @Getter
    private final Garment garment;
    private final Deque<int[]> undo = new ArrayDeque<>();
    private final Deque<int[]> redo = new ArrayDeque<>();
    private int[] pixels = new int[WIDTH * HEIGHT];

    public Painting(Garment garment) {
        this.garment = garment;
        this.blank();
    }

    public Painting(Garment garment, byte[] saved) {
        this.garment = garment;
        ByteBuffer.wrap(saved).asIntBuffer().get(pixels);
    }

    public byte[] toBytes() {
        ByteBuffer buffer = ByteBuffer.allocate(pixels.length * 4);
        buffer.asIntBuffer().put(pixels);
        return buffer.array();
    }

    public BufferedImage toTexture() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, WIDTH, HEIGHT, pixels, 0, WIDTH);
        return image;
    }

    public int get(Garment.Spot spot) {
        return pixels[index(spot.panel(), spot.tx(), spot.ty())];
    }

    private static int index(Garment.Panel panel, int tx, int ty) {
        return (panel.v() + ty) * WIDTH + panel.u() + tx;
    }

    /** Call before each change the player should be able to undo in one go. */
    public void checkpoint() {
        undo.push(pixels.clone());
        if (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    public void undo() {
        this.swap(undo, redo);
    }

    public void redo() {
        this.swap(redo, undo);
    }

    private void swap(Deque<int[]> from, Deque<int[]> to) {
        if (from.isEmpty()) return;
        to.push(pixels);
        pixels = from.pop();
    }

    public int[] snapshot() {
        return pixels.clone();
    }

    public void restore(int[] snapshot) {
        pixels = snapshot.clone();
    }

    public void blank() {
        for (Garment.Panel p : garment.panels) {
            for (int ty = 0; ty < p.h(); ty++) Arrays.fill(pixels, index(p, 0, ty), index(p, 0, ty) + p.w(), BLANK);
        }
    }

    /** Paints every clothing pixel between two points, so quick strokes have no gaps. */
    public void line(Point from, Point to, int size, int color) {
        int steps = Math.max(1, Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y)));
        for (int i = 0; i <= steps; i++) {
            this.dab(from.x + Math.round((to.x - from.x) * (float) i / steps),
                    from.y + Math.round((to.y - from.y) * (float) i / steps), size, color);
        }
    }

    private void dab(int x, int y, int size, int color) {
        Garment.Spot spot = garment.spotAt(x, y);
        if (spot == null) return;

        // A big brush stays inside the box it started in.
        Garment.Panel p = spot.panel();
        int left = spot.tx() - (size - 1) / 2, top = spot.ty() - (size - 1) / 2;
        for (int ty = Math.max(0, top); ty < Math.min(p.h(), top + size); ty++) {
            for (int tx = Math.max(0, left); tx < Math.min(p.w(), left + size); tx++) pixels[index(p, tx, ty)] = color;
        }
    }

    /** Recolors the connected area of one color, within one box. */
    public void fill(Garment.Spot start, int color) {
        int old = this.get(start);
        if (old == color) return;

        Garment.Panel p = start.panel();
        Deque<Point> queue = new ArrayDeque<>();
        queue.add(new Point(start.tx(), start.ty()));
        while (!queue.isEmpty()) {
            Point at = queue.poll();
            if (at.x < 0 || at.y < 0 || at.x >= p.w() || at.y >= p.h() || pixels[index(p, at.x, at.y)] != old) continue;
            pixels[index(p, at.x, at.y)] = color;
            queue.add(new Point(at.x + 1, at.y));
            queue.add(new Point(at.x - 1, at.y));
            queue.add(new Point(at.x, at.y + 1));
            queue.add(new Point(at.x, at.y - 1));
        }
    }
}
