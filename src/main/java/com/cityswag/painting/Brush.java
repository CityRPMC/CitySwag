package com.cityswag.painting;

import com.cityswag.designs.Garment;
import lombok.Getter;
import lombok.Setter;

import java.awt.Point;
import java.util.Objects;

/**
 * Translates crosshair aim and right-clicks across the 3-map studio board into smooth strokes,
 * symmetry, line/rectangle shapes, hover cursor highlights, and palette actions.
 */
@Getter
public class Brush {

    /** Ticks after the last click kept when a held stroke ends (filters trailing cursor drift after release). */
    private static final int KEEP = 2;

    public enum Action {
        NONE, PROMPT_HEX, PUBLISH, TEST_FIT, OPEN_LAYERS
    }

    private enum Zone { NOTHING, PREVIEW, CANVAS, PALETTE }

    private final Painting painting;
    private final int[] customColors = Palette.defaultCustomColors();
    private int customWriteIndex = 0;

    private int color = Palette.BLACK;
    private Palette.Button tool = Palette.Button.DRAW;
    private int size = 1;
    private boolean mirror = false;
    @Setter
    private boolean showOutfit = true;

    private boolean changed = false;
    private boolean done = false;
    private Action pendingAction = Action.NONE;

    private Garment.Spot hoverSpot;
    private Garment.Spot shapeAnchor;

    private Zone activeZone;
    private boolean clicked;
    private int idle;
    private Point lastCanvasPoint;
    private int[] kept;

    public Brush(Painting painting) {
        this.painting = painting;
    }

    public void click() {
        clicked = true;
    }

    public Action pollAction() {
        Action a = pendingAction;
        pendingAction = Action.NONE;
        return a;
    }

    /** Sets a custom 24-bit #HEX color and inserts it into the 8-slot recent/custom bar. */
    public void selectCustomColor(int argb) {
        int opaque = 0xFF000000 | (argb & 0xFFFFFF);
        this.color = opaque;
        for (int c : customColors) {
            if (c == opaque) {
                if (tool == Palette.Button.ERASE || tool == Palette.Button.PICK) tool = Palette.Button.DRAW;
                return;
            }
        }
        customColors[customWriteIndex] = opaque;
        customWriteIndex = (customWriteIndex + 1) % customColors.length;
        if (tool == Palette.Button.ERASE || tool == Palette.Button.PICK) tool = Palette.Button.DRAW;
    }

    /**
     * Advances brush state by 1 tick.
     * @param aim board pixel in 0..383 x 0..127, or null when looking outside the 3-map board.
     * @return true if any of the 3 maps need redrawing.
     */
    public boolean tick(Point aim, int releaseTicks) {
        boolean redraw = false;

        // Track live hover spot on Map 1 (Canvas: x = 128..255)
        Garment.Spot newHover = (aim != null && aim.x >= Sheets.SIZE && aim.x < Sheets.SIZE * 2)
                ? painting.getGarment().spotAt(aim.x - Sheets.SIZE, aim.y)
                : null;
        if (!Objects.equals(newHover, hoverSpot)) {
            hoverSpot = newHover;
            redraw = true;
        }

        idle++;
        if (clicked) {
            if (activeZone == null || (activeZone != Zone.CANVAS && idle <= 2)
                    || (tool == Palette.Button.LINE || tool == Palette.Button.RECT)) {
                redraw |= this.press(aim);
            }
            clicked = false;
            idle = 0;
        } else if (activeZone != null && idle > releaseTicks) {
            redraw |= this.release();
        }

        if (lastCanvasPoint != null || kept != null) {
            redraw |= this.stroke(aim);
        }
        return redraw;
    }

    private boolean press(Point aim) {
        if (aim == null) {
            activeZone = Zone.NOTHING;
            shapeAnchor = null;
            return true;
        }
        if (aim.x < Sheets.SIZE) {
            activeZone = Zone.PREVIEW;
            return pressPreview(aim);
        }
        if (aim.x >= Sheets.SIZE * 2) {
            activeZone = Zone.PALETTE;
            return pressPalette(new Point(aim.x - Sheets.SIZE * 2, aim.y));
        }

        activeZone = Zone.CANVAS;
        Point canvasPt = new Point(aim.x - Sheets.SIZE, aim.y);
        Garment.Spot spot = painting.getGarment().spotAt(canvasPt.x, canvasPt.y);

        switch (tool) {
            case PICK -> {
                shapeAnchor = null;
                if (spot == null || painting.get(spot) == Painting.CLEAR) return false;
                selectCustomColor(painting.get(spot));
                tool = Palette.Button.DRAW;
                return true;
            }
            case FILL -> {
                shapeAnchor = null;
                if (spot == null) return false;
                markChanged();
                painting.fill(spot, color, mirror);
                return true;
            }
            case LINE, RECT -> {
                if (spot == null) {
                    boolean had = shapeAnchor != null;
                    shapeAnchor = null;
                    return had;
                }
                if (shapeAnchor == null || !shapeAnchor.panel().equals(spot.panel())) {
                    shapeAnchor = spot;
                    return true;
                }
                markChanged();
                if (tool == Palette.Button.LINE) {
                    painting.drawPanelLine(spot.panel(), shapeAnchor.tx(), shapeAnchor.ty(), spot.tx(), spot.ty(), size, color, mirror);
                } else {
                    painting.drawPanelRect(spot.panel(), shapeAnchor.tx(), shapeAnchor.ty(), spot.tx(), spot.ty(), size, color, mirror);
                }
                shapeAnchor = null;
                return true;
            }
            default -> {
                shapeAnchor = null;
                markChanged();
                kept = painting.snapshot();
                return true;
            }
        }
    }

    private void markChanged() {
        painting.checkpoint();
        changed = true;
    }

    private boolean stroke(Point aim) {
        if (aim == null || aim.x < Sheets.SIZE || aim.x >= Sheets.SIZE * 2) {
            lastCanvasPoint = null;
            return false;
        }
        Point canvasPt = new Point(aim.x - Sheets.SIZE, aim.y);
        boolean moved = !canvasPt.equals(lastCanvasPoint);
        if (moved) {
            int paintColor = (tool == Palette.Button.ERASE) ? Painting.CLEAR : color;
            painting.line(lastCanvasPoint == null ? canvasPt : lastCanvasPoint, canvasPt, size, paintColor, mirror);
        }
        lastCanvasPoint = canvasPt;
        if (idle <= KEEP) kept = painting.snapshot();
        return moved;
    }

    /** Rolls back trailing drift painted after the player released right-click. */
    public boolean release() {
        boolean hadStroke = kept != null;
        if (hadStroke) painting.restore(kept);
        activeZone = null;
        lastCanvasPoint = null;
        kept = null;
        return hadStroke;
    }

    private boolean pressPreview(Point local) {
        Palette.PreviewButton btn = Palette.previewButtonAt(local);
        if (btn == null) return false;
        switch (btn) {
            case OUTFIT -> pendingAction = Action.OPEN_LAYERS;
            case TEST_FIT -> pendingAction = Action.TEST_FIT;
        }
        return true;
    }

    private boolean pressPalette(Point local) {
        Integer swatch = Palette.colorAt(local);
        if (swatch != null) {
            color = swatch;
            if (tool == Palette.Button.ERASE || tool == Palette.Button.PICK) tool = Palette.Button.DRAW;
            return true;
        }
        if (Palette.isHexButton(local)) {
            pendingAction = Action.PROMPT_HEX;
            return true;
        }
        int customIdx = Palette.customSlotAt(local);
        if (customIdx >= 0) {
            color = customColors[customIdx];
            if (tool == Palette.Button.ERASE || tool == Palette.Button.PICK) tool = Palette.Button.DRAW;
            return true;
        }

        Palette.Button button = Palette.buttonAt(local);
        if (button == null) return false;

        if (button.isTool()) {
            tool = button;
            shapeAnchor = null;
            return true;
        }
        switch (button) {
            case SYM -> mirror = !mirror;
            case SIZE -> size = (size % 4) + 1;
            case UNDO -> {
                shapeAnchor = null;
                if (painting.undo()) changed = true;
            }
            case REDO -> {
                shapeAnchor = null;
                if (painting.redo()) changed = true;
            }
            case MAKE -> pendingAction = Action.PUBLISH;
            case DONE -> done = true;
            default -> {}
        }
        return true;
    }
}
