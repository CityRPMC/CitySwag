package com.cityswag.model;

public enum DrawTool {
    BRUSH_1("Fine Brush (1px)"),
    BRUSH_2("Wide Brush (2px)"),
    FILL("Fill Bucket"),
    EYEDROPPER("Eyedropper"),
    ERASER("Eraser");

    private final String displayName;

    DrawTool(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
