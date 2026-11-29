package com.cityswag.model;

/**
 * Maps a rectangular region on the 64x32 Minecraft armor UV texture
 * to a zoomed-in panel on the 128x128 ArtMap-style easel canvas.
 */
public record UvRegion(
        String label,
        int uvX,
        int uvY,
        int uvWidth,
        int uvHeight,
        int canvasX,
        int canvasY,
        int pixelScale,
        boolean mirrorable
) {
    public int canvasWidth() {
        return uvWidth * pixelScale;
    }

    public int canvasHeight() {
        return uvHeight * pixelScale;
    }

    public boolean containsCanvasPoint(int mx, int my) {
        return mx >= canvasX && mx < canvasX + canvasWidth()
                && my >= canvasY && my < canvasY + canvasHeight();
    }

    /**
     * Converts a 128x128 map canvas coordinate to a 64x32 armor UV coordinate.
     * Returns null if outside this region.
     */
    public int[] canvasToUv(int mx, int my) {
        if (!containsCanvasPoint(mx, my)) {
            return null;
        }
        int localX = (mx - canvasX) / pixelScale;
        int localY = (my - canvasY) / pixelScale;
        return new int[]{uvX + localX, uvY + localY};
    }

    /**
     * Mirrors a UV X coordinate horizontally within this region.
     */
    public int mirrorUvX(int x) {
        int localX = x - uvX;
        int mirroredLocalX = (uvWidth - 1) - localX;
        return uvX + mirroredLocalX;
    }
}
