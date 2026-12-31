package com.cityswag.tailoring;

import com.cityswag.designs.Design;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-player UI state while configuring a 1-click garment craft at the Tailoring Bench.
 */
@Getter
public final class TailorSession {

    private final Design design;
    @Setter
    private QualityTier tier = QualityTier.STANDARD;
    @Setter
    private int fabricOptionIndex = 0;
    private final List<String> selectedInfusions = new ArrayList<>();

    public TailorSession(Design design) {
        this.design = design;
    }

    public void cycleTier() {
        this.tier = this.tier.next();
        this.fabricOptionIndex = 0;
    }

    public boolean toggleInfusion(String infusionId, int maxAllowed) {
        if (selectedInfusions.remove(infusionId)) {
            return false;
        }
        if (selectedInfusions.size() >= maxAllowed) {
            selectedInfusions.removeFirst();
        }
        selectedInfusions.add(infusionId);
        return true;
    }
}
