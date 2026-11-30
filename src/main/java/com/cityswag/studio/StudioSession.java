package com.cityswag.studio;

import com.cityswag.model.ClothingDesign;
import com.cityswag.model.DrawTool;
import com.cityswag.model.UvRegion;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Live state for a seated TextDisplay studio session:
 *  - Left board: large zoomed-in UV panel with live hover highlight & drag strokes
 *  - Right side: seamless 3D wooden mannequin updating live as you paint
 *  - Hotbar/panel cycling to switch between Front, Back, Sides, Sleeves/Legs
 */
public class StudioSession {
    private static final long DRAG_CONTINUE_WINDOW_MS = 380L;

    private final UUID designerUuid;
    private final UUID easelId;
    private final ClothingDesign design;
    private final DisplayStudioBoard board;
    private final ArmorStand seatEntity;
    private final Location returnLocation;
    private final int maxUndo;
    private final Runnable onPixelsChanged;

    private final Deque<int[]> undoStack = new ArrayDeque<>();
    private final Deque<int[]> redoStack = new ArrayDeque<>();

    private UUID activeTestFitPackUuid;
    private String activeTestFitPackId;
    private ArmorStand testFitStand;

    private int regionIndex = 0;
    private DrawTool activeTool = DrawTool.BRUSH_1;
    private int activeColorRgb = 0xEF4444;
    private boolean mirrorEnabled = false;

    private int lastDragLx = -1, lastDragLy = -1;
    private long lastDragMs = 0L;

    private int anchorLx = -1, anchorLy = -1;

    public StudioSession(
            UUID designerUuid,
            UUID easelId,
            ClothingDesign design,
            DisplayStudioBoard board,
            ArmorStand seatEntity,
            Location returnLocation,
            int maxUndo,
            Runnable onPixelsChanged
    ) {
        this.designerUuid = designerUuid;
        this.easelId = easelId;
        this.design = design;
        this.board = board;
        this.seatEntity = seatEntity;
        this.returnLocation = returnLocation;
        this.maxUndo = Math.max(5, maxUndo);
        this.onPixelsChanged = onPixelsChanged;
    }

    public UUID getDesignerUuid() { return designerUuid; }
    public UUID getEaselId() { return easelId; }
    public ClothingDesign getDesign() { return design; }
    public DisplayStudioBoard getBoard() { return board; }
    public ArmorStand getSeatEntity() { return seatEntity; }
    public Location getReturnLocation() { return returnLocation; }
    public DrawTool getActiveTool() { return activeTool; }
    public int getActiveColorRgb() { return activeColorRgb; }
    public boolean isMirrorEnabled() { return mirrorEnabled; }
    public boolean hasShapeAnchor() { return anchorLx >= 0 && anchorLy >= 0; }

    public UUID getActiveTestFitPackUuid() { return activeTestFitPackUuid; }
    public String getActiveTestFitPackId() { return activeTestFitPackId; }
    public ArmorStand getTestFitStand() { return testFitStand; }

    public void setActiveTestFitPack(UUID packUuid, String packId) {
        this.activeTestFitPackUuid = packUuid;
        this.activeTestFitPackId = packId;
    }

    public void setTestFitStand(ArmorStand stand) {
        if (this.testFitStand != null && this.testFitStand != stand && this.testFitStand.isValid()) {
            this.testFitStand.remove();
        }
        this.testFitStand = stand;
    }

    private void firePixelsChanged() {
        if (onPixelsChanged != null) onPixelsChanged.run();
    }

    public UvRegion getActiveRegion() {
        List<UvRegion> regions = design.getSlot().getRegions();
        return regions.get(Math.floorMod(regionIndex, regions.size()));
    }

    public String buildHeaderText() {
        List<UvRegion> regions = design.getSlot().getRegions();
        UvRegion r = getActiveRegion();
        return r.label() + " (" + (Math.floorMod(regionIndex, regions.size()) + 1) + "/" + regions.size() + ") · "
                + activeTool.getDisplayName() + (mirrorEnabled ? " · Sym ON" : "");
    }

    public void cycleRegion(int delta) {
        List<UvRegion> regions = design.getSlot().getRegions();
        regionIndex = Math.floorMod(regionIndex + delta, regions.size());
        clearTransient();
        board.switchRegion(design, getActiveRegion(), buildHeaderText());
        board.updateHeader(buildHeaderText(), activeColorRgb);
    }

    public void setActiveTool(DrawTool tool) {
        this.activeTool = tool;
        clearTransient();
        board.updateHeader(buildHeaderText(), activeColorRgb);
    }

    public void setActiveColorRgb(int rgb) {
        this.activeColorRgb = rgb & 0xFFFFFF;
        board.updateHeader(buildHeaderText(), activeColorRgb);
    }

    public void toggleMirror() {
        this.mirrorEnabled = !this.mirrorEnabled;
        board.updateHeader(buildHeaderText(), activeColorRgb);
    }

    public void clearTransient() {
        anchorLx = -1;
        anchorLy = -1;
        lastDragLx = -1;
        lastDragLy = -1;
        lastDragMs = 0L;
    }

    public void updateHover(Player player) {
        int[] hit = board.raycastLocalPixel(player);
        if (hit == null) {
            board.updateHover(design, -1, -1);
        } else {
            board.updateHover(design, hit[0], hit[1]);
        }
    }

    public void pushUndoSnapshot() {
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        while (undoStack.size() > maxUndo) undoStack.removeLast();
        redoStack.clear();
    }

    public boolean undo() {
        clearTransient();
        if (undoStack.isEmpty()) return false;
        redoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(undoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        board.refreshColors(design);
        firePixelsChanged();
        return true;
    }

    public boolean redo() {
        clearTransient();
        if (redoStack.isEmpty()) return false;
        undoStack.push(Arrays.copyOf(design.getPixels(), ClothingDesign.PIXEL_COUNT));
        design.setPixels(redoStack.pop());
        design.setPrimaryColorRgb(design.computeDominantRgb());
        board.refreshColors(design);
        firePixelsChanged();
        return true;
    }

    public boolean applyTool(Player player, boolean forceEyedropper) {
        if (design.isLocked()) return false;
        int[] hit = board.raycastLocalPixel(player);
        if (hit == null) return false;

        int lx = hit[0], ly = hit[1];
        UvRegion region = getActiveRegion();
        int ux = region.uvX() + lx;
        int uy = region.uvY() + ly;

        DrawTool tool = forceEyedropper ? DrawTool.EYEDROPPER : activeTool;

        if (tool == DrawTool.EYEDROPPER) {
            clearTransient();
            int sampled = design.getPixel(ux, uy);
            if (((sampled >>> 24) & 0xFF) >= 128) {
                setActiveColorRgb(sampled & 0xFFFFFF);
                return true;
            }
            return false;
        }

        if (tool == DrawTool.LINE || tool == DrawTool.RECT || tool == DrawTool.FILLED_RECT) {
            if (anchorLx < 0) {
                anchorLx = lx;
                anchorLy = ly;
                return true;
            }
            int x0 = region.uvX() + anchorLx;
            int y0 = region.uvY() + anchorLy;
            clearTransient();

            pushUndoSnapshot();
            int argb = 0xFF000000 | activeColorRgb;
            if (tool == DrawTool.LINE) {
                drawLine(region, x0, y0, ux, uy, argb, false);
            } else {
                drawRect(region, x0, y0, ux, uy, argb, tool == DrawTool.FILLED_RECT);
            }
            design.setPrimaryColorRgb(design.computeDominantRgb());
            board.refreshColors(design);
            firePixelsChanged();
            return true;
        }

        long now = System.currentTimeMillis();
        boolean continuing = (tool == DrawTool.BRUSH_1 || tool == DrawTool.BRUSH_2 || tool == DrawTool.ERASER)
                && lastDragLx >= 0 && (now - lastDragMs) <= DRAG_CONTINUE_WINDOW_MS;

        if (!continuing) pushUndoSnapshot();

        int argb = (tool == DrawTool.ERASER) ? 0x00000000 : (0xFF000000 | activeColorRgb);

        switch (tool) {
            case BRUSH_1, ERASER -> {
                if (continuing) drawLine(region, region.uvX() + lastDragLx, region.uvY() + lastDragLy, ux, uy, argb, false);
                else paintPixel(region, ux, uy, argb);
                lastDragLx = lx;
                lastDragLy = ly;
                lastDragMs = now;
            }
            case BRUSH_2 -> {
                if (continuing) drawLine(region, region.uvX() + lastDragLx, region.uvY() + lastDragLy, ux, uy, argb, true);
                else paintBrush2(region, ux, uy, argb);
                lastDragLx = lx;
                lastDragLy = ly;
                lastDragMs = now;
            }
            case FILL -> {
                clearTransient();
                floodFill(region, ux, uy, argb);
                if (mirrorEnabled && region.mirrorable()) {
                    floodFill(region, region.mirrorUvX(ux), uy, argb);
                }
            }
            default -> {}
        }

        design.setPrimaryColorRgb(design.computeDominantRgb());
        board.refreshColors(design);
        firePixelsChanged();
        return true;
    }

    private void paintBrush2(UvRegion region, int ux, int uy, int argb) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = 0; dx <= 1; dx++) {
                if (inRegion(region, ux + dx, uy + dy)) paintPixel(region, ux + dx, uy + dy, argb);
            }
        }
    }

    private void drawLine(UvRegion region, int x0, int y0, int x1, int y1, int argb, boolean wide) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx + dy, cx = x0, cy = y0;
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
                if ((filled || border) && inRegion(region, x, y)) paintPixel(region, x, y, argb);
            }
        }
    }

    private boolean inRegion(UvRegion r, int ux, int uy) {
        return ux >= r.uvX() && ux < r.uvX() + r.uvWidth() && uy >= r.uvY() && uy < r.uvY() + r.uvHeight();
    }

    private void paintPixel(UvRegion r, int ux, int uy, int argb) {
        design.setPixel(ux, uy, argb);
        if (mirrorEnabled && r.mirrorable()) design.setPixel(r.mirrorUvX(ux), uy, argb);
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
        board.destroyAll();
        if (testFitStand != null && testFitStand.isValid()) {
            testFitStand.remove();
        }
        testFitStand = null;
        if (seatEntity != null && seatEntity.isValid()) {
            seatEntity.eject();
            seatEntity.remove();
        }
    }
}
