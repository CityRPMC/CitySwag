package com.cityswag.designs;

import lombok.Getter;
import lombok.Setter;

/**
 * Mutable per-player configuration state for the Phase 2 Publish Blueprint menu.
 */
@Getter
@Setter
public class PublishForm {

    private final Draft draft;
    private String name;
    /** 0 = Independent solo designer; >0 = linked CityCorp corporation ID. */
    private long corpId;
    private String brandName;
    private String collection;
    /** 0 = Unlimited (factory-eligible); 1..500 = Limited Edition cap. */
    private int maxEditions;

    public PublishForm(Draft draft, String initialName) {
        this.draft = draft;
        this.name = (initialName == null || initialName.isBlank()) ? draft.getName() : initialName.trim();
        this.corpId = 0L;
        this.brandName = "Independent";
        this.collection = (draft.getCollection() == null || draft.getCollection().isBlank()) ? "Core" : draft.getCollection();
        this.maxEditions = 0;
    }

    public boolean isCorporate() {
        return corpId > 0;
    }

    public boolean isLimitedEdition() {
        return maxEditions > 0;
    }
}
