package com.chokehold.common.state;

import com.chokehold.common.math.ExecutionFormula;
import com.chokehold.common.network.S2CSyncSessionPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.Random;
import java.util.UUID;

/**
 * Holds authoritative server state for a single execution encounter
 * between an initiator and a target.
 */
public class ExecutionSession {

    private final UUID initiatorUuid;
    private final UUID targetUuid;
    private final int initiatorId;
    private final int targetId;
    private final Random random = new Random();

    private ExecutionState state;
    private int stateTicks;
    private int maxStateTicks;

    private final Vec3 dashStartPos;
    private final Vec3 initialTargetPos;

    private float progress;
    private double balance;
    private double maxBalance;
    private int debuffStacks;
    private int stackTimerTicks;
    private int centerHoldTicks;

    private int enemyDir;
    private int pendingEnemyDir;
    private int enemyDirSwitchCountdown;

    private boolean initiatorLeftHeld;
    private boolean initiatorRightHeld;
    private boolean targetLeftHeld;
    private boolean targetRightHeld;

    private boolean weaponExecute;
    private ExecutionStyle executionStyle = ExecutionStyle.UNARMED;
    private int variantSeed = 0;
    private boolean woundOnly = false;
    private boolean inPlaceCharge = false;
    private boolean counterFlash = false;
    private boolean lethalSettled;
    private int lastStrainSoundTick = -100;

    public ExecutionSession(
            UUID initiatorUuid,
            UUID targetUuid,
            int initiatorId,
            int targetId,
            int dashDurationTicks,
            Vec3 dashStartPos,
            Vec3 initialTargetPos,
            double maxBalance
    ) {
        this.initiatorUuid = initiatorUuid;
        this.targetUuid = targetUuid;
        this.initiatorId = initiatorId;
        this.targetId = targetId;
        this.state = ExecutionState.DASHING;
        this.stateTicks = 0;
        this.maxStateTicks = dashDurationTicks;
        this.dashStartPos = dashStartPos;
        this.initialTargetPos = initialTargetPos;
        this.maxBalance = maxBalance;
        this.enemyDir = random.nextBoolean() ? 1 : -1;
    }

    public UUID getInitiatorUuid() {
        return initiatorUuid;
    }

    public UUID getTargetUuid() {
        return targetUuid;
    }

    public int getInitiatorId() {
        return initiatorId;
    }

    public int getTargetId() {
        return targetId;
    }

    public ExecutionState getState() {
        return state;
    }

    public void setState(ExecutionState state, int maxStateTicks) {
        this.state = state;
        this.stateTicks = 0;
        this.maxStateTicks = maxStateTicks;
        this.centerHoldTicks = 0;
        this.lastStrainSoundTick = -100;
    }

    public boolean isInitiatorCountering() {
        return initiatorLeftHeld ^ initiatorRightHeld;
    }

    public boolean tryConsumeStrainSoundCooldown(int cooldownTicks) {
        if (stateTicks - lastStrainSoundTick >= cooldownTicks) {
            lastStrainSoundTick = stateTicks;
            return true;
        }
        return false;
    }

    public int getStateTicks() {
        return stateTicks;
    }

    public void incrementStateTicks() {
        this.stateTicks++;
    }

    public int getMaxStateTicks() {
        return maxStateTicks;
    }

    public Vec3 getDashStartPos() {
        return dashStartPos;
    }

    public Vec3 getInitialTargetPos() {
        return initialTargetPos;
    }

    public float getProgress() {
        return progress;
    }

    public void setProgress(float progress) {
        this.progress = progress;
    }

    public double getBalance() {
        return balance;
    }

    public void setBalance(double balance) {
        this.balance = balance;
    }

    public void addBalance(double delta) {
        this.balance += delta;
    }

    public double getMaxBalance() {
        return maxBalance;
    }

    public void setMaxBalance(double maxBalance) {
        this.maxBalance = maxBalance;
    }

    public int getDebuffStacks() {
        return debuffStacks;
    }

    public void setDebuffStacks(int debuffStacks) {
        this.debuffStacks = debuffStacks;
    }

    public int getStackTimerTicks() {
        return stackTimerTicks;
    }

    public void setStackTimerTicks(int stackTimerTicks) {
        this.stackTimerTicks = stackTimerTicks;
    }

    public void incrementStackTimerTicks(int amount) {
        this.stackTimerTicks += amount;
    }

    public int getEnemyDir() {
        return enemyDir;
    }

    public void setEnemyDir(int enemyDir) {
        this.enemyDir = enemyDir;
    }

    public int getPendingEnemyDir() {
        return pendingEnemyDir;
    }

    public void setPendingEnemyDir(int pendingEnemyDir) {
        this.pendingEnemyDir = pendingEnemyDir;
    }

    public int getEnemyDirSwitchCountdown() {
        return enemyDirSwitchCountdown;
    }

    public void setEnemyDirSwitchCountdown(int enemyDirSwitchCountdown) {
        this.enemyDirSwitchCountdown = enemyDirSwitchCountdown;
    }

    public int rollSwitchCountdown(int minTicks, int maxTicks) {
        int lo = Math.min(minTicks, maxTicks);
        int hi = Math.max(minTicks, maxTicks);
        return lo + random.nextInt(hi - lo + 1);
    }

    public void setInitiatorInput(boolean leftHeld, boolean rightHeld) {
        this.initiatorLeftHeld = leftHeld;
        this.initiatorRightHeld = rightHeld;
    }

    public void setTargetInput(boolean leftHeld, boolean rightHeld) {
        this.targetLeftHeld = leftHeld;
        this.targetRightHeld = rightHeld;
    }

    public int getInitiatorNetInput() {
        return (initiatorRightHeld ? 1 : 0) - (initiatorLeftHeld ? 1 : 0);
    }

    public int getTargetNetInput() {
        return (targetRightHeld ? 1 : 0) - (targetLeftHeld ? 1 : 0);
    }

    public boolean isWeaponExecute() {
        return weaponExecute;
    }

    public void setWeaponExecute(boolean weaponExecute) {
        this.weaponExecute = weaponExecute;
        if (!weaponExecute) {
            this.executionStyle = ExecutionStyle.UNARMED;
        } else if (this.executionStyle == ExecutionStyle.UNARMED) {
            this.executionStyle = ExecutionStyle.SWORD;
        }
    }

    public ExecutionStyle getExecutionStyle() {
        return executionStyle;
    }

    public void setExecutionStyle(ExecutionStyle style) {
        this.executionStyle = style != null ? style : ExecutionStyle.UNARMED;
        this.weaponExecute = this.executionStyle.isWeapon();
    }

    public int getVariantSeed() {
        return variantSeed;
    }

    public void setVariantSeed(int variantSeed) {
        this.variantSeed = variantSeed;
    }

    public boolean isWoundOnly() {
        return woundOnly;
    }

    public void setWoundOnly(boolean woundOnly) {
        this.woundOnly = woundOnly;
    }

    public boolean isInPlaceCharge() {
        return inPlaceCharge;
    }

    public void setInPlaceCharge(boolean inPlaceCharge) {
        this.inPlaceCharge = inPlaceCharge;
    }

    public boolean isCounterFlash() {
        return counterFlash;
    }

    public void setCounterFlash(boolean counterFlash) {
        this.counterFlash = counterFlash;
    }

    public boolean isLethalSettled() {
        return lethalSettled;
    }

    public void setLethalSettled(boolean lethalSettled) {
        this.lethalSettled = lethalSettled;
    }

    public boolean shouldValidateTargetAlive() {
        if (state == ExecutionState.DASHING || state == ExecutionState.WHIFFED) {
            return false;
        }
        return !(state == ExecutionState.EXECUTING && lethalSettled);
    }

    public boolean shouldControlExecutingEntities(boolean targetAlive) {
        return !(lethalSettled && !targetAlive);
    }

    public boolean stepGrapplePhysics(
            double playerAttack,
            double targetAttack,
            double playerVolume,
            double targetVolume,
            double targetMaxHealth,
            boolean isPvpTarget,
            int stackIntervalTicks,
            int maxStacks,
            int minGrappleTicks,
            double baseDrift,
            double playerControlForce,
            int switchMinTicks,
            int switchMaxTicks,
            int warningTicks,
            double healthFactor,
            double attackFactor,
            double playerAtkMultiplier,
            double volumeBase,
            double volumeScale
    ) {
        return stepGrapplePhysics(
                playerAttack, targetAttack, playerVolume, targetVolume, targetMaxHealth,
                0.0, 1.0, isPvpTarget,
                stackIntervalTicks, maxStacks, minGrappleTicks,
                baseDrift, playerControlForce, switchMinTicks, switchMaxTicks, warningTicks,
                healthFactor, attackFactor, playerAtkMultiplier, volumeBase, volumeScale
        );
    }

    /**
     * Pure grapple-tick calculation helper (also usable directly by unit tests).
     *
     * @return true if balance remained within (-maxBalance, +maxBalance), false if balance broke.
     */
    public boolean stepGrapplePhysics(
            double playerAttack,
            double targetAttack,
            double playerVolume,
            double targetVolume,
            double targetMaxHealth,
            double targetArmor,
            double targetHpRatio,
            boolean isPvpTarget,
            int stackIntervalTicks,
            int maxStacks,
            int minGrappleTicks,
            double baseDrift,
            double playerControlForce,
            int switchMinTicks,
            int switchMaxTicks,
            int warningTicks,
            double healthFactor,
            double attackFactor,
            double playerAtkMultiplier,
            double volumeBase,
            double volumeScale
    ) {
        // 1. Update enemy struggle direction
        if (isPvpTarget) {
            this.enemyDir = getTargetNetInput();
            this.pendingEnemyDir = 0;
            this.enemyDirSwitchCountdown = 0;
        } else {
            this.enemyDirSwitchCountdown--;
            if (this.enemyDirSwitchCountdown <= warningTicks && this.enemyDirSwitchCountdown > 0) {
                this.pendingEnemyDir = -this.enemyDir;
            }
            if (this.enemyDirSwitchCountdown <= 0) {
                this.enemyDir = -this.enemyDir;
                this.pendingEnemyDir = 0;
                this.enemyDirSwitchCountdown = rollSwitchCountdown(switchMinTicks, switchMaxTicks);
            }
        }

        // 2. Compute balance drift + player counter force
        double atkRatio = ExecutionFormula.computeAttackRatio(playerAttack, targetAttack);
        double volRatio = ExecutionFormula.computeVolumeRatio(playerVolume, targetVolume);
        double drift = ExecutionFormula.computeEnemyDriftPerTick(
                this.enemyDir, baseDrift, atkRatio, volRatio, this.debuffStacks, targetArmor, targetHpRatio);
        int playerInput = getInitiatorNetInput();
        double control = playerInput * playerControlForce;

        boolean wasOutsideCenter = !ExecutionFormula.isInCenterRecoveryZone(this.balance, this.maxBalance);
        this.balance += drift + control;
        boolean inCenter = ExecutionFormula.isInCenterRecoveryZone(this.balance, this.maxBalance);

        // Center-control positive feedback
        if (inCenter && playerInput != 0) {
            if (wasOutsideCenter) {
                this.stackTimerTicks += 2;
                this.centerHoldTicks = 0;
            } else {
                this.centerHoldTicks++;
                if (this.centerHoldTicks % 2 == 0) {
                    this.stackTimerTicks += 1;
                }
            }
        } else {
            this.centerHoldTicks = 0;
        }

        if (ExecutionFormula.isBalanceBroken(this.balance, this.maxBalance)) {
            return false;
        }

        // 3. Increment stack timer & debuff stacks
        this.stackTimerTicks += 1;
        while (this.stackTimerTicks >= stackIntervalTicks && this.debuffStacks < maxStacks) {
            this.stackTimerTicks -= stackIntervalTicks;
            this.debuffStacks++;
        }

        // 4. Compute progress with rhythm protection
        double rawProgress = ExecutionFormula.computeRawProgress(
                this.debuffStacks,
                playerAttack,
                targetMaxHealth,
                volRatio,
                healthFactor,
                attackFactor,
                playerAtkMultiplier,
                volumeBase,
                volumeScale
        );
        this.progress = (float) ExecutionFormula.computeDisplayProgress(rawProgress, this.stateTicks, minGrappleTicks);
        return true;
    }

    public static double getEntityAttack(LivingEntity entity, double fallback) {
        if (entity == null || entity.getAttribute(Attributes.ATTACK_DAMAGE) == null) {
            return fallback;
        }
        return entity.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }

    public S2CSyncSessionPacket toSyncPacket(boolean active) {
        return toSyncPacket(active, 0);
    }

    public S2CSyncSessionPacket toSyncPacket(boolean active, int hitTick) {
        return new S2CSyncSessionPacket(
                active,
                initiatorId,
                targetId,
                state,
                stateTicks,
                maxStateTicks,
                progress,
                (float) balance,
                (float) maxBalance,
                debuffStacks,
                enemyDir,
                pendingEnemyDir,
                enemyDirSwitchCountdown,
                weaponExecute,
                hitTick,
                executionStyle,
                variantSeed,
                woundOnly,
                inPlaceCharge
        );
    }
}
