package com.chokehold.common.math;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionFormulaTest {

    @Test
    void maxHorizontalRangeClampsToConfiguredBounds() {
        assertEquals(2.5, ExecutionFormula.maxHorizontalRange(0.02, 3.5, 2.5, 5.0), 1e-6);
        assertEquals(3.5, ExecutionFormula.maxHorizontalRange(0.10, 3.5, 2.5, 5.0), 1e-6);
        assertEquals(5.0, ExecutionFormula.maxHorizontalRange(0.30, 3.5, 2.5, 5.0), 1e-6);
    }

    @Test
    void heightRatioUsesExclusiveBounds() {
        assertFalse(ExecutionFormula.isValidHeightRatio(1.8, 1.44, 0.8, 1.5)); // exact 0.8
        assertTrue(ExecutionFormula.isValidHeightRatio(1.8, 1.8, 0.8, 1.5));   // 1.0
        assertFalse(ExecutionFormula.isValidHeightRatio(1.8, 2.70, 0.8, 1.5)); // exact 1.5
        assertTrue(ExecutionFormula.isValidHeightRatio(1.8, 2.69, 0.8, 1.5));
        assertFalse(ExecutionFormula.isValidHeightRatio(0.0, 1.8, 0.8, 1.5));
    }

    @Test
    void dashDurationClampsBetweenMinAndMax() {
        assertEquals(6, ExecutionFormula.computeDashDurationTicks(1.0, 6, 10));
        assertEquals(7, ExecutionFormula.computeDashDurationTicks(3.5, 6, 10));
        assertEquals(10, ExecutionFormula.computeDashDurationTicks(8.0, 6, 10));
    }

    @Test
    void dashJumpYOnlyAppliesWhenTargetSignificantlyTaller() {
        assertEquals(0.0, ExecutionFormula.computeDashJumpY(0.5, 1.8, 1.9), 1e-6);
        double apex = ExecutionFormula.computeDashJumpY(0.5, 1.8, 2.9); // diff 1.1 * 0.9 = 0.99 -> capped 0.8
        assertEquals(0.8, apex, 1e-6);
        assertEquals(0.0, ExecutionFormula.computeDashJumpY(0.0, 1.8, 2.9), 1e-6);
        assertEquals(0.0, ExecutionFormula.computeDashJumpY(1.0, 1.8, 2.9), 1e-6);
    }

    @Test
    void debuffReductionsScaleAndCapAtEightyPercent() {
        assertEquals(0.0, ExecutionFormula.computeAttackReduction(0, 0.04, 0.80), 1e-6);
        assertEquals(-0.40, ExecutionFormula.computeAttackReduction(10, 0.04, 0.80), 1e-6);
        assertEquals(-0.80, ExecutionFormula.computeAttackReduction(25, 0.04, 0.80), 1e-6);

        assertEquals(0.0, ExecutionFormula.computeSpeedReduction(0, 0.05, 0.80), 1e-6);
        assertEquals(-0.50, ExecutionFormula.computeSpeedReduction(10, 0.05, 0.80), 1e-6);
        assertEquals(-0.80, ExecutionFormula.computeSpeedReduction(20, 0.05, 0.80), 1e-6);
    }

    @Test
    void progressRespectsRhythmProtection() {
        double raw = ExecutionFormula.computeRawProgress(0, 20.0, 20.0, 1.0, 0.06, 0.35, 2.0, 0.6, 0.4);
        assertEquals(1.0, raw, 1e-6);

        // At 12 of 24 ticks, visual progress is capped at 0.5 and cannot finish yet
        assertEquals(0.5, ExecutionFormula.computeDisplayProgress(raw, 12, 24), 1e-6);
        assertFalse(ExecutionFormula.canFinishGrapple(raw, 12, 24));

        // At 24 ticks, visual progress reaches 1.0 and can finish
        assertEquals(1.0, ExecutionFormula.computeDisplayProgress(raw, 24, 24), 1e-6);
        assertTrue(ExecutionFormula.canFinishGrapple(raw, 24, 24));
    }

    @Test
    void balanceLimitsAndEnemyDriftScaleProperly() {
        double maxBal = ExecutionFormula.computeMaxBalance(20.0, 50.0, 2.5);
        assertEquals(100.0, maxBal, 1e-6);

        assertFalse(ExecutionFormula.isBalanceBroken(99.9, maxBal));
        assertTrue(ExecutionFormula.isBalanceBroken(100.0, maxBal));
        assertTrue(ExecutionFormula.isBalanceBroken(-100.0, maxBal));

        assertTrue(ExecutionFormula.isInCenterRecoveryZone(24.9, maxBal));
        assertFalse(ExecutionFormula.isInCenterRecoveryZone(25.0, maxBal));

        double drift0 = ExecutionFormula.computeEnemyDriftPerTick(1, 1.8, 1.0, 1.0, 0);
        double drift20 = ExecutionFormula.computeEnemyDriftPerTick(1, 1.8, 1.0, 1.0, 20);
        assertEquals(1.8, drift0, 1e-6);
        assertEquals(0.9, drift20, 1e-6);
    }

    @Test
    void rearBlindSpotConeMatches120Degrees() {
        // Target looks +Z (0, 1). Rear is -Z (0, -1).
        assertTrue(ExecutionFormula.isWithinRearBlindSpot(0.0, 1.0, 0.0, -1.0, 120.0));  // directly behind
        assertTrue(ExecutionFormula.isWithinRearBlindSpot(0.0, 1.0, 0.5, -0.866, 120.0)); // ~30 deg from rear
        assertFalse(ExecutionFormula.isWithinRearBlindSpot(0.0, 1.0, 1.0, 0.0, 120.0));  // 90 deg side
        assertFalse(ExecutionFormula.isWithinRearBlindSpot(0.0, 1.0, 0.0, 1.0, 120.0));  // directly in front
    }
}
