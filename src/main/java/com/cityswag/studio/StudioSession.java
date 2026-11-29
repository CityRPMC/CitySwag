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
 * Holds live state for a designer's active ArtMap-style easel session.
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
    private int activeColorRgb = 0xEF4444; // Street Red default
    private boolean mirrorEnabled = false;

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

    public EaselRenderer getRenderer() {
        return renderer;
    }

    public MannequinPreview getMannequinPreview() {
        return mannequinPreview;
    }

    public DrawTool getActiveTool() {
        return activeTool;
    }

    public void setActiveTool(DrawTool tool) {
        this.activeTool = tool;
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

    public void pushUndoSnapshot() {
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        while (undoStack.size() > maxUndo) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) return false;
        redoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(undoStack.pop());
        refreshVisuals(true);
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) return false;
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(redoStack.pop());
        refreshVisuals(true);
        return true;
    }

    public void refreshVisuals(boolean updateMannequin) {
        renderer.markDirty();
        if (updateMannequin && mannequinPreview != null) {
            mannequinPreview.update(design);
        }
    }

    /**
     * Raycasts from the player's eye line onto the easel ItemFrame's 1x1 plane
     * and returns the exact 128x128 MapCanvas coordinate, or null if missed.
     */
    public int[] raycastCanvas(Player player) {
        if (!easelFrame.isValid()) return null;
        BlockFace facing = easelFrame.getFacing();
        Vector normal = new Vector(facing.getModX(), facing.getModY(), facing.getModZ());
        if (normal.lengthSquared() == 0) return null;

        Location frameLoc = easelFrame.getLocation();
        // Plane sits slightly in front of the wall face
        Vector planePoint = frameLoc.toVector();
        Vector eye = player.getEyeLocation().toVector();
        Vector dir = player.getEyeLocation().getDirection().normalize();

        double denom = dir.dot(normal);
        if (Math.abs(denom) < 1e-5) return null;

        double t = planePoint.clone().subtract(eye).dot(normal) / denom;
        if (t < 0 || t > 6.5) return null;

        Vector hit = eye.clone().add(dir.multiply(t));
        Vector rel = hit.subtract(planePoint);

        // Local horizontal right axis when looking AT the frame (opposite of facing)
        double u;
        switch (facing) {
            case NORTH -> u = 0.5 - rel.getX();
            case SOUTH -> u = 0.5 + rel.getX();
            case EAST -> u = 0.5 - rel.getZ();
            case WEST -> u = 0.5 + rel.getZ();
            default -> {
                return null;
            }
        }
        double v = 0.5 - rel.getY();

        if (u < 0.0 || u > 1.0 || v < 0.0 || v > 1.0) {
            return null;
        }
        int mx = Math.min(127, Math.max(0, (int) (u * 128.0)));
        int my = Math.min(127, Math.max(0, (int) (v * 128.0)));
        return new int[]{mx, my};
    }

    /**
     * Applies the active tool at the given 128x128 canvas pixel.
     * Returns true if pixels were modified (or color picked).
     */
    public boolean applyToolAtCanvas(int mx, int my, boolean forceEyedropper) {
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

        pushUndoSnapshot();
        int paintArgb = (tool == DrawTool.ERASER) ? 0x00000000 : (0xFF000000 | activeColorRgb);

        switch (tool) {
            case BRUSH_1, ERASER -> {
                paintPixel(region, ux, uy, paintArgb);
            }
            case BRUSH_2 -> {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dx = 0; dx <= 1; dx++) {
                        int tx = ux + dx;
                        int ty = uy + dy;
                        if (tx >= region.uvX() && tx < region.uvX() + region.uvWidth()
                                && ty >= region.uvY() && ty < region.uvY() + region.uvHeight()) {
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
            int x = cur[0];
            int y = cur[1];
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
