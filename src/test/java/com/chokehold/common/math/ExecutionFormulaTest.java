package com.chokehold.common.math;

import com.chokehold.common.state.ExecutionStyle;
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
        double raw = ExecutionFormula.computeRawProgress(0, 20.0, 20.0, 1.0, 0.055, 0.30, 1.25, 0.6, 0.4);
        assertEquals(1.0, raw, 1e-6);

        // At 19 of 38 ticks, visual progress is capped at 0.5 and cannot finish yet
        assertEquals(0.5, ExecutionFormula.computeDisplayProgress(raw, 19, 38), 1e-6);
        assertFalse(ExecutionFormula.canFinishGrapple(raw, 19, 38));

        // At 38 ticks, visual progress reaches 1.0 and can finish
        assertEquals(1.0, ExecutionFormula.computeDisplayProgress(raw, 38, 38), 1e-6);
        assertTrue(ExecutionFormula.canFinishGrapple(raw, 38, 38));
    }

    @Test
    void tunedPacingTargetsStandardEliteAndBossDurations() {
        int ticks20Hp = simulateFinishTicks(20.0, 5.0);
        int ticks60Hp = simulateFinishTicks(60.0, 7.0);
        int ticks80Hp = simulateFinishTicks(80.0, 7.0);
        int ticks384HpBare = simulateFinishTicks(384.0, 1.0);
        int ticks384HpSword = simulateFinishTicks(384.0, 7.0);

        assertTrue(ticks20Hp >= 38 && ticks20Hp <= 55, "20 HP should finish in 38-55t, got " + ticks20Hp);
        assertTrue(ticks60Hp >= 45 && ticks60Hp <= 80, "60 HP should finish in 45-80t, got " + ticks60Hp);
        assertTrue(ticks80Hp >= 60 && ticks80Hp <= 100, "80 HP should finish in 60-100t, got " + ticks80Hp);
        assertEquals(-1, ticks384HpBare, "384 HP mini-boss should not be chokeable bare-handed");
        assertTrue(ticks384HpSword > ticks80Hp, "384 HP mini-boss (" + ticks384HpSword + "t) should take longer than 80 HP");
    }

    private static int simulateFinishTicks(double targetMaxHp, double playerAttack) {
        int stackInterval = 8;
        int minGrappleTicks = 38;
        int maxStacks = 30;
        for (int tick = 1; tick <= 300; tick++) {
            int stacks = Math.min(maxStacks, tick / stackInterval);
            double raw = ExecutionFormula.computeRawProgress(
                    stacks, playerAttack, targetMaxHp, 1.0,
                    0.042, 0.85, 1.75, 0.6, 0.4
            );
            if (ExecutionFormula.canFinishGrapple(raw, tick, minGrappleTicks)) {
                return tick;
            }
        }
        return -1;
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
        assertEquals(2.178, drift0, 1e-6);
        assertEquals(1.4157, drift20, 1e-6);

        double lowAtkRatio = ExecutionFormula.computeAttackRatio(7.0, 3.0);
        double highAtkRatio = ExecutionFormula.computeAttackRatio(7.0, 14.0);
        assertTrue(highAtkRatio > 3.5 && highAtkRatio > lowAtkRatio * 3.0,
                "High-attack mob should have much higher struggle ratio: " + highAtkRatio);
    }

    @Test
    void lethalCapStaysInTrashClearBandAndScalesByStyle() {
        double unarmedCap = ExecutionFormula.computeLethalCap(1.0, ExecutionStyle.UNARMED, 14.0, 2.6);
        double swordCap = ExecutionFormula.computeLethalCap(7.0, ExecutionStyle.SWORD, 14.0, 2.6);
        double heavyCap = ExecutionFormula.computeLethalCap(9.0, ExecutionStyle.HEAVY, 14.0, 2.6);
        double katanaCap = ExecutionFormula.computeLethalCap(7.0, ExecutionStyle.KATANA, 14.0, 2.6);

        assertTrue(unarmedCap >= 10.0 && unarmedCap <= 20.0, "Unarmed cap: " + unarmedCap);
        assertTrue(swordCap >= 28.0 && swordCap <= 38.0, "Sword cap: " + swordCap);
        assertTrue(heavyCap > swordCap && heavyCap <= 55.0, "Heavy cap: " + heavyCap);
        assertTrue(katanaCap > swordCap && katanaCap <= 45.0, "Katana cap: " + katanaCap);
    }

    @Test
    void heavyWoundUsesDirectDamageAndArmorPenWithoutHpPercent() {
        float katanaUnarmored = ExecutionFormula.computeWoundDamage(8.0, ExecutionStyle.KATANA, 0.0, 0.0, 2.2, 0.45);
        float katanaArmored = ExecutionFormula.computeWoundDamage(8.0, ExecutionStyle.KATANA, 20.0, 8.0, 2.2, 0.45);
        float heavyArmored = ExecutionFormula.computeWoundDamage(8.0, ExecutionStyle.HEAVY, 20.0, 8.0, 2.2, 0.45);
        float unarmedArmored = ExecutionFormula.computeWoundDamage(8.0, ExecutionStyle.UNARMED, 20.0, 8.0, 2.2, 0.45);

        assertTrue(katanaUnarmored > katanaArmored, "Armor should still mitigate part of wound damage");
        assertTrue(katanaArmored > unarmedArmored, "Katana should out-damage unarmed on armored targets");
        assertTrue(heavyArmored > unarmedArmored, "Heavy weapons should pierce armor better than unarmed");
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
