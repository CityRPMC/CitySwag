package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DrawTool;
import com.cityswag.model.UvRegion;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.map.MapView;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.UUID;

/**
 * Live state for a player's active easel drawing session.
 * Supports 1px/2px brushes, flood fill, 2-click line, outline/filled rectangles,
 * eyedropper, eraser, horizontal mirror symmetry, and Q-key undo/redo.
 */
public class StudioSession {
    private final UUID designerUuid;
    private final ClothingDesign design;
    private final ItemFrame easelFrame;
    private final MapView mapView;
    private final EaselRenderer renderer;
    private final MannequinPreview mannequinPreview;
    private final int maxUndo;

    private final Deque<int[]> undoStack = new ArrayDeque<>();
    private final Deque<int[]> redoStack = new ArrayDeque<>();

    private DrawTool activeTool = DrawTool.BRUSH_1;
    private int activeColorRgb = 0xEF4444;
    private boolean mirrorEnabled = false;

    // Anchor point for 2-click shape tools (LINE, RECT, FILLED_RECT)
    private UvRegion anchorRegion;
    private int[] shapeAnchorUv;

    public StudioSession(
            UUID designerUuid,
            ClothingDesign design,
            ItemFrame easelFrame,
            MapView mapView,
            MannequinPreview mannequinPreview,
            int maxUndo
    ) {
        this.designerUuid = designerUuid;
        this.design = design;
        this.easelFrame = easelFrame;
        this.mapView = mapView;
        this.mannequinPreview = mannequinPreview;
        this.maxUndo = Math.max(5, maxUndo);
        this.renderer = new EaselRenderer(this);
        this.mapView.getRenderers().forEach(this.mapView::removeRenderer);
        this.mapView.addRenderer(this.renderer);
    }

    public UUID getDesignerUuid() {
        return designerUuid;
    }

    public ClothingDesign getDesign() {
        return design;
    }

    public ItemFrame getEaselFrame() {
        return easelFrame;
    }

    public MapView getMapView() {
        return mapView;
    }

    public MannequinPreview getMannequinPreview() {
        return mannequinPreview;
    }

    public DrawTool getActiveTool() {
        return activeTool;
    }

    public void setActiveTool(DrawTool tool) {
        this.activeTool = tool;
        clearShapeAnchor();
        refreshVisuals(false);
    }

    public int getActiveColorRgb() {
        return activeColorRgb;
    }

    public void setActiveColorRgb(int rgb) {
        this.activeColorRgb = rgb & 0xFFFFFF;
        refreshVisuals(false);
    }

    public boolean isMirrorEnabled() {
        return mirrorEnabled;
    }

    public void toggleMirror() {
        this.mirrorEnabled = !this.mirrorEnabled;
        refreshVisuals(false);
    }

    public int[] getShapeAnchorUv() {
        return shapeAnchorUv;
    }

    public void clearShapeAnchor() {
        this.anchorRegion = null;
        this.shapeAnchorUv = null;
    }

    public void pushUndoSnapshot() {
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        while (undoStack.size() > maxUndo) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean undo() {
        clearShapeAnchor();
        if (undoStack.isEmpty()) return false;
        redoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(undoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        refreshVisuals(true);
        return true;
    }

    public boolean redo() {
        clearShapeAnchor();
        if (redoStack.isEmpty()) return false;
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(redoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        refreshVisuals(true);
        return true;
    }

    public void refreshVisuals(boolean updateMannequin) {
        renderer.markDirty();
        if (updateMannequin && mannequinPreview != null) {
            mannequinPreview.update(design);
        }
    }

    public int[] raycastCanvas(Player player) {
        if (!easelFrame.isValid()) return null;
        BlockFace facing = easelFrame.getFacing();
        Vector normal = new Vector(facing.getModX(), facing.getModY(), facing.getModZ());
        if (normal.lengthSquared() == 0) return null;

        Location frameLoc = easelFrame.getLocation();
        Vector planePoint = frameLoc.toVector();
        Vector eye = player.getEyeLocation().toVector();
        Vector dir = player.getEyeLocation().getDirection().normalize();

        double denom = dir.dot(normal);
        if (Math.abs(denom) < 1e-5) return null;

        double t = planePoint.clone().subtract(eye).dot(normal) / denom;
        if (t < 0 || t > 6.5) return null;

        Vector rel = eye.clone().add(dir.multiply(t)).subtract(planePoint);

        double u = switch (facing) {
            case NORTH -> 0.5 - rel.getX();
            case SOUTH -> 0.5 + rel.getX();
            case EAST -> 0.5 - rel.getZ();
            case WEST -> 0.5 + rel.getZ();
            default -> -1.0;
        };
        double v = 0.5 - rel.getY();

        if (u < 0.0 || u > 1.0 || v < 0.0 || v > 1.0) return null;
        int mx = Math.min(127, Math.max(0, (int) (u * 128.0)));
        int my = Math.min(127, Math.max(0, (int) (v * 128.0)));
        return new int[]{mx, my};
    }

    /**
     * Applies the active tool. Returns true if canvas changed (or anchor/eyedropper updated).
     */
    public boolean applyToolAtCanvas(int mx, int my, boolean forceEyedropper) {
        if (design.isLocked()) return false;
        UvRegion region = design.getSlot().findRegionAtCanvas(mx, my);
        if (region == null) return false;

        int[] uv = region.canvasToUv(mx, my);
        if (uv == null) return false;
        int ux = uv[0];
        int uy = uv[1];

        DrawTool tool = forceEyedropper ? DrawTool.EYEDROPPER : activeTool;

        if (tool == DrawTool.EYEDROPPER) {
            int sampled = design.getPixel(ux, uy);
            if (((sampled >>> 24) & 0xFF) >= 128) {
                setActiveColorRgb(sampled & 0xFFFFFF);
                return true;
            }
            return false;
        }

        // Two-click shape tools: first click sets anchor within the region
        if (tool == DrawTool.LINE || tool == DrawTool.RECT || tool == DrawTool.FILLED_RECT) {
            if (shapeAnchorUv == null || anchorRegion != region) {
                anchorRegion = region;
                shapeAnchorUv = new int[]{ux, uy};
                refreshVisuals(false);
                return true;
            }
            int x0 = shapeAnchorUv[0];
            int y0 = shapeAnchorUv[1];
            clearShapeAnchor();

            pushUndoSnapshot();
            int paintArgb = 0xFF000000 | activeColorRgb;
            if (tool == DrawTool.LINE) {
                drawLine(region, x0, y0, ux, uy, paintArgb);
            } else {
                drawRect(region, x0, y0, ux, uy, paintArgb, tool == DrawTool.FILLED_RECT);
            }
            design.setPrimaryColorRgb(design.computeDominantRgb());
            refreshVisuals(true);
            return true;
        }

        pushUndoSnapshot();
        int paintArgb = (tool == DrawTool.ERASER) ? 0x00000000 : (0xFF000000 | activeColorRgb);

        switch (tool) {
            case BRUSH_1, ERASER -> paintPixel(region, ux, uy, paintArgb);
            case BRUSH_2 -> {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dx = 0; dx <= 1; dx++) {
                        int tx = ux + dx;
                        int ty = uy + dy;
                        if (inRegion(region, tx, ty)) {
                            paintPixel(region, tx, ty, paintArgb);
                        }
                    }
                }
            }
            case FILL -> {
                floodFill(region, ux, uy, paintArgb);
                if (mirrorEnabled && region.mirrorable()) {
                    floodFill(region, region.mirrorUvX(ux), uy, paintArgb);
                }
            }
            default -> {}
        }

        design.setPrimaryColorRgb(design.computeDominantRgb());
        refreshVisuals(true);
        return true;
    }

    private void drawLine(UvRegion region, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int cx = x0, cy = y0;

        while (true) {
            if (inRegion(region, cx, cy)) {
                paintPixel(region, cx, cy, argb);
            }
            if (cx == x1 && cy == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                cx += sx;
            }
            if (e2 <= dx) {
                err += dx;
                cy += sy;
            }
        }
    }

    private void drawRect(UvRegion region, int x0, int y0, int x1, int y1, int argb, boolean filled) {
        int minX = Math.min(x0, x1);
        int maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1);
        int maxY = Math.max(y0, y1);

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                boolean border = (x == minX || x == maxX || y == minY || y == maxY);
                if ((filled || border) && inRegion(region, x, y)) {
                    paintPixel(region, x, y, argb);
                }
            }
        }
    }

    private boolean inRegion(UvRegion region, int ux, int uy) {
        return ux >= region.uvX() && ux < region.uvX() + region.uvWidth()
                && uy >= region.uvY() && uy < region.uvY() + region.uvHeight();
    }

    private void paintPixel(UvRegion region, int ux, int uy, int argb) {
        design.setPixel(ux, uy, argb);
        if (mirrorEnabled && region.mirrorable()) {
            design.setPixel(region.mirrorUvX(ux), uy, argb);
        }
    }

    private void floodFill(UvRegion region, int startX, int startY, int replacementArgb) {
        int target = design.getPixel(startX, startY);
        if (target == replacementArgb) return;

        int minX = region.uvX();
        int maxX = region.uvX() + region.uvWidth() - 1;
        int minY = region.uvY();
        int maxY = region.uvY() + region.uvHeight() - 1;

        Deque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{startX, startY});
        boolean[][] visited = new boolean[region.uvWidth()][region.uvHeight()];

        while (!queue.isEmpty()) {
            int[] cur = queue.poll();
            int x = cur[0], y = cur[1];
            if (x < minX || x > maxX || y < minY || y > maxY) continue;
            if (visited[x - minX][y - minY]) continue;
            if (design.getPixel(x, y) != target) continue;

            visited[x - minX][y - minY] = true;
            design.setPixel(x, y, replacementArgb);

            queue.add(new int[]{x + 1, y});
            queue.add(new int[]{x - 1, y});
            queue.add(new int[]{x, y + 1});
            queue.add(new int[]{x, y - 1});
        }
    }

    public void cleanup() {
        if (mannequinPreview != null) {
            mannequinPreview.destroy();
        }
    }
}
