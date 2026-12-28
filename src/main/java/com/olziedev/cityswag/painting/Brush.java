package com.olziedev.cityswag.painting;

import com.olziedev.cityswag.designs.Garment;
import lombok.Getter;

import java.awt.Point;

/**
 * Turns clicks and aim into painting. The game only reports a held right-click as a click every 4 ticks and
 * never reports letting go, so a stroke follows the crosshair every tick until the clicks stop coming.
 */
@Getter
public class Brush {

    /** Ticks after the last click that are kept when a stroke ends; the button came up somewhere in the next 4. */
    private static final int KEEP = 2;

    private enum Target { NOTHING, CANVAS, PALETTE }

    private final Painting painting;
    private int color = Palette.BLACK;
    private Palette.Button tool = Palette.Button.DRAW;
    private int size = 1;
    /** Whether anything was painted since the painting was opened. */
    private boolean changed;
    private boolean done;

    private Target target;
    private boolean clicked;
    private int idle;
    private Point last;
    private int[] kept;

    public Brush(Painting painting) {
        this.painting = painting;
    }

    public void click() {
        clicked = true;
    }

    /** @param aim point on the board, or null when looking away. Returns whether the maps need redrawing. */
    public boolean tick(Point aim, int releaseTicks) {
        boolean redraw = false;
        idle++;
        if (clicked) {
            // A held button repeats every 4 ticks, so a quicker click on the palette is a new press.
            if (target == null || target == Target.PALETTE && idle <= 2) redraw = this.press(aim);
            clicked = false;
            idle = 0;
        } else if (target != null && idle > releaseTicks) {
            redraw = this.release();
        }
        if (last != null || kept != null) redraw |= this.stroke(aim);
        return redraw;
    }

    private boolean press(Point aim) {
        target = aim == null ? Target.NOTHING : aim.x < Sheets.SIZE ? Target.CANVAS : Target.PALETTE;
        if (target == Target.PALETTE) return this.pressPalette(new Point(aim.x - Sheets.SIZE, aim.y));
        if (target == Target.NOTHING) return false;

        Garment.Spot spot = painting.getGarment().spotAt(aim.x, aim.y);
        switch (tool) {
            case PICK -> {
                if (spot == null || painting.get(spot) == Painting.CLEAR) return false;
                color = painting.get(spot);
                tool = Palette.Button.DRAW;
            }
            case FILL -> {
                if (spot == null) return false;
                this.change();
                painting.fill(spot, color);
            }
            default -> {
                this.change();
                kept = painting.snapshot();
            }
        }
        return true;
    }

    private void change() {
        painting.checkpoint();
        changed = true;
    }

    private boolean stroke(Point aim) {
        if (aim == null || aim.x >= Sheets.SIZE) {
            last = null;
            return false;
        }
        boolean moved = !aim.equals(last);
        if (moved) painting.line(last == null ? aim : last, aim, size, tool == Palette.Button.ERASE ? Painting.CLEAR : color);
        last = aim;
        if (idle <= KEEP) kept = painting.snapshot();
        return moved;
    }

    /** Takes back what was painted after the button must have come up. Call before the painting is saved. */
    public boolean release() {
        boolean stroke = kept != null;
        if (stroke) painting.restore(kept);
        target = null;
        last = null;
        kept = null;
        return stroke;
    }

    private boolean pressPalette(Point at) {
        Integer picked = Palette.colorAt(at);
        if (picked != null) {
            color = picked;
            if (tool != Palette.Button.FILL) tool = Palette.Button.DRAW;
            return true;
        }
        Palette.Button button = Palette.buttonAt(at);
        if (button == null) return false;

        if (button.isTool()) tool = button;
        else if (button.size() > 0) size = button.size();
        else switch (button) {
            case UNDO -> painting.undo();
            case REDO -> painting.redo();
            case CLEAR -> {
                this.change();
                painting.blank();
            }
            case DONE -> done = true;
            default -> {}
        }
        // Undo and redo can also change a painting that was loaded from a draft.
        if (button == Palette.Button.UNDO || button == Palette.Button.REDO) changed = true;
        return true;
    }
}
