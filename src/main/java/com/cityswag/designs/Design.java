package com.cityswag.designs;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

@Getter
@AllArgsConstructor
public class Design {

    private final String id;
    private final String name;
    private final Garment type;
    private final UUID designerUuid;
    private final String designerName;
    private final String brandName;
    /** 0 for Independent solo designs; >0 for a CityCorp corporation ID. */
    private final long corpId;
    private final String collection;
    /** 0 for Unlimited (factory-eligible); >0 for hand-tailored Limited Edition cap. */
    private final int maxEditions;
    @Setter
    private int mintedCount;
    @Setter
    private boolean syncedToNexo;
    @Setter
    private int upvotes;
    private final int dominantRgb;
    private final long createdAt;
    /** 0 while the design is live. */
    private long removedAt;
    private String removedBy;

    public boolean isCorporate() {
        return corpId > 0;
    }

    public boolean isLimitedEdition() {
        return maxEditions > 0;
    }

    public boolean isSoldOut() {
        return maxEditions > 0 && mintedCount >= maxEditions;
    }

    public boolean isRemoved() {
        return removedAt > 0;
    }

    public void remove(String staff) {
        this.removedAt = System.currentTimeMillis();
        this.removedBy = staff;
    }
}
