package com.cityswag.model;

public enum DrawTool {
    BRUSH_1("1px Brush", "BRUSH 1"),
    BRUSH_2("2px Brush", "BRUSH 2"),
    FILL("Fill Bucket", "FILL"),
    LINE("2-Click Line", "LINE"),
    RECT("Rectangle", "RECT"),
    FILLED_RECT("Filled Box", "BOX"),
    EYEDROPPER("Eyedropper", "PICK"),
    ERASER("Eraser", "ERASE");

    private final String displayName;
    private final String shortTag;

    DrawTool(String displayName, String shortTag) {
        this.displayName = displayName;
        this.shortTag = shortTag;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getShortTag() {
        return shortTag;
    }
}
