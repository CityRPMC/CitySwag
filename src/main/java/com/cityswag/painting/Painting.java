package com.cityswag.painting;

import com.cityswag.designs.Garment;
import com.cityswag.designs.Preset;
import lombok.Getter;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.*;

/**
 * A piece of clothing being painted on its 64x32 equipment texture.
 * Stores full 32-bit ARGB so custom #HEX colors export at true 24-bit fidelity to Nexo PNGs.
 */
public class Painting {

    public static final int BLANK = 0xFFFFFFFF;
    public static final int CLEAR = 0x00000000;
    public static final int DEFAULT_LEATHER_RGB = 0xA06540;

    public static final int WIDTH = 64;
    public static final int HEIGHT = 32;
    private static final int MAX_UNDO = 50;

    @Getter
    private final Garment garment;
    private final Deque<int[]> undo = new ArrayDeque<>();
    private final Deque<int[]> redo = new ArrayDeque<>();
    private int[] pixels = new int[WIDTH * HEIGHT];

    public Painting(Garment garment) {
        this(Preset.defaultFor(garment));
    }

    public Painting(Preset preset) {
        this.garment = preset.garment();
        this.pixels = preset.createPixels();
    }

    public Painting(Garment garment, int[] initialPixels) {
        this.garment = garment;
        System.arraycopy(initialPixels, 0, this.pixels, 0, Math.min(initialPixels.length, this.pixels.length));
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

    public int[] rawPixels() {
        return pixels;
    }

    public int getRaw(int u, int v) {
        if (u < 0 || u >= WIDTH || v < 0 || v >= HEIGHT) return CLEAR;
        return pixels[v * WIDTH + u];
    }

    public int get(Garment.Spot spot) {
        return pixels[index(spot.panel(), spot.tx(), spot.ty())];
    }

    private static int index(Garment.Panel panel, int tx, int ty) {
        return (panel.v() + ty) * WIDTH + panel.u() + tx;
    }

    public void checkpoint() {
        undo.push(pixels.clone());
        if (undo.size() > MAX_UNDO) undo.removeLast();
        redo.clear();
    }

    public boolean undo() {
        return swap(undo, redo);
    }

    public boolean redo() {
        return swap(redo, undo);
    }

    private boolean swap(Deque<int[]> from, Deque<int[]> to) {
        if (from.isEmpty()) return false;
        to.push(pixels);
        pixels = from.pop();
        return true;
    }

    public int[] snapshot() {
        return pixels.clone();
    }

    public void restore(int[] snapshot) {
        pixels = snapshot.clone();
    }

    public void clearAll() {
        Arrays.fill(pixels, CLEAR);
    }

    /** Interpolates a continuous stroke across 128x128 local canvas coordinates (0..127, 0..127). */
    public void line(Point from, Point to, int size, int color, boolean mirror) {
        int steps = Math.max(1, Math.max(Math.abs(to.x - from.x), Math.abs(to.y - from.y)));
        for (int i = 0; i <= steps; i++) {
            int cx = from.x + Math.round((to.x - from.x) * (float) i / steps);
            int cy = from.y + Math.round((to.y - from.y) * (float) i / steps);
            Garment.Spot spot = garment.spotAt(cx, cy);
            if (spot != null) {
                dabTexel(spot.panel(), spot.tx(), spot.ty(), size, color, mirror);
            }
        }
    }

    /** Draws a crisp Bresenham line between two texels inside the same UV panel. */
    public void drawPanelLine(Garment.Panel panel, int x0, int y0, int x1, int y1, int size, int color, boolean mirror) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy, cx = x0, cy = y0;
        while (true) {
            dabTexel(panel, cx, cy, size, color, mirror);
            if (cx == x1 && cy == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; cx += sx; }
            if (e2 <= dx) { err += dx; cy += sy; }
        }
    }

    /** Draws a rectangle outline between two texels inside the same UV panel. */
    public void drawPanelRect(Garment.Panel panel, int x0, int y0, int x1, int y1, int size, int color, boolean mirror) {
        int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
        for (int x = minX; x <= maxX; x++) {
            dabTexel(panel, x, minY, size, color, mirror);
            dabTexel(panel, x, maxY, size, color, mirror);
        }
        for (int y = minY; y <= maxY; y++) {
            dabTexel(panel, minX, y, size, color, mirror);
            dabTexel(panel, maxX, y, size, color, mirror);
        }
    }

    public void dabTexel(Garment.Panel p, int tx, int ty, int size, int color, boolean mirror) {
        applyBox(p, tx, ty, size, color);
        if (mirror && p.mirrorable()) {
            applyBox(p, p.w() - 1 - tx, ty, size, color);
        }
    }

    private void applyBox(Garment.Panel p, int tx, int ty, int size, int color) {
        int left = tx - (size - 1) / 2;
        int top = ty - (size - 1) / 2;
        for (int py = Math.max(0, top); py < Math.min(p.h(), top + size); py++) {
            for (int px = Math.max(0, left); px < Math.min(p.w(), left + size); px++) {
                pixels[index(p, px, py)] = color;
            }
        }
    }

    /** Flood-fills connected pixels of matching color inside one UV panel (and mirrored twin if enabled). */
    public void fill(Garment.Spot start, int color, boolean mirror) {
        floodPanel(start.panel(), start.tx(), start.ty(), color);
        if (mirror && start.panel().mirrorable()) {
            floodPanel(start.panel(), start.panel().w() - 1 - start.tx(), start.ty(), color);
        }
    }

    private void floodPanel(Garment.Panel p, int startX, int startY, int color) {
        if (startX < 0 || startY < 0 || startX >= p.w() || startY >= p.h()) return;
        int old = pixels[index(p, startX, startY)];
        if (old == color) return;

        Deque<Point> queue = new ArrayDeque<>();
        queue.add(new Point(startX, startY));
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

    /** Computes the most frequent opaque 24-bit RGB color across painted panels for leather item icon tinting. */
    public int dominantRgb() {
        Map<Integer, Integer> counts = new HashMap<>();
        int bestRgb = DEFAULT_LEATHER_RGB;
        int bestCount = 0;
        for (Garment.Panel p : garment.panels) {
            for (int ty = 0; ty < p.h(); ty++) {
                for (int tx = 0; tx < p.w(); tx++) {
                    int argb = pixels[index(p, tx, ty)];
                    if ((argb >>> 24) < 128) continue;
                    int rgb = argb & 0xFFFFFF;
                    int c = counts.merge(rgb, 1, Integer::sum);
                    if (c > bestCount) {
                        bestCount = c;
                        bestRgb = rgb;
                    }
                }
            }
        }
        return bestRgb;
    }

    /** Fraction (0.0 .. 1.0) of texels across this garment's wearable UV panels that are painted opaque. */
    public double uvCoverage() {
        int total = 0;
        int painted = 0;
        for (Garment.Panel p : garment.panels) {
            total += p.w() * p.h();
            for (int ty = 0; ty < p.h(); ty++) {
                for (int tx = 0; tx < p.w(); tx++) {
                    if ((pixels[index(p, tx, ty)] >>> 24) >= 128) painted++;
                }
            }
        }
        return total == 0 ? 0.0 : (double) painted / total;
    }
}
