package com.chokehold.common.state;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.combat.ExecutionDebuffHandler;
import com.chokehold.common.compat.BetterCombatCompat;
import com.chokehold.common.combat.ExecutionLethalHandler;
import com.chokehold.common.math.ExecutionFormula;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.network.S2CExecutionEffectPacket;
import com.chokehold.common.network.S2CSyncSessionPacket;
import com.chokehold.common.sound.ExecutionSounds;
import com.chokehold.config.ExecutionConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative singleton manager for all active {@link ExecutionSession}s
 * and post-failure execution cooldowns.
 */
public final class ExecutionManager {

    private static final ExecutionManager INSTANCE = new ExecutionManager();

    private static final TagKey<Item> EXECUTION_WEAPONS_TAG =
            ItemTags.create(new ResourceLocation(ChokeholdMod.MOD_ID, "execution_weapons"));

    private final Map<UUID, ExecutionSession> sessionsByInitiator = new ConcurrentHashMap<>();
    private final Map<UUID, ExecutionSession> sessionsByTarget = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastVariantByPlayer = new ConcurrentHashMap<>();
    private final Random random = new Random();

    private ExecutionManager() {
    }

    public static ExecutionManager getInstance() {
        return INSTANCE;
    }

    @Nullable
    public ExecutionSession getSessionByInitiator(UUID initiatorUuid) {
        return sessionsByInitiator.get(initiatorUuid);
    }

    @Nullable
    public ExecutionSession getSessionByTarget(UUID targetUuid) {
        return sessionsByTarget.get(targetUuid);
    }

    @Nullable
    public ExecutionSession getSessionForEntity(UUID entityUuid) {
        ExecutionSession session = sessionsByInitiator.get(entityUuid);
        return session != null ? session : sessionsByTarget.get(entityUuid);
    }

    public boolean isParticipating(UUID entityUuid) {
        return sessionsByInitiator.containsKey(entityUuid) || sessionsByTarget.containsKey(entityUuid);
    }

    public boolean isInitiatorInvulnerable(UUID entityUuid) {
        ExecutionSession session = sessionsByInitiator.get(entityUuid);
        if (session == null) {
            return false;
        }
        return session.getState() == ExecutionState.DASHING || session.getState() == ExecutionState.EXECUTING;
    }

    public boolean isOnCooldown(UUID playerUuid) {
        return cooldowns.getOrDefault(playerUuid, 0) > 0;
    }

    public void setCooldown(UUID playerUuid, int ticks) {
        if (ticks > 0) {
            cooldowns.put(playerUuid, ticks);
        }
    }

    public void startDash(ServerPlayer initiator, LivingEntity target, int dashTicks) {
        double maxBalance = ExecutionFormula.computeMaxBalance(initiator.getMaxHealth());
        ExecutionSession session = new ExecutionSession(
                initiator.getUUID(),
                target.getUUID(),
                initiator.getId(),
                target.getId(),
                dashTicks,
                initiator.position(),
                target.position(),
                maxBalance
        );
        sessionsByInitiator.put(initiator.getUUID(), session);
        sessionsByTarget.put(target.getUUID(), session);

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                ExecutionSounds.DASH_WHOOSH.get(),
                SoundSource.PLAYERS,
                0.9F,
                1.0F
        );
        syncSession(initiator, target, session, true);
    }

    public void handleGrappleInput(ServerPlayer sender, boolean leftHeld, boolean rightHeld, boolean releasePressed) {
        ExecutionSession byInitiator = sessionsByInitiator.get(sender.getUUID());
        if (byInitiator != null) {
            byInitiator.setInitiatorInput(leftHeld, rightHeld);
            if (releasePressed && byInitiator.getState() == ExecutionState.GRAPPLING) {
                releaseByInitiator(sender, byInitiator);
            }
            return;
        }

        // PvP target A/D struggle input
        ExecutionSession byTarget = sessionsByTarget.get(sender.getUUID());
        if (byTarget != null && byTarget.getState() == ExecutionState.GRAPPLING) {
            byTarget.setTargetInput(leftHeld, rightHeld);
        }
    }

    private void releaseByInitiator(ServerPlayer initiator, ExecutionSession session) {
        ServerLevel level = initiator.serverLevel();
        Entity targetEntity = level.getEntity(session.getTargetId());
        LivingEntity target = targetEntity instanceof LivingEntity living ? living : null;

        // Slight backward hop away from target
        Vec3 backDir = initiator.getLookAngle().multiply(-1.0, 0.0, -1.0);
        if (backDir.lengthSqr() > 1e-4) {
            backDir = backDir.normalize().scale(0.42);
            initiator.setDeltaMovement(backDir.x, 0.18, backDir.z);
            initiator.hurtMarked = true;
        }

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                ExecutionSounds.GRAPPLE_BREAK.get(),
                SoundSource.PLAYERS,
                0.8F,
                1.0F
        );

        abortSession(session, initiator, target, true, true, true);
    }

    public void handleExternalHit(LivingEntity initiator, float damage) {
        ExecutionSession session = sessionsByInitiator.get(initiator.getUUID());
        if (session == null || session.getState() != ExecutionState.GRAPPLING) {
            return;
        }

        double multiplier = ExecutionConfig.EXTERNAL_HIT_BALANCE_MULTIPLIER.get();
        double sign = random.nextBoolean() ? 1.0 : -1.0;
        double shift = sign * damage * multiplier;
        session.addBalance(shift);

        NetworkHandler.sendToTrackingAndSelf(initiator, new S2CExecutionEffectPacket(
                S2CExecutionEffectPacket.EffectType.IMPACT_EXTERNAL_HIT,
                session.getInitiatorId(),
                session.getTargetId(),
                Math.min(1.0F, damage / Math.max(1.0F, initiator.getMaxHealth()))
        ));

        double interruptThreshold = initiator.getMaxHealth() * ExecutionConfig.EXTERNAL_HIT_INTERRUPT_RATIO.get();
        if (damage >= interruptThreshold || ExecutionFormula.isBalanceBroken(session.getBalance(), session.getMaxBalance())) {
            LivingEntity target = findTargetInServer(initiator.getServer(), session);
            abortSession(session, initiator, target, true, true, true);
        }
    }

    public void tickAll(MinecraftServer server) {
        // Tick cooldowns
        if (!cooldowns.isEmpty()) {
            var it = cooldowns.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                int next = entry.getValue() - 1;
                if (next <= 0) {
                    it.remove();
                } else {
                    entry.setValue(next);
                }
            }
        }

        ExecutionDebuffHandler.tickResidualDebuffs();

        if (sessionsByInitiator.isEmpty()) {
            return;
        }

        List<ExecutionSession> snapshot = new ArrayList<>(sessionsByInitiator.values());
        for (ExecutionSession session : snapshot) {
            tickSession(server, session);
        }
    }

    private void tickSession(MinecraftServer server, ExecutionSession session) {
        ServerPlayer initiator = server.getPlayerList().getPlayer(session.getInitiatorUuid());
        LivingEntity target = findTargetInServer(server, session);

        // Safety cleanup (Section 7.2): removed, dead, out-of-world, dimension mismatch
        if (initiator == null || initiator.isRemoved() || !initiator.isAlive() || isOutOfWorld(initiator)) {
            abortSession(session, initiator, target, true, false, false);
            return;
        }

        // During DASHING or post-lethal EXECUTING, target loss does not trigger silent abort
        if (session.shouldValidateTargetAlive()) {
            if (target == null || target.isRemoved() || !target.isAlive() || isOutOfWorld(target)
                    || target.level() != initiator.level()) {
                abortSession(session, initiator, target, false, false, false);
                return;
            }
        }

        switch (session.getState()) {
            case DASHING -> tickDashing(initiator, target, session);
            case WHIFFED -> tickWhiffed(initiator, target, session);
            case GRAPPLING -> tickGrappling(initiator, target, session);
            case EXECUTING -> tickExecuting(initiator, target, session);
            case IDLE -> abortSession(session, initiator, target, false, false, false);
        }
    }

    private void tickDashing(ServerPlayer initiator, @Nullable LivingEntity target, ExecutionSession session) {
        session.incrementStateTicks();
        int maxTicks = Math.max(1, session.getMaxStateTicks());
        double t = Math.min(1.0, (double) session.getStateTicks() / maxTicks);

        // Compute destination 0.65 blocks behind target
        Vec3 targetBase = target != null && target.level() == initiator.level()
                ? target.position()
                : session.getInitialTargetPos();
        Vec3 targetLook = target != null
                ? Vec3.directionFromRotation(0.0F, target.getYRot())
                : Vec3.directionFromRotation(0.0F, initiator.getYRot());
        double offsetDist = ExecutionConfig.GRAPPLE_OFFSET_DISTANCE.get();
        Vec3 dest = targetBase.subtract(targetLook.scale(offsetDist));

        double jumpY = target != null
                ? ExecutionFormula.computeDashJumpY(t, initiator.getBbHeight(), target.getBbHeight())
                : 0.0;

        Vec3 start = session.getDashStartPos();
        double x = start.x + (dest.x - start.x) * t;
        double y = start.y + (dest.y - start.y) * t + jumpY;
        double z = start.z + (dest.z - start.z) * t;

        initiator.setDeltaMovement(Vec3.ZERO);
        initiator.fallDistance = 0.0F;
        initiator.teleportTo(x, y, z);

        initiator.serverLevel().sendParticles(
                ParticleTypes.CLOUD,
                x, y + 0.1, z,
                2, 0.15, 0.05, 0.15, 0.02
        );

        if (session.getStateTicks() >= maxTicks) {
            boolean missed = target == null
                    || target.isRemoved()
                    || !target.isAlive()
                    || target.level() != initiator.level()
                    || target.position().distanceTo(session.getInitialTargetPos()) > ExecutionConfig.DASH_MISS_DISTANCE_THRESHOLD.get();

            if (missed) {
                session.setState(ExecutionState.WHIFFED, ExecutionConfig.WHIFFED_TICKS.get());
                ExecutionDebuffHandler.applyWhiffSlow(initiator);
                syncSession(initiator, target, session, true);
            } else {
                enterGrappling(initiator, target, session);
            }
        } else {
            syncSession(initiator, target, session, true);
        }
    }

    private void tickWhiffed(ServerPlayer initiator, @Nullable LivingEntity target, ExecutionSession session) {
        session.incrementStateTicks();
        if (session.getStateTicks() >= session.getMaxStateTicks()) {
            ExecutionDebuffHandler.clearWhiffSlow(initiator);
            abortSession(session, initiator, target, false, true, false);
        } else {
            syncSession(initiator, target, session, true);
        }
    }

    private void enterGrappling(ServerPlayer initiator, LivingEntity target, ExecutionSession session) {
        session.setState(ExecutionState.GRAPPLING, ExecutionConfig.GRAPPLE_TIMEOUT_TICKS.get());
        session.setBalance(0.0);
        session.setMaxBalance(ExecutionFormula.computeMaxBalance(initiator.getMaxHealth()));
        session.setDebuffStacks(0);
        session.setStackTimerTicks(0);
        session.setProgress(0.0F);
        session.setEnemyDirSwitchCountdown(session.rollSwitchCountdown(
                ExecutionConfig.ENEMY_DIR_SWITCH_MIN_TICKS.get(),
                ExecutionConfig.ENEMY_DIR_SWITCH_MAX_TICKS.get()
        ));
        session.setPendingEnemyDir(0);

        freezeTargetMovement(target);
        lockInitiatorBehindTarget(initiator, target, 0);

        NetworkHandler.sendToTrackingAndSelf(initiator, new S2CExecutionEffectPacket(
                S2CExecutionEffectPacket.EffectType.DASH_HIT,
                initiator.getId(),
                target.getId(),
                1.0F
        ));
        initiator.level().playSound(
                null,
                target.getX(), target.getY(), target.getZ(),
                ExecutionSounds.GRAPPLE_STRAIN.get(),
                SoundSource.PLAYERS,
                0.35F,
                0.92F + random.nextFloat() * 0.16F
        );
        session.tryConsumeStrainSoundCooldown(0);
        syncSession(initiator, target, session, true);
    }

    private void tickGrappling(ServerPlayer initiator, LivingEntity target, ExecutionSession session) {
        // Separation & timeout safety checks (Section 7.2)
        double maxSep = ExecutionConfig.GRAPPLE_MAX_SEPARATION.get();
        if (initiator.position().distanceTo(target.position()) > maxSep) {
            abortSession(session, initiator, target, true, true, true);
            return;
        }

        session.incrementStateTicks();
        if (session.getStateTicks() > ExecutionConfig.GRAPPLE_TIMEOUT_TICKS.get()) {
            abortSession(session, initiator, target, true, true, true);
            return;
        }

        // Lock target AI/velocity without setNoAi
        freezeTargetMovement(target);
        lockInitiatorBehindTarget(initiator, target, session.getStateTicks());

        int prevStacks = session.getDebuffStacks();
        int prevEnemyDir = session.getEnemyDir();

        double playerAtk = ExecutionSession.getEntityAttack(initiator, 1.0);
        double targetAtk = ExecutionSession.getEntityAttack(target, 2.0);
        double playerVol = ExecutionFormula.computeVolume(initiator.getBbWidth(), initiator.getBbHeight());
        double targetVol = ExecutionFormula.computeVolume(target.getBbWidth(), target.getBbHeight());

        boolean balanceOk = session.stepGrapplePhysics(
                playerAtk,
                targetAtk,
                playerVol,
                targetVol,
                target.getMaxHealth(),
                target instanceof Player,
                ExecutionConfig.DEBUFF_STACK_INTERVAL_TICKS.get(),
                ExecutionConfig.MAX_DEBUFF_STACKS.get(),
                ExecutionConfig.MIN_GRAPPLE_TICKS.get(),
                ExecutionConfig.ENEMY_BASE_DRIFT.get(),
                ExecutionConfig.PLAYER_CONTROL_FORCE.get(),
                ExecutionConfig.ENEMY_DIR_SWITCH_MIN_TICKS.get(),
                ExecutionConfig.ENEMY_DIR_SWITCH_MAX_TICKS.get(),
                ExecutionConfig.ENEMY_DIR_WARNING_TICKS.get(),
                ExecutionConfig.STACK_PROGRESS_HEALTH_FACTOR.get(),
                ExecutionConfig.STACK_PROGRESS_ATTACK_FACTOR.get(),
                ExecutionConfig.PLAYER_ATTACK_POWER_MULTIPLIER.get(),
                ExecutionConfig.PROGRESS_VOLUME_BASE.get(),
                ExecutionConfig.PROGRESS_VOLUME_SCALE.get()
        );

        if (session.getDebuffStacks() != prevStacks) {
            ExecutionDebuffHandler.applyGrappleDebuffs(target, session.getDebuffStacks());
        }

        boolean enemySwitched = session.getEnemyDir() != prevEnemyDir && !(target instanceof Player);
        if (enemySwitched) {
            NetworkHandler.sendToTrackingAndSelf(initiator, new S2CExecutionEffectPacket(
                    S2CExecutionEffectPacket.EffectType.GRAPPLE_DIR_SWITCH,
                    initiator.getId(),
                    target.getId(),
                    (float) session.getEnemyDir()
            ));
        }

        if ((enemySwitched || session.isInitiatorCountering()) && session.tryConsumeStrainSoundCooldown(20)) {
            initiator.level().playSound(
                    null,
                    target.getX(), target.getY(), target.getZ(),
                    ExecutionSounds.GRAPPLE_STRAIN.get(),
                    SoundSource.PLAYERS,
                    0.32F,
                    0.92F + random.nextFloat() * 0.16F
            );
        }

        if (!balanceOk) {
            initiator.level().playSound(
                    null,
                    initiator.getX(), initiator.getY(), initiator.getZ(),
                    ExecutionSounds.GRAPPLE_BREAK.get(),
                    SoundSource.PLAYERS,
                    0.9F,
                    1.0F
            );
            abortSession(session, initiator, target, true, true, true);
            return;
        }

        double volRatio = ExecutionFormula.computeVolumeRatio(playerVol, targetVol);
        double rawProgress = ExecutionFormula.computeRawProgress(
                session.getDebuffStacks(),
                playerAtk,
                target.getMaxHealth(),
                volRatio
        );

        if (ExecutionFormula.canFinishGrapple(rawProgress, session.getStateTicks(), ExecutionConfig.MIN_GRAPPLE_TICKS.get())) {
            enterExecuting(initiator, target, session);
            return;
        }

        if (session.getStateTicks() % 20 == 0) {
            NetworkHandler.sendToTrackingAndSelf(initiator, new S2CExecutionEffectPacket(
                    S2CExecutionEffectPacket.EffectType.GRAPPLE_STRUGGLE,
                    initiator.getId(),
                    target.getId(),
                    0.5F + 0.5F * session.getProgress()
            ));
        }

        syncSession(initiator, target, session, true);
    }

    private void enterExecuting(ServerPlayer initiator, LivingEntity target, ExecutionSession session) {
        ExecutionStyle style = BetterCombatCompat.resolveStyle(initiator);
        session.setExecutionStyle(style);
        int prev = lastVariantByPlayer.getOrDefault(initiator.getUUID(), random.nextInt(12));
        int nextVariant = prev + 1 + random.nextInt(2);
        lastVariantByPlayer.put(initiator.getUUID(), nextVariant);
        session.setVariantSeed(nextVariant);
        session.setLethalSettled(false);
        session.setProgress(1.0F);
        session.setState(ExecutionState.EXECUTING, ExecutionConfig.EXECUTING_DURATION_TICKS.get());
        syncSession(initiator, target, session, true);
    }

    private void tickExecuting(ServerPlayer initiator, @Nullable LivingEntity target, ExecutionSession session) {
        session.incrementStateTicks();
        boolean targetAlive = isTargetAliveInSameLevel(initiator, target);
        if (session.shouldControlExecutingEntities(targetAlive)) {
            freezeTargetMovement(target);
            lockInitiatorBehindTarget(initiator, target, session.getStateTicks());
        }

        int hitTick = ExecutionConfig.EXECUTING_HIT_TICK.get();
        if (!session.isLethalSettled() && session.getStateTicks() >= hitTick && target != null) {
            session.setLethalSettled(true);

            S2CExecutionEffectPacket.EffectType finisherType = session.isWeaponExecute()
                    ? S2CExecutionEffectPacket.EffectType.FINISHER_WEAPON
                    : S2CExecutionEffectPacket.EffectType.FINISHER_NECK;

            initiator.level().playSound(
                    null,
                    target.getX(), target.getY(), target.getZ(),
                    session.isWeaponExecute() ? ExecutionSounds.WEAPON_EXECUTE.get() : ExecutionSounds.NECK_SNAP.get(),
                    SoundSource.PLAYERS,
                    1.0F,
                    1.0F
            );

            NetworkHandler.sendToTrackingAndSelf(target, new S2CExecutionEffectPacket(
                    finisherType,
                    initiator.getId(),
                    target.getId(),
                    1.0F
            ));

            ExecutionLethalHandler.SettlementResult result = ExecutionLethalHandler.settleFinisher(initiator, target);
            if (result == ExecutionLethalHandler.SettlementResult.TOTEM_SAVED
                    || result == ExecutionLethalHandler.SettlementResult.DEATH_PREVENTED
                    || result == ExecutionLethalHandler.SettlementResult.CANCELLED) {
                abortSession(session, initiator, target, false, false, result == ExecutionLethalHandler.SettlementResult.TOTEM_SAVED);
                return;
            }
            if (result == ExecutionLethalHandler.SettlementResult.KILLED) {
                grantExecutionRewards(initiator);
            }
        }

        if (session.getStateTicks() >= session.getMaxStateTicks()) {
            abortSession(session, initiator, target, false, false, false);
        } else {
            syncSession(initiator, target, session, true);
        }
    }

    private static void grantExecutionRewards(ServerPlayer initiator) {
        if (!initiator.isAlive()) {
            return;
        }

        float maxHealth = initiator.getMaxHealth();
        float currentHealth = initiator.getHealth();
        float healAmount = maxHealth * ExecutionConfig.REWARD_HEAL_MAX_HEALTH_RATIO.get().floatValue();
        float missingHealth = Math.max(0.0F, maxHealth - currentHealth);
        float actualHeal = Math.min(healAmount, missingHealth);
        float overflow = Math.max(0.0F, healAmount - actualHeal);

        if (healAmount > 0.0F) {
            initiator.heal(healAmount);
        }

        if (ExecutionConfig.REWARD_OVERFLOW_TO_SHIELD.get() && overflow > 0.0F) {
            int shieldTicks = ExecutionConfig.REWARD_SHIELD_DURATION_TICKS.get();
            float maxShield = maxHealth * ExecutionConfig.REWARD_SHIELD_MAX_HEALTH_RATIO.get().floatValue();
            if (shieldTicks > 0 && maxShield > 0.0F) {
                initiator.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, shieldTicks, 0, false, true, true));
                float targetShield = Math.min(maxShield, initiator.getAbsorptionAmount() + overflow);
                if (targetShield > initiator.getAbsorptionAmount()) {
                    initiator.setAbsorptionAmount(targetShield);
                }
            }
        }

        int resTicks = ExecutionConfig.REWARD_RESISTANCE_DURATION_TICKS.get();
        if (resTicks > 0) {
            initiator.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, resTicks, 0, false, true, true));
        }

        int spdTicks = ExecutionConfig.REWARD_SPEED_DURATION_TICKS.get();
        if (spdTicks > 0) {
            initiator.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, spdTicks, 0, false, true, true));
        }

        int foodRefund = ExecutionConfig.REWARD_FOOD_REFUND.get();
        if (foodRefund > 0 && !initiator.isCreative() && !initiator.isSpectator()) {
            var food = initiator.getFoodData();
            food.setFoodLevel(Math.min(20, food.getFoodLevel() + foodRefund));
        }
    }

    public void abortSession(
            ExecutionSession session,
            @Nullable LivingEntity initiator,
            @Nullable LivingEntity target,
            boolean scheduleResidualDebuff,
            boolean applyCooldown,
            boolean aggroTarget
    ) {
        sessionsByInitiator.remove(session.getInitiatorUuid(), session);
        sessionsByTarget.remove(session.getTargetUuid(), session);

        if (initiator != null) {
            ExecutionDebuffHandler.clearWhiffSlow(initiator);
            if (applyCooldown) {
                setCooldown(initiator.getUUID(), ExecutionConfig.COOLDOWN_TICKS.get());
            }
        } else if (applyCooldown) {
            setCooldown(session.getInitiatorUuid(), ExecutionConfig.COOLDOWN_TICKS.get());
        }

        if (target != null) {
            if (scheduleResidualDebuff && session.getDebuffStacks() > 0 && target.isAlive()) {
                ExecutionDebuffHandler.scheduleResidualDebuff(target, session.getDebuffStacks());
            } else {
                ExecutionDebuffHandler.clearDebuffs(target);
            }

            if (aggroTarget && target instanceof Mob mob && initiator != null && initiator.isAlive() && mob.isAlive()) {
                mob.setTarget(initiator);
                mob.setLastHurtByMob(initiator);
            }
        }

        S2CSyncSessionPacket inactivePacket = S2CSyncSessionPacket.inactive(session.getInitiatorId(), session.getTargetId());
        if (initiator instanceof ServerPlayer spInitiator) {
            NetworkHandler.sendToTrackingAndSelf(spInitiator, inactivePacket);
        }
        if (target != null) {
            NetworkHandler.sendToTrackingAndSelf(target, inactivePacket);
        }
    }

    public void clearAll() {
        sessionsByInitiator.clear();
        sessionsByTarget.clear();
        cooldowns.clear();
        lastVariantByPlayer.clear();
        ExecutionDebuffHandler.clearAll();
    }

    private static void freezeTargetMovement(LivingEntity target) {
        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
        }
        Vec3 currentVel = target.getDeltaMovement();
        target.setDeltaMovement(0.0, Math.min(0.0, currentVel.y), 0.0);
        target.hurtMarked = true;
    }

    private static void lockInitiatorBehindTarget(ServerPlayer initiator, LivingEntity target, int stateTicks) {
        float targetYaw = target.getYRot();
        target.setYBodyRot(targetYaw);
        target.setYHeadRot(targetYaw);
        target.yBodyRotO = targetYaw;
        target.yHeadRotO = targetYaw;

        Vec3 targetLook = Vec3.directionFromRotation(0.0F, targetYaw);
        double offset = ExecutionConfig.GRAPPLE_OFFSET_DISTANCE.get();

        Vec3 rayStart = target.position().add(0.0, Math.max(0.5, target.getBbHeight() * 0.5), 0.0);
        Vec3 rayEnd = rayStart.subtract(targetLook.scale(offset + 0.35));
        BlockHitResult hit = target.level().clip(new ClipContext(
                rayStart,
                rayEnd,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                target
        ));
        if (hit.getType() != HitResult.Type.MISS) {
            double hitDist = hit.getLocation().distanceTo(rayStart);
            double safeOffset = Math.max(0.25, hitDist - 0.35);
            offset = Math.min(offset, safeOffset);
        }

        double x = target.getX() - targetLook.x * offset;
        double z = target.getZ() - targetLook.z * offset;
        double yOffset = target.getBbHeight() > initiator.getBbHeight()
                ? Math.min(0.85, (target.getBbHeight() - initiator.getBbHeight()) * 0.6)
                : 0.0;
        double y = target.getY() + yOffset;

        initiator.setDeltaMovement(Vec3.ZERO);
        initiator.fallDistance = 0.0F;
        initiator.setYRot(targetYaw);
        initiator.setYBodyRot(targetYaw);
        initiator.setYHeadRot(targetYaw);

        if (initiator.position().distanceToSqr(x, y, z) > 0.06 * 0.06 || stateTicks % 2 == 0) {
            initiator.connection.teleport(x, y, z, targetYaw, initiator.getXRot());
        }
    }

    private static boolean isTargetAliveInSameLevel(ServerPlayer initiator, @Nullable LivingEntity target) {
        return target != null
                && !target.isRemoved()
                && target.isAlive()
                && !isOutOfWorld(target)
                && target.level() == initiator.level();
    }

    private static boolean isUsingExecutionWeapon(LivingEntity initiator) {
        ItemStack mainHand = initiator.getMainHandItem();
        if (mainHand.isEmpty()) {
            return false;
        }
        Item item = mainHand.getItem();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem) {
            return true;
        }
        if (mainHand.is(EXECUTION_WEAPONS_TAG)) {
            return true;
        }
        double bonusDamage = mainHand.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(Attributes.ATTACK_DAMAGE)
                .stream()
                .mapToDouble(mod -> mod.getAmount())
                .sum();
        return bonusDamage > 0.0;
    }

    @Nullable
    private static LivingEntity findTargetInServer(@Nullable MinecraftServer server, ExecutionSession session) {
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(session.getTargetId());
            if (entity instanceof LivingEntity living && living.getUUID().equals(session.getTargetUuid())) {
                return living;
            }
        }
        return null;
    }

    private static boolean isOutOfWorld(LivingEntity entity) {
        return entity.getY() < entity.level().getMinBuildHeight() - 64;
    }

    private static void syncSession(
            @Nullable ServerPlayer initiator,
            @Nullable LivingEntity target,
            ExecutionSession session,
            boolean active
    ) {
        S2CSyncSessionPacket pkt = session.toSyncPacket(active, ExecutionConfig.EXECUTING_HIT_TICK.get());
        if (initiator != null) {
            NetworkHandler.sendToTrackingAndSelf(initiator, pkt);
        }
        if (target instanceof ServerPlayer spTarget && target != initiator) {
            NetworkHandler.sendToPlayer(spTarget, pkt);
        }
    }
}
