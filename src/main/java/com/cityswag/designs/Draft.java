package com.cityswag.designs;

import com.cityswag.painting.Painting;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.UUID;

/**
 * One of a player's saved clothing drafts in the Loom Atelier.
 */
@Getter
@AllArgsConstructor
public class Draft {

    private final String id;
    private final UUID ownerUuid;
    @Setter
    private String name;
    @Setter
    private String collection;
    private final Garment garment;
    private final Painting painting;
    @Setter
    private long updatedAt;
}
