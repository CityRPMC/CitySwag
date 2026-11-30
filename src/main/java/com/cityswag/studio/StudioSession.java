package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DrawTool;
import com.cityswag.model.UvRegion;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.map.MapView;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.UUID;

/**
 * Live state for a seated ArtMap-style easel studio session:
 *  - Left upright canvas: UV painting board with live 20 TPS hover cursor & drag interpolation
 *  - Right upright canvas: seamless live Front+Back mannequin preview
 */
public class StudioSession {
    private static final long DRAG_CONTINUE_WINDOW_MS = 380L;

    private final UUID designerUuid;
    private final ClothingDesign design;
    private final ItemFrame easelFrame;
    private final ItemFrame previewFrame;
    private final MapView canvasMapView;
    private final MapView previewMapView;
    private final EaselRenderer canvasRenderer;
    private final MannequinMapRenderer previewRenderer;
    private final ArmorStand seatEntity;
    private final Location returnLocation;
    private final int maxUndo;

    private final Deque<int[]> undoStack = new ArrayDeque<>();
    private final Deque<int[]> redoStack = new ArrayDeque<>();

    private DrawTool activeTool = DrawTool.BRUSH_1;
    private int activeColorRgb = 0xEF4444;
    private boolean mirrorEnabled = false;

    // Live hover cursor state (updated at 20 TPS)
    private UvRegion hoverRegion;
    private int[] hoverUv;

    // Smooth continuous drag-painting state
    private UvRegion lastDragRegion;
    private int[] lastDragUv;
    private long lastDragMs;

    // Anchor point for 2-click shape tools
    private UvRegion anchorRegion;
    private int[] shapeAnchorUv;

    public StudioSession(
            UUID designerUuid,
            ClothingDesign design,
            ItemFrame easelFrame,
            ItemFrame previewFrame,
            MapView canvasMapView,
            MapView previewMapView,
            ArmorStand seatEntity,
            Location returnLocation,
            int maxUndo
    ) {
        this.designerUuid = designerUuid;
        this.design = design;
        this.easelFrame = easelFrame;
        this.previewFrame = previewFrame;
        this.canvasMapView = canvasMapView;
        this.previewMapView = previewMapView;
        this.seatEntity = seatEntity;
        this.returnLocation = returnLocation;
        this.maxUndo = Math.max(5, maxUndo);

        this.canvasRenderer = new EaselRenderer(this);
        this.canvasMapView.getRenderers().forEach(this.canvasMapView::removeRenderer);
        this.canvasMapView.addRenderer(this.canvasRenderer);

        this.previewRenderer = new MannequinMapRenderer(designerUuid, design);
        this.previewMapView.getRenderers().forEach(this.previewMapView::removeRenderer);
        this.previewMapView.addRenderer(this.previewRenderer);
    }

    public UUID getDesignerUuid() { return designerUuid; }
    public ClothingDesign getDesign() { return design; }
    public ItemFrame getEaselFrame() { return easelFrame; }
    public ItemFrame getPreviewFrame() { return previewFrame; }
    public MapView getCanvasMapView() { return canvasMapView; }
    public MapView getPreviewMapView() { return previewMapView; }
    public ArmorStand getSeatEntity() { return seatEntity; }
    public Location getReturnLocation() { return returnLocation; }
    public DrawTool getActiveTool() { return activeTool; }
    public int getActiveColorRgb() { return activeColorRgb; }
    public boolean isMirrorEnabled() { return mirrorEnabled; }
    public int[] getShapeAnchorUv() { return shapeAnchorUv; }
    public UvRegion getHoverRegion() { return hoverRegion; }
    public int[] getHoverUv() { return hoverUv; }

    public void setActiveTool(DrawTool tool) {
        this.activeTool = tool;
        clearShapeAnchor();
        clearDragState();
        refreshVisuals(false);
    }

    public void setActiveColorRgb(int rgb) {
        this.activeColorRgb = rgb & 0xFFFFFF;
        refreshVisuals(false);
    }

    public void toggleMirror() {
        this.mirrorEnabled = !this.mirrorEnabled;
        refreshVisuals(false);
    }

    public void clearShapeAnchor() {
        this.anchorRegion = null;
        this.shapeAnchorUv = null;
    }

    public void clearDragState() {
        this.lastDragRegion = null;
        this.lastDragUv = null;
        this.lastDragMs = 0L;
    }

    /**
     * Called every tick to update the live ArtMap hover cursor on the canvas.
     * Only marks the map dirty when the hovered UV cell actually changes.
     */
    public void updateHoverCursor(Player player) {
        int[] pt = raycastCanvas(player);
        UvRegion nextRegion = pt == null ? null : design.getSlot().findRegionAtCanvas(pt[0], pt[1]);
        int[] nextUv = nextRegion == null ? null : nextRegion.canvasToUv(pt[0], pt[1]);

        boolean changed = (nextRegion != hoverRegion)
                || (nextUv == null) != (hoverUv == null)
                || (nextUv != null && hoverUv != null && (nextUv[0] != hoverUv[0] || nextUv[1] != hoverUv[1]));

        if (changed) {
            this.hoverRegion = nextRegion;
            this.hoverUv = nextUv;
            canvasRenderer.markDirty();
            MapPacketSender.sendFrame(player, canvasMapView, canvasRenderer.renderBuffer());
        }
    }

    public void pushUndoSnapshot() {
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        while (undoStack.size() > maxUndo) undoStack.removeLast();
        redoStack.clear();
    }

    public boolean undo() {
        clearShapeAnchor();
        clearDragState();
        if (undoStack.isEmpty()) return false;
        redoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(undoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        refreshVisuals(true);
        return true;
    }

    public boolean redo() {
        clearShapeAnchor();
        clearDragState();
        if (redoStack.isEmpty()) return false;
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(redoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        refreshVisuals(true);
        return true;
    }

    public void refreshVisuals(boolean updateMannequin) {
        canvasRenderer.markDirty();
        Player p = org.bukkit.Bukkit.getPlayer(designerUuid);
        if (p != null && p.isOnline()) {
            MapPacketSender.sendFrame(p, canvasMapView, canvasRenderer.renderBuffer());
            if (updateMannequin) {
                previewRenderer.markDirty();
                MapPacketSender.sendFrame(p, previewMapView, previewRenderer.renderBuffer());
            }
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

    public boolean applyToolAtCanvas(int mx, int my, boolean forceEyedropper) {
        if (design.isLocked()) return false;
        UvRegion region = design.getSlot().findRegionAtCanvas(mx, my);
        if (region == null) return false;

        int[] uv = region.canvasToUv(mx, my);
        if (uv == null) return false;
        int ux = uv[0], uy = uv[1];

        DrawTool tool = forceEyedropper ? DrawTool.EYEDROPPER : activeTool;

        if (tool == DrawTool.EYEDROPPER) {
            clearDragState();
            int sampled = design.getPixel(ux, uy);
            if (((sampled >>> 24) & 0xFF) >= 128) {
                setActiveColorRgb(sampled & 0xFFFFFF);
                return true;
            }
            return false;
        }

        if (tool == DrawTool.LINE || tool == DrawTool.RECT || tool == DrawTool.FILLED_RECT) {
            clearDragState();
            if (shapeAnchorUv == null || anchorRegion != region) {
                anchorRegion = region;
                shapeAnchorUv = new int[]{ux, uy};
                refreshVisuals(false);
                return true;
            }
            int x0 = shapeAnchorUv[0], y0 = shapeAnchorUv[1];
            clearShapeAnchor();

            pushUndoSnapshot();
            int paintArgb = 0xFF000000 | activeColorRgb;
            if (tool == DrawTool.LINE) {
                drawLine(region, x0, y0, ux, uy, paintArgb, false);
            } else {
                drawRect(region, x0, y0, ux, uy, paintArgb, tool == DrawTool.FILLED_RECT);
            }
            design.setPrimaryColorRgb(design.computeDominantRgb());
            refreshVisuals(true);
            return true;
        }

        long now = System.currentTimeMillis();
        boolean continuingDrag = (tool == DrawTool.BRUSH_1 || tool == DrawTool.BRUSH_2 || tool == DrawTool.ERASER)
                && lastDragRegion == region
                && lastDragUv != null
                && (now - lastDragMs) <= DRAG_CONTINUE_WINDOW_MS;

        if (!continuingDrag) {
            pushUndoSnapshot();
        }

        int paintArgb = (tool == DrawTool.ERASER) ? 0x00000000 : (0xFF000000 | activeColorRgb);

        switch (tool) {
            case BRUSH_1, ERASER -> {
                if (continuingDrag) {
                    drawLine(region, lastDragUv[0], lastDragUv[1], ux, uy, paintArgb, false);
                } else {
                    paintPixel(region, ux, uy, paintArgb);
                }
                lastDragRegion = region;
                lastDragUv = new int[]{ux, uy};
                lastDragMs = now;
            }
            case BRUSH_2 -> {
                if (continuingDrag) {
                    drawLine(region, lastDragUv[0], lastDragUv[1], ux, uy, paintArgb, true);
                } else {
                    paintBrush2(region, ux, uy, paintArgb);
                }
                lastDragRegion = region;
                lastDragUv = new int[]{ux, uy};
                lastDragMs = now;
            }
            case FILL -> {
                clearDragState();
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

    private void paintBrush2(UvRegion region, int ux, int uy, int argb) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = 0; dx <= 1; dx++) {
                if (inRegion(region, ux + dx, uy + dy)) {
                    paintPixel(region, ux + dx, uy + dy, argb);
                }
            }
        }
    }

    private void drawLine(UvRegion region, int x0, int y0, int x1, int y1, int argb, boolean wide) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int cx = x0, cy = y0;

        while (true) {
            if (inRegion(region, cx, cy)) {
                if (wide) paintBrush2(region, cx, cy, argb);
                else paintPixel(region, cx, cy, argb);
            }
            if (cx == x1 && cy == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) { err += dy; cx += sx; }
            if (e2 <= dx) { err += dx; cy += sy; }
        }
    }

    private void drawRect(UvRegion region, int x0, int y0, int x1, int y1, int argb, boolean filled) {
        int minX = Math.min(x0, x1), maxX = Math.max(x0, x1);
        int minY = Math.min(y0, y1), maxY = Math.max(y0, y1);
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

        int minX = region.uvX(), maxX = region.uvX() + region.uvWidth() - 1;
        int minY = region.uvY(), maxY = region.uvY() + region.uvHeight() - 1;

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
        if (seatEntity != null && seatEntity.isValid()) {
            seatEntity.eject();
            seatEntity.remove();
        }
    }
}
