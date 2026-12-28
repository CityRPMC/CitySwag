package com.olziedev.cityswag.painting;

import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

/** Shows the latest image on a map. */
public class PixelRenderer extends MapRenderer {

    private static final Map<Integer, Byte> MATCHED = new HashMap<>();

    private int[] image;
    private boolean dirty;

    public void show(int[] image) {
        this.image = image;
        this.dirty = true;
    }

    @Override
    @SuppressWarnings("removal")
    public void render(MapView view, MapCanvas canvas, Player player) {
        if (!dirty) return;

        dirty = false;
        for (int i = 0; i < image.length; i++) {
            canvas.setPixel(i % Sheets.SIZE, i / Sheets.SIZE,
                    MATCHED.computeIfAbsent(image[i], x -> MapPalette.matchColor(new Color(x))));
        }
    }
}
