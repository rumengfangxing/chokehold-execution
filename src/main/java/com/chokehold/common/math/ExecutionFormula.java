package com.chokehold.common.math;

import com.chokehold.common.state.ExecutionStyle;
import com.chokehold.config.ExecutionConfig;

/**
 * Pure mathematical formulas for trigger range, dash kinematics, grapple progress,
 * lethal threshold, direct-damage armor-piercing heavy wound, and balance struggle mechanics.
 */
public final class ExecutionFormula {

    private static final double BASE_PLAYER_SPEED = 0.1;

    private ExecutionFormula() {
    }

    public static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        double lo = Math.min(min, max);
        double hi = Math.max(min, max);
        return Math.max(lo, Math.min(hi, value));
    }

    public static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double maxHorizontalRange(double currentSpeed) {
        return maxHorizontalRange(currentSpeed, ExecutionStyle.SWORD);
    }

    public static double maxHorizontalRange(double currentSpeed, ExecutionStyle style) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.SWORD;
        double base = ExecutionConfig.BASE_HORIZONTAL_RANGE.get() + safeStyle.getRangeBonus();
        double min = Math.max(1.5, ExecutionConfig.MIN_HORIZONTAL_RANGE.get() + safeStyle.getRangeBonus() * 0.5);
        double max = ExecutionConfig.MAX_HORIZONTAL_RANGE.get() + Math.max(0.0, safeStyle.getRangeBonus());
        return maxHorizontalRange(currentSpeed, base, min, max);
    }

    public static double maxHorizontalRange(double currentSpeed, double baseRange, double minRange, double maxRange) {
        double scaled = baseRange * (currentSpeed / BASE_PLAYER_SPEED);
        return clamp(scaled, minRange, maxRange);
    }

    public static int computeEffectiveMinGrappleTicks(ExecutionStyle style) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.SWORD;
        int base = ExecutionConfig.MIN_GRAPPLE_TICKS.get();
        return Math.max(10, (int) Math.round(base / Math.max(0.4, safeStyle.getGrappleSpeedMultiplier())));
    }

    /**
     * Computes the maximum target current-HP threshold eligible for instant lethal execution
     * (tuned for trash-clearing; elites above this threshold receive a heavy wound instead).
     */
    public static double computeLethalCap(double playerAttack, ExecutionStyle style) {
        return computeLethalCap(
                playerAttack,
                style,
                ExecutionConfig.LETHAL_CAP_BASE.get(),
                ExecutionConfig.LETHAL_CAP_ATTACK_SCALE.get()
        );
    }

    public static double computeLethalCap(
            double playerAttack,
            ExecutionStyle style,
            double baseCap,
            double attackScale
    ) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.SWORD;
        double raw = Math.max(0.0, baseCap) + Math.max(1.0, playerAttack) * Math.max(0.0, attackScale);
        return Math.max(4.0, raw * safeStyle.getLethalMultiplier());
    }

    /**
     * Computes direct-damage heavy wound output using attack multiplier + partial armor penetration
     * (strictly no % max-HP scaling).
     */
    public static float computeWoundDamage(
            double playerAttack,
            ExecutionStyle style,
            double targetArmor,
            double targetToughness
    ) {
        return computeWoundDamage(
                playerAttack,
                style,
                targetArmor,
                targetToughness,
                ExecutionConfig.WOUND_DAMAGE_MULTIPLIER.get(),
                ExecutionConfig.WOUND_ARMOR_PENETRATION.get()
        );
    }

    public static float computeWoundDamage(
            double playerAttack,
            ExecutionStyle style,
            double targetArmor,
            double targetToughness,
            double baseMultiplier,
            double baseArmorPen
    ) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.SWORD;
        double rawDamage = Math.max(1.0, playerAttack) * Math.max(0.5, baseMultiplier) * safeStyle.getWoundMultiplier();
        double armorPen = clamp(baseArmorPen + safeStyle.getArmorPenBonus(), 0.0, 0.90);

        // Vanilla armor mitigation formula reduced by armorPen
        double effectiveArmor = Math.max(0.0, targetArmor) * (1.0 - armorPen);
        double effectiveToughness = Math.max(0.0, targetToughness) * (1.0 - armorPen);
        double defensePoints = Math.max(effectiveArmor / 5.0, effectiveArmor - (4.0 * rawDamage) / (effectiveToughness + 8.0));
        double mitigation = clamp(defensePoints, 0.0, 20.0) / 25.0;
        double postArmor = rawDamage * (1.0 - mitigation);
        double floor = safeStyle == ExecutionStyle.UNARMED ? 7.0 : 4.0;
        return (float) Math.max(floor, postArmor);
    }

    public static boolean isValidHeightRatio(double playerHeight, double targetHeight) {
        return isValidHeightRatio(
                playerHeight,
                targetHeight,
                ExecutionConfig.HEIGHT_RATIO_MIN.get(),
                ExecutionConfig.HEIGHT_RATIO_MAX.get()
        );
    }

    public static boolean isValidHeightRatio(double playerHeight, double targetHeight, double minRatio, double maxRatio) {
        if (playerHeight <= 0.0 || targetHeight <= 0.0) {
            return false;
        }
        double ratio = targetHeight / playerHeight;
        return ratio > minRatio && ratio < maxRatio;
    }

    public static int computeDashDurationTicks(double horizontalDistance) {
        return computeDashDurationTicks(
                horizontalDistance,
                ExecutionConfig.DASH_MIN_TICKS.get(),
                ExecutionConfig.DASH_MAX_TICKS.get()
        );
    }

    public static int computeDashDurationTicks(double horizontalDistance, int minTicks, int maxTicks) {
        int rounded = (int) Math.round(horizontalDistance * 2.0);
        return clampInt(rounded, minTicks, maxTicks);
    }

    public static double computeDashJumpY(double progressT, double playerHeight, double targetHeight) {
        if (targetHeight <= playerHeight + 0.15) {
            return 0.0;
        }
        double t = clamp(progressT, 0.0, 1.0);
        double apex = Math.min(0.8, (targetHeight - playerHeight) * 0.9);
        return Math.sin(t * Math.PI) * apex;
    }

    public static double computeVolume(double bbWidth, double bbHeight) {
        return bbWidth * bbWidth * bbHeight;
    }

    public static double computeAttackRatio(double playerAttack, double targetAttack) {
        double gripBaseline = Math.max(1.0, 1.0 + Math.max(0.0, playerAttack) * 0.35);
        return clamp(targetAttack / gripBaseline, 0.35, 4.5);
    }

    public static double computeVolumeRatio(double playerVolume, double targetVolume) {
        return clamp(targetVolume / Math.max(playerVolume, 0.1), 0.5, 2.5);
    }

    public static double computeAttackReduction(int stacks) {
        return computeAttackReduction(
                stacks,
                ExecutionConfig.DEBUFF_ATTACK_REDUCTION_PER_STACK.get(),
                ExecutionConfig.DEBUFF_ATTACK_REDUCTION_MAX.get()
        );
    }

    public static double computeAttackReduction(int stacks, double perStack, double maxReduction) {
        if (stacks <= 0) {
            return 0.0;
        }
        return -Math.min(stacks * perStack, maxReduction);
    }

    public static double computeSpeedReduction(int stacks) {
        return computeSpeedReduction(
                stacks,
                ExecutionConfig.DEBUFF_SPEED_REDUCTION_PER_STACK.get(),
                ExecutionConfig.DEBUFF_SPEED_REDUCTION_MAX.get()
        );
    }

    public static double computeSpeedReduction(int stacks, double perStack, double maxReduction) {
        if (stacks <= 0) {
            return 0.0;
        }
        return -Math.min(stacks * perStack, maxReduction);
    }

    public static double computeRawProgress(
            int stacks,
            double playerAttack,
            double targetMaxHealth,
            double volumeRatio
    ) {
        return computeRawProgress(
                stacks,
                playerAttack,
                targetMaxHealth,
                volumeRatio,
                ExecutionConfig.STACK_PROGRESS_HEALTH_FACTOR.get(),
                ExecutionConfig.STACK_PROGRESS_ATTACK_FACTOR.get(),
                ExecutionConfig.PLAYER_ATTACK_POWER_MULTIPLIER.get(),
                ExecutionConfig.PROGRESS_VOLUME_BASE.get(),
                ExecutionConfig.PROGRESS_VOLUME_SCALE.get()
        );
    }

    public static double computeRawProgress(
            int stacks,
            double playerAttack,
            double targetMaxHealth,
            double volumeRatio,
            double healthFactor,
            double attackFactor,
            double playerAtkMultiplier,
            double volumeBase,
            double volumeScale
    ) {
        double safeTargetHealth = Math.max(targetMaxHealth, 1.0);
        double hpResistance = clamp(1.0 + Math.max(0.0, safeTargetHealth - 40.0) / 480.0, 1.0, 1.8);
        double stackContribution = Math.max(0, stacks) * (safeTargetHealth * healthFactor + playerAttack * attackFactor);
        double divisor = Math.max(0.1, volumeBase + volumeScale * volumeRatio) * hpResistance;
        double currentPower = (playerAttack * playerAtkMultiplier + stackContribution) / divisor;
        return clamp(currentPower / safeTargetHealth, 0.0, 1.0);
    }

    /**
     * Applies rhythm protection so the visual progress bar fills smoothly over
     * at least {@code minGrappleTicks} even if the player's attack power is already lethal.
     */
    public static double computeDisplayProgress(double rawProgress, int grappleTicks, int minGrappleTicks) {
        double clampedRaw = clamp(rawProgress, 0.0, 1.0);
        if (minGrappleTicks <= 0 || grappleTicks >= minGrappleTicks) {
            return clampedRaw;
        }
        double timeCap = clamp((double) grappleTicks / minGrappleTicks, 0.0, 1.0);
        return Math.min(clampedRaw, timeCap);
    }

    public static boolean canFinishGrapple(double rawProgress, int grappleTicks, int minGrappleTicks) {
        return rawProgress >= 1.0 && grappleTicks >= minGrappleTicks;
    }

    public static double computeMaxBalance(double playerMaxHealth) {
        return computeMaxBalance(
                playerMaxHealth,
                ExecutionConfig.BALANCE_BASE.get(),
                ExecutionConfig.BALANCE_HEALTH_MULTIPLIER.get()
        );
    }

    public static double computeMaxBalance(double playerMaxHealth, double baseBalance, double healthMultiplier) {
        return baseBalance + Math.max(0.0, playerMaxHealth) * healthMultiplier;
    }

    public static boolean isBalanceBroken(double balance, double maxBalance) {
        return balance <= -maxBalance || balance >= maxBalance;
    }

    public static boolean isInCenterRecoveryZone(double balance, double maxBalance) {
        return Math.abs(balance) < 0.25 * maxBalance;
    }

    public static double computeEnemyDriftPerTick(
            int enemyDir,
            double attackRatio,
            double volumeRatio,
            int stacks
    ) {
        return computeEnemyDriftPerTick(
                enemyDir,
                ExecutionConfig.ENEMY_BASE_DRIFT.get(),
                attackRatio,
                volumeRatio,
                stacks
        );
    }

    public static double computeEnemyDriftPerTick(
            int enemyDir,
            double baseDrift,
            double attackRatio,
            double volumeRatio,
            int stacks
    ) {
        return computeEnemyDriftPerTick(enemyDir, baseDrift, attackRatio, volumeRatio, stacks, 0.0, 1.0);
    }

    public static double computeEnemyDriftPerTick(
            int enemyDir,
            double baseDrift,
            double attackRatio,
            double volumeRatio,
            int stacks,
            double targetArmor,
            double targetHpRatio
    ) {
        if (enemyDir == 0) {
            return 0.0;
        }
        double stackFactor = Math.max(0.65, 1.0 - Math.max(0, stacks) * 0.0175);
        double armorFactor = 1.0 + clamp(targetArmor, 0.0, 24.0) * 0.012;
        double hpFactor = 0.85 + 0.25 * clamp(targetHpRatio, 0.0, 1.0);
        return enemyDir * baseDrift * (0.45 + 0.65 * attackRatio) * (0.6 + 0.4 * volumeRatio)
                * stackFactor * armorFactor * hpFactor;
    }

    public static boolean isWithinRearBlindSpot(
            double targetLookX,
            double targetLookZ,
            double toInitiatorX,
            double toInitiatorZ,
            double coneAngleDegrees
    ) {
        double lookLenSq = targetLookX * targetLookX + targetLookZ * targetLookZ;
        double dirLenSq = toInitiatorX * toInitiatorX + toInitiatorZ * toInitiatorZ;
        if (lookLenSq < 1e-8 || dirLenSq < 1e-8) {
            return false;
        }
        double lookLen = Math.sqrt(lookLenSq);
        double dirLen = Math.sqrt(dirLenSq);
        double rearX = -targetLookX / lookLen;
        double rearZ = -targetLookZ / lookLen;
        double dirX = toInitiatorX / dirLen;
        double dirZ = toInitiatorZ / dirLen;

        double dot = rearX * dirX + rearZ * dirZ;
        double cosHalfCone = Math.cos(Math.toRadians(coneAngleDegrees * 0.5));
        return dot >= cosHalfCone;
    }
}
