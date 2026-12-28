package com.cityswag.designs;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.UUID;

@Getter
@AllArgsConstructor
public class Design {

    private final String id;
    private final String name;
    private final Garment type;
    private final UUID designerUuid;
    private final String designerName;
    private final int dominantRgb;
    private final long createdAt;
    /** 0 while the design is live. */
    private long removedAt;
    private String removedBy;

    public boolean isRemoved() {
        return removedAt > 0;
    }

    public void remove(String staff) {
        this.removedAt = System.currentTimeMillis();
        this.removedBy = staff;
    }
}
