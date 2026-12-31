package com.cityswag.tailoring;

import com.cityswag.designs.Design;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Per-player UI state while configuring a 1-click garment, jewelry, or bag craft at the Tailoring Bench.
 */
@Getter
public final class TailorSession {

    private final Design design;
    @Setter
    private QualityTier tier = QualityTier.STANDARD;
    @Setter
    private int fabricOptionIndex = 0;
    private final List<String> selectedInfusions = new ArrayList<>();

    // Phase 6: Custom Jewelry options (1 Gemstone Setting, Custom Engraving, Matched Wedding Ring Pair)
    @Setter
    private String selectedGemstoneId = null;
    @Setter
    private String engravingText = null;
    @Setter
    private UUID weddingPartnerAUuid = null;
    @Setter
    private String weddingPartnerAName = null;
    @Setter
    private UUID weddingPartnerBUuid = null;
    @Setter
    private String weddingPartnerBName = null;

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

    public boolean toggleGemstone(String gemstoneId) {
        if (gemstoneId == null) {
            this.selectedGemstoneId = null;
            return false;
        }
        if (gemstoneId.equalsIgnoreCase(this.selectedGemstoneId)) {
            this.selectedGemstoneId = null;
            return false;
        }
        this.selectedGemstoneId = gemstoneId;
        return true;
    }

    public boolean hasEngraving() {
        return engravingText != null && !engravingText.isBlank();
    }

    public boolean isWeddingRingMode() {
        return design.getType().name().equals("FINGER")
                && weddingPartnerAUuid != null
                && weddingPartnerBUuid != null;
    }

    public void clearWeddingRingMode() {
        this.weddingPartnerAUuid = null;
        this.weddingPartnerAName = null;
        this.weddingPartnerBUuid = null;
        this.weddingPartnerBName = null;
    }

    public void setWeddingPair(UUID aUuid, String aName, UUID bUuid, String bName) {
        this.weddingPartnerAUuid = aUuid;
        this.weddingPartnerAName = aName;
        this.weddingPartnerBUuid = bUuid;
        this.weddingPartnerBName = bName;
    }
}
