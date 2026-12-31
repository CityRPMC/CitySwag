package com.cityswag.tailoring;

import com.cityswag.designs.Design;
import com.cityswag.jewelry.JewelryMaterial;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Per-player UI state while configuring a 1-click garment, jewelry, pin, or bag craft at the Tailoring Bench.
 */
@Getter
public final class TailorSession {

    private final Design design;
    @Setter
    private QualityTier tier = QualityTier.STANDARD;
    @Setter
    private int fabricOptionIndex = 0;
    private final List<String> selectedInfusions = new ArrayList<>();

    // Phase 7: 6-Material Jewelry Resource Sink (8 -> 1,728 strict step milestones)
    @Setter
    private JewelryMaterial jewelryMaterial = JewelryMaterial.GOLD;
    @Setter
    private int jewelryMilestoneIndex = 0; // 0..6 -> {8, 16, 32, 64, 256, 576, 1728}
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
        // Keep base milestone synced when cycling tier on clothes/bags
        this.jewelryMilestoneIndex = switch (this.tier) {
            case STANDARD -> 0;
            case REFINED -> 1;
            case PRIME -> 2;
        };
    }

    public void cycleJewelryMaterial() {
        this.jewelryMaterial = this.jewelryMaterial.next();
    }

    public void cycleJewelryMilestone(boolean reverse) {
        int len = JewelryMaterial.MILESTONES.length;
        this.jewelryMilestoneIndex = Math.floorMod(this.jewelryMilestoneIndex + (reverse ? -1 : 1), len);
        this.tier = JewelryMaterial.qualityTierForUnits(selectedJewelryUnits());
    }

    public void setJewelryMilestoneByUnits(int units) {
        int idx = JewelryMaterial.milestoneIndexForUnits(units);
        this.jewelryMilestoneIndex = Math.clamp(idx < 0 ? 0 : idx, 0, JewelryMaterial.MILESTONES.length - 1);
        this.tier = JewelryMaterial.qualityTierForUnits(selectedJewelryUnits());
    }

    public int selectedJewelryUnits() {
        return JewelryMaterial.milestoneUnitsAt(this.jewelryMilestoneIndex);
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
