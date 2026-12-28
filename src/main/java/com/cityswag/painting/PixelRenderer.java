package com.cityswag.painting;

import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.awt.Color;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Pushes a 128x128 ARGB pixel buffer onto a Bukkit MapCanvas with cached nearest-shade lookup. */
public class PixelRenderer extends MapRenderer {

    private static final Map<Integer, Byte> MATCHED = new ConcurrentHashMap<>();

    private int[] image;
    private boolean dirty;

    public void show(int[] image) {
        this.image = image;
        this.dirty = true;
    }

    @Override
    @SuppressWarnings("removal")
    public void render(MapView view, MapCanvas canvas, Player player) {
        if (!dirty || image == null) return;

        dirty = false;
        for (int i = 0; i < image.length; i++) {
            int rgb = image[i] & 0xFFFFFF;
            byte mapped = MATCHED.computeIfAbsent(rgb, x -> MapPalette.matchColor(new Color(x)));
            canvas.setPixel(i % Sheets.SIZE, i / Sheets.SIZE, mapped);
        }
    }
}
