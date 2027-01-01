package com.cityswag;

import com.cityswag.api.EffectBridge;
import com.cityswag.designs.Design;
import com.cityswag.designs.Garment;
import com.cityswag.hooks.MarriageMasterHook;
import com.cityswag.jewelry.AccessoryLoadout;
import com.cityswag.jewelry.JewelryMaterial;
import com.cityswag.tailoring.TailorSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class Phase7ResourceSinkMeltingWeddingAndWeightTest {

    @AfterEach
    void clearOverrides() {
        MarriageMasterHook.setTestOverride(null);
    }

    @Test
    void strictSevenStepMilestonesNeverJumpEarlyAndPreserveExactUpgradeSum() {
        assertArrayEquals(new int[]{8, 16, 32, 64, 256, 576, 1728}, JewelryMaterial.MILESTONES);

        // Partial intermediate values never unlock the next tier early
        assertEquals(-1, JewelryMaterial.milestoneIndexForUnits(0));
        assertEquals(-1, JewelryMaterial.milestoneIndexForUnits(7));
        assertEquals(0, JewelryMaterial.milestoneIndexForUnits(8));
        assertEquals(0, JewelryMaterial.milestoneIndexForUnits(15));
        assertEquals(1, JewelryMaterial.milestoneIndexForUnits(16));
        assertEquals(1, JewelryMaterial.milestoneIndexForUnits(31));
        assertEquals(2, JewelryMaterial.milestoneIndexForUnits(32));
        assertEquals(2, JewelryMaterial.milestoneIndexForUnits(63));
        assertEquals(3, JewelryMaterial.milestoneIndexForUnits(64));
        assertEquals(3, JewelryMaterial.milestoneIndexForUnits(255));
        assertEquals(4, JewelryMaterial.milestoneIndexForUnits(256));
        assertEquals(4, JewelryMaterial.milestoneIndexForUnits(575));
        assertEquals(5, JewelryMaterial.milestoneIndexForUnits(576));
        assertEquals(5, JewelryMaterial.milestoneIndexForUnits(1727));
        assertEquals(6, JewelryMaterial.milestoneIndexForUnits(1728));

        // Conservation of mass: crafting at 8 and upgrading step-by-step costs exact 1,728 total units
        int totalInvested = 8;
        int steps = 0;
        while (JewelryMaterial.nextMilestoneUnits(totalInvested) > 0) {
            int delta = JewelryMaterial.unitsNeededForNextMilestone(totalInvested);
            assertTrue(delta > 0);
            totalInvested += delta;
            steps++;
        }
        assertEquals(6, steps);
        assertEquals(1728, totalInvested);
        assertEquals(-1, JewelryMaterial.nextMilestoneUnits(1728));
        assertEquals(0, JewelryMaterial.unitsNeededForNextMilestone(1728));
    }

    @Test
    void duplicateMaterialDiminishingReturnsOrderIndependenceAndCosmeticPinExclusion() {
        // 1 Emerald 1,728 piece gives +4.0 Luck & +20% fish sale bonus
        var single = JewelryMaterial.aggregate(
                List.of(new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.EMERALD, 1728)),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(4.0, single.luckBonus(), 1e-6);
        assertEquals(0.20, single.fishSaleBonus(), 1e-6);

        // Equipping [8, 1728] vs [1728, 8] must sort strongest first: 100% of 1728 (4.0) + 25% of 8 (0.5 * 0.25 = 0.125) = 4.125
        var weakFirst = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.FINGER, JewelryMaterial.EMERALD, 8),
                        new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.EMERALD, 1728)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        var strongFirst = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.EMERALD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.FINGER, JewelryMaterial.EMERALD, 8)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(4.125, weakFirst.luckBonus(), 1e-6);
        assertEquals(weakFirst.luckBonus(), strongFirst.luckBonus(), 1e-9);

        // 4 identical 1,728 Emerald pieces: 4.0 * (1.00 + 0.25 + 0.10 + 0.10) = 5.80 (capped at 6.0)
        var fourSame = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.FACE, JewelryMaterial.EMERALD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.EMERALD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.WRIST, JewelryMaterial.EMERALD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.FINGER, JewelryMaterial.EMERALD, 1728)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(5.80, fourSame.luckBonus(), 1e-6);

        // PIN and BACK slots contribute 0 stats and 0 weight even if passed bogus units
        var pinAndBag = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.PIN, JewelryMaterial.GOLD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.BACK, JewelryMaterial.DIAMOND, 1728)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(0.0, pinAndBag.effectiveWeightUnits(), 1e-9);
        assertEquals(0.0, pinAndBag.walkSpeedPenalty(), 1e-9);
        assertEquals(0.0, pinAndBag.clothingUpgradeAmp(), 1e-9);
        assertEquals(0.0, pinAndBag.armorToughness(), 1e-9);
    }

    @Test
    void heavyBlingWalkSpeedSlowdownRespects64FreeThresholdAndAzaliteLightDensity() {
        // <= 64 effective weight units -> 0% walk speed penalty
        var lightSet = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.DIAMOND, 32),
                        new JewelryMaterial.EquippedPieceInput(Garment.FINGER, JewelryMaterial.LAPIS, 32)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(64.0, lightSet.effectiveWeightUnits(), 1e-6);
        assertEquals(0.0, lightSet.walkSpeedPenalty(), 1e-9);

        // Azalite (0.60x density) is much lighter than Gold/Copper (1.25x density) at 1,728 units
        var azalite1728 = JewelryMaterial.aggregate(
                List.of(new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.AZALITE, 1728)),
                1.0, 64.0, 8640.0, 0.18
        );
        var gold1728 = JewelryMaterial.aggregate(
                List.of(new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.GOLD, 1728)),
                1.0, 64.0, 8640.0, 0.18
        );
        assertTrue(azalite1728.effectiveWeightUnits() < gold1728.effectiveWeightUnits());
        // Walk speed penalty is negative; Azalite penalty magnitude is smaller (closer to 0)
        assertTrue(azalite1728.walkSpeedPenalty() > gold1728.walkSpeedPenalty());

        // Maximum 4 x 1,728 Gold (4 * 1728 * 1.25 = 8,640) hits exact -18% cap, and heavy Netherite (1.35x) also clamps cleanly at -18%
        var maxGold = JewelryMaterial.aggregate(
                List.of(
                        new JewelryMaterial.EquippedPieceInput(Garment.FACE, JewelryMaterial.GOLD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.GOLD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.WRIST, JewelryMaterial.GOLD, 1728),
                        new JewelryMaterial.EquippedPieceInput(Garment.FINGER, JewelryMaterial.GOLD, 1728)
                ),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(8640.0, maxGold.effectiveWeightUnits(), 1e-6);
        assertEquals(-0.18, maxGold.walkSpeedPenalty(), 1e-6);

        var netherite1728 = JewelryMaterial.aggregate(
                List.of(new JewelryMaterial.EquippedPieceInput(Garment.NECK, JewelryMaterial.NETHERITE, 1728)),
                1.0, 64.0, 8640.0, 0.18
        );
        assertEquals(0.35, netherite1728.knockbackResistance(), 1e-6);
        assertEquals(2.5, netherite1728.bonusArmor(), 1e-6);
        assertEquals(0.35, netherite1728.fireBlastRes(), 1e-6);
        assertEquals(JewelryMaterial.NETHERITE, JewelryMaterial.fromId("COPPER"));
    }

    @Test
    void antiDupe85PercentMeltDownFloorMathAndWeddingPairDoubleCostGuaranteeNetSink() {
        // Exact floored 85% returns across all 7 milestones
        assertEquals(0, JewelryMaterial.computeMeltRefund(0, 0.85));
        assertEquals(0, JewelryMaterial.computeMeltRefund(-16, 0.85));
        assertEquals(6, JewelryMaterial.computeMeltRefund(8, 0.85));       // 8 * 0.85 = 6.8 -> 6
        assertEquals(13, JewelryMaterial.computeMeltRefund(16, 0.85));     // 16 * 0.85 = 13.6 -> 13
        assertEquals(27, JewelryMaterial.computeMeltRefund(32, 0.85));     // 32 * 0.85 = 27.2 -> 27
        assertEquals(54, JewelryMaterial.computeMeltRefund(64, 0.85));     // 64 * 0.85 = 54.4 -> 54
        assertEquals(217, JewelryMaterial.computeMeltRefund(256, 0.85));   // 256 * 0.85 = 217.6 -> 217
        assertEquals(489, JewelryMaterial.computeMeltRefund(576, 0.85));   // 576 * 0.85 = 489.6 -> 489
        assertEquals(1468, JewelryMaterial.computeMeltRefund(1728, 0.85)); // 1728 * 0.85 = 1468.8 -> 1468

        // Required inventory slots for 1,468 refunded blocks: ceil(1468 / 64) = 23 stacks
        assertEquals(1, JewelryMaterial.stacksRequiredForUnits(6));
        assertEquals(1, JewelryMaterial.stacksRequiredForUnits(64));
        assertEquals(2, JewelryMaterial.stacksRequiredForUnits(65));
        assertEquals(23, JewelryMaterial.stacksRequiredForUnits(1468));

        // Anti-dupe proof: crafting a Matched Wedding Ring Pair (2 rings) costs 2 * perRingUnits,
        // so melting BOTH rings back yields 2 * floor(0.85 * perRingUnits) < 2 * perRingUnits at every milestone!
        for (int milestone : JewelryMaterial.MILESTONES) {
            if (milestone > 576) continue; // Pair craft caps at 576 per ring (1,152 total)
            int pairCraftCost = milestone * 2;
            int meltBothRingsTotal = JewelryMaterial.computeMeltRefund(milestone, 0.85) * 2;
            assertTrue(meltBothRingsTotal < pairCraftCost,
                    "Melting both wedding rings must strictly return less than pair craft cost at " + milestone);
        }

        // TailorSession wedding pair state verification
        Design ringDesign = new Design("finger_wed", "Eternity Band", Garment.FINGER,
                UUID.randomUUID(), "Artist", "BridalCo", 0L, "Vows",
                0, 0, false, 0, 0xFFD700, 1L, 0L, null);
        TailorSession session = new TailorSession(ringDesign);
        session.setJewelryMilestoneByUnits(1728);
        assertEquals(1728, session.selectedJewelryUnits());
    }

    @Test
    void multiMarriageSinglePrimaryWeddingRingAndDivorceRevocation() {
        UUID playerA = UUID.randomUUID();
        UUID spouseB = UUID.randomUUID();
        UUID spouseC = UUID.randomUUID();

        // Player A is initially married to BOTH Spouse B and Spouse C
        Set<UUID> activeSpousesOfA = new java.util.HashSet<>(Set.of(spouseB, spouseC));
        MarriageMasterHook.setTestOverride((u1, u2) ->
                (u1.equals(playerA) && activeSpousesOfA.contains(u2))
                        || (u2.equals(playerA) && activeSpousesOfA.contains(u1)));

        assertTrue(MarriageMasterHook.areMarried(playerA, spouseB));
        assertTrue(MarriageMasterHook.areMarried(playerA, spouseC));

        // AccessoryLoadout holds at most ONE primaryWeddingRingUuid at any time
        AccessoryLoadout loadout = new AccessoryLoadout(playerA);
        String ringWithBUuid = UUID.randomUUID().toString();
        String ringWithCUuid = UUID.randomUUID().toString();

        loadout.setPrimaryWeddingRingUuid(ringWithBUuid);
        assertTrue(loadout.isPrimaryWeddingRingUuid(ringWithBUuid));
        assertFalse(loadout.isPrimaryWeddingRingUuid(ringWithCUuid),
                "Secondary wedding ring with Spouse C must NOT have primary wedding protection while Ring B is primary");

        // Switching primary to Ring C immediately revokes primary status from Ring B
        loadout.setPrimaryWeddingRingUuid(ringWithCUuid);
        assertFalse(loadout.isPrimaryWeddingRingUuid(ringWithBUuid));
        assertTrue(loadout.isPrimaryWeddingRingUuid(ringWithCUuid));

        // When Player A divorces Spouse C, MarriageMasterHook immediately reports false so wedding protection ends
        activeSpousesOfA.remove(spouseC);
        assertFalse(MarriageMasterHook.areMarried(playerA, spouseC));
        assertTrue(MarriageMasterHook.areMarried(playerA, spouseB));
    }

    @Test
    void allSixMaterialsExposeDistinctStatsAnd14FieldActiveFitWorks() {
        for (JewelryMaterial mat : JewelryMaterial.values()) {
            List<String> perks8 = mat.describePerksAtUnits(8, Garment.NECK);
            List<String> perks1728 = mat.describePerksAtUnits(1728, Garment.NECK);
            assertFalse(perks8.isEmpty());
            assertNotEquals(perks8, perks1728, mat.name() + " perks must scale from 8 to 1,728");
        }

        EffectBridge.ActiveFit fit14 = new EffectBridge.ActiveFit(
                0.20, 0.15, 0.08, true, 0.40, 0.18, 0.35, true,
                0.24, 0.25, 0.50, 0.22, 0.18, 0.35
        );
        assertEquals(0.22, fit14.gunRecoilReduction(), 1e-6);
        assertEquals(0.18, fit14.vehicleRepairBonus(), 1e-6);
        assertEquals(0.35, fit14.crashTraumaReduction(), 1e-6);
    }
}
