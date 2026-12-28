package com.chokehold.common.state;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.combat.ExecutionDebuffHandler;
import com.chokehold.common.combat.ExecutionLethalHandler;
import com.chokehold.common.compat.BetterCombatCompat;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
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
 * Authoritative server-side manager for all active chokehold execution sessions,
 * Katana in-place iai charges, right-click Mikiri-Issen counter windows,
 * cooldowns, noise alerts, and lethal vs. heavy-wound settlement.
 */
public final class ExecutionManager {

    private static final ExecutionManager INSTANCE = new ExecutionManager();
    private static final TagKey<EntityType<?>> EXECUTION_BLACKLIST_TAG =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(ChokeholdMod.MOD_ID, "execution_blacklist"));

    private final Map<UUID, ExecutionSession> sessionsByInitiator = new ConcurrentHashMap<>();
    private final Map<UUID, ExecutionSession> sessionsByTarget = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> katanaParryTimers = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> katanaParryCooldowns = new ConcurrentHashMap<>();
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
        return session.getState() == ExecutionState.EXECUTING && ExecutionConfig.EXECUTING_INVULNERABLE.get();
    }

    public boolean isOnCooldown(UUID playerUuid) {
        return cooldowns.getOrDefault(playerUuid, 0) > 0;
    }

    public void setCooldown(UUID playerUuid, int ticks) {
        if (ticks > 0) {
            cooldowns.merge(playerUuid, ticks, Math::max);
        }
    }

    public boolean isInKatanaParryWindow(UUID playerUuid) {
        return katanaParryTimers.getOrDefault(playerUuid, 0) > 0;
    }

    public boolean isOnKatanaParryCooldown(UUID playerUuid) {
        return katanaParryCooldowns.getOrDefault(playerUuid, 0) > 0;
    }

    public void clearKatanaParryWindow(UUID playerUuid) {
        katanaParryTimers.remove(playerUuid);
    }

    public void cleanupPlayer(UUID playerUuid) {
        katanaParryTimers.remove(playerUuid);
        lastVariantByPlayer.remove(playerUuid);
    }

    /**
     * Opens a short Mikiri-Issen counter window when the player presses Katana Parry (default Right-Click).
     */
    public boolean startKatanaParry(ServerPlayer player) {
        UUID uuid = player.getUUID();
        if (isParticipating(uuid) || isInKatanaParryWindow(uuid) || isOnKatanaParryCooldown(uuid)) {
            return false;
        }
        if (!BetterCombatCompat.isKatanaWeapon(player)) {
            return false;
        }
        if (!player.isAlive() || player.isPassenger() || player.isSleeping() || player.isSwimming() || player.isFallFlying()) {
            return false;
        }
        int window = ExecutionConfig.KATANA_PARRY_WINDOW_TICKS.get();
        katanaParryTimers.put(uuid, window);

        player.level().playSound(
                null,
                player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THROW,
                SoundSource.PLAYERS,
                0.35F,
                1.65F
        );
        NetworkHandler.sendToTrackingAndSelf(player, new S2CExecutionEffectPacket(
                S2CExecutionEffectPacket.EffectType.KATANA_PARRY_START,
                player.getId(),
                player.getId(),
                1.0F
        ));
        return true;
    }

    /**
     * Called from LivingAttackEvent when a player in an active Katana parry window is struck by a living attacker.
     * Cancels the incoming damage and immediately launches an instant Mikiri-Issen flash strike (no grapple).
     */
    public boolean tryTriggerKatanaCounter(ServerPlayer initiator, LivingEntity attacker) {
        UUID uuid = initiator.getUUID();
        if (!isInKatanaParryWindow(uuid) || isParticipating(uuid) || isParticipating(attacker.getUUID())) {
            return false;
        }
        if (!BetterCombatCompat.isKatanaWeapon(initiator)
                || !attacker.isAlive()
                || attacker.isRemoved()
                || attacker.level() != initiator.level()
                || attacker instanceof EnderDragon
                || attacker.getType().is(EXECUTION_BLACKLIST_TAG)) {
            return false;
        }
        if (attacker instanceof Player targetPlayer
                && (!ExecutionConfig.ENABLE_PVP_EXECUTION.get()
                || targetPlayer.isCreative()
                || targetPlayer.isSpectator())) {
            return false;
        }
        double dist = initiator.position().distanceTo(attacker.position());
        if (dist > 6.5) {
            return false;
        }

        katanaParryTimers.remove(uuid);
        int successCd = ExecutionConfig.KATANA_PARRY_SUCCESS_COOLDOWN_TICKS.get();
        if (successCd > 0) {
            katanaParryCooldowns.put(uuid, successCd);
        }

        double maxBalance = ExecutionFormula.computeMaxBalance(initiator.getMaxHealth());
        ExecutionSession session = new ExecutionSession(
                initiator.getUUID(),
                attacker.getUUID(),
                initiator.getId(),
                attacker.getId(),
                1,
                initiator.position(),
                attacker.position(),
                maxBalance
        );
        session.setExecutionStyle(ExecutionStyle.KATANA);
        session.setCounterFlash(true);
        sessionsByInitiator.put(initiator.getUUID(), session);
        sessionsByTarget.put(attacker.getUUID(), session);

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                SoundEvents.ANVIL_LAND,
                SoundSource.PLAYERS,
                0.45F,
                1.85F
        );
        NetworkHandler.sendToTrackingAndSelf(initiator, new S2CExecutionEffectPacket(
                S2CExecutionEffectPacket.EffectType.KATANA_PARRY_SUCCESS,
                initiator.getId(),
                attacker.getId(),
                1.0F
        ));

        // Snap cleanly into flash-strike distance behind/beside attacker
        freezeTargetMovement(attacker);
        lockInitiatorBehindTarget(initiator, attacker, 0);
        enterExecuting(initiator, attacker, session);
        return true;
    }

    /**
     * Starts an in-place Katana iai stealth charge (no dash, no physical grapple).
     * If the target notices the initiator before charge completes, the initiator back-hops to cancel.
     */
    public void startKatanaCharge(ServerPlayer initiator, LivingEntity target) {
        double maxBalance = ExecutionFormula.computeMaxBalance(initiator.getMaxHealth());
        int chargeTicks = ExecutionConfig.KATANA_CHARGE_TICKS.get();
        ExecutionSession session = new ExecutionSession(
                initiator.getUUID(),
                target.getUUID(),
                initiator.getId(),
                target.getId(),
                chargeTicks,
                initiator.position(),
                target.position(),
                maxBalance
        );
        session.setExecutionStyle(ExecutionStyle.KATANA);
        session.setInPlaceCharge(true);
        session.setState(ExecutionState.GRAPPLING, chargeTicks);
        session.setProgress(0.0F);
        session.setBalance(0.0);
        sessionsByInitiator.put(initiator.getUUID(), session);
        sessionsByTarget.put(target.getUUID(), session);

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                SoundEvents.TRIDENT_THROW,
                SoundSource.PLAYERS,
                0.35F,
                1.45F
        );
        syncSession(initiator, target, session, true);
    }

    /**
     * Skips DASHING when initiator is already nearly touching the target,
     * snapping immediately behind the target and entering GRAPPLING.
     */
    public void startInstantGrapple(ServerPlayer initiator, LivingEntity target) {
        ExecutionStyle style = BetterCombatCompat.resolveStyle(initiator);
        double maxBalance = ExecutionFormula.computeMaxBalance(initiator.getMaxHealth());
        ExecutionSession session = new ExecutionSession(
                initiator.getUUID(),
                target.getUUID(),
                initiator.getId(),
                target.getId(),
                1,
                initiator.position(),
                target.position(),
                maxBalance
        );
        session.setExecutionStyle(style);
        sessionsByInitiator.put(initiator.getUUID(), session);
        sessionsByTarget.put(target.getUUID(), session);

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                ExecutionSounds.DASH_WHOOSH.get(),
                SoundSource.PLAYERS,
                0.6F,
                1.15F
        );
        enterGrappling(initiator, target, session);
    }

    public void startDash(ServerPlayer initiator, LivingEntity target, int dashTicks) {
        ExecutionStyle style = BetterCombatCompat.resolveStyle(initiator);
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
        session.setExecutionStyle(style);
        sessionsByInitiator.put(initiator.getUUID(), session);
        sessionsByTarget.put(target.getUUID(), session);

        // Brief sprint-lunge stagger so fast-moving targets do not slip away mid-lunge
        if (initiator.isSprinting()) {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 6, 1, false, false, false));
        }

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
                releaseByInitiator(sender, byInitiator, !byInitiator.isInPlaceCharge());
            }
            return;
        }

        // PvP target A/D struggle input
        ExecutionSession byTarget = sessionsByTarget.get(sender.getUUID());
        if (byTarget != null && byTarget.getState() == ExecutionState.GRAPPLING && !byTarget.isInPlaceCharge()) {
            byTarget.setTargetInput(leftHeld, rightHeld);
        }
    }

    private void releaseByInitiator(ServerPlayer initiator, ExecutionSession session, boolean aggroTarget) {
        ServerLevel level = initiator.serverLevel();
        Entity targetEntity = level.getEntity(session.getTargetId());
        LivingEntity target = targetEntity instanceof LivingEntity living ? living : null;

        applyBackHop(initiator, target);

        initiator.level().playSound(
                null,
                initiator.getX(), initiator.getY(), initiator.getZ(),
                ExecutionSounds.GRAPPLE_BREAK.get(),
                SoundSource.PLAYERS,
                0.75F,
                session.isInPlaceCharge() ? 1.25F : 1.0F
        );

        abortSession(session, initiator, target, !session.isInPlaceCharge(), true, aggroTarget);
    }

    private static void applyBackHop(LivingEntity initiator, @Nullable LivingEntity target) {
        Vec3 away;
        if (target != null) {
            away = initiator.position().subtract(target.position());
            away = new Vec3(away.x, 0.0, away.z);
        } else {
            away = initiator.getLookAngle().multiply(-1.0, 0.0, -1.0);
        }
        if (away.lengthSqr() < 1e-4) {
            away = initiator.getLookAngle().multiply(-1.0, 0.0, -1.0);
        }
        if (away.lengthSqr() > 1e-4) {
            away = away.normalize().scale(0.46);
            initiator.setDeltaMovement(away.x, 0.18, away.z);
            initiator.hurtMarked = true;
        }
    }

    public void handleExternalHit(LivingEntity initiator, float damage) {
        ExecutionSession session = sessionsByInitiator.get(initiator.getUUID());
        if (session == null || session.getState() != ExecutionState.GRAPPLING) {
            return;
        }

        // In-place Katana iai charge immediately cancels with a back-hop if hit
        if (session.isInPlaceCharge()) {
            LivingEntity target = findTargetInServer(initiator.getServer(), session);
            applyBackHop(initiator, target);
            abortSession(session, initiator, target, false, true, false);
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
        // Tick standard cooldowns
        decrementTimerMap(cooldowns);
        decrementTimerMap(katanaParryCooldowns);

        // Tick active Katana parry windows (apply long fail cooldown if expired without being hit)
        if (!katanaParryTimers.isEmpty()) {
            var it = katanaParryTimers.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                int next = entry.getValue() - 1;
                if (next <= 0) {
                    UUID playerUuid = entry.getKey();
                    it.remove();
                    onKatanaParryExpired(server, playerUuid);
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

    private void onKatanaParryExpired(MinecraftServer server, UUID playerUuid) {
        int failCd = ExecutionConfig.KATANA_PARRY_FAIL_COOLDOWN_TICKS.get();
        if (failCd > 0) {
            katanaParryCooldowns.put(playerUuid, failCd);
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
        if (player != null && player.isAlive()) {
            int slowTicks = ExecutionConfig.KATANA_PARRY_FAIL_SLOW_TICKS.get();
            if (slowTicks > 0) {
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 1, false, false, false));
            }
            player.level().playSound(
                    null,
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.IRON_DOOR_CLOSE,
                    SoundSource.PLAYERS,
                    0.35F,
                    1.55F
            );
            NetworkHandler.sendToTrackingAndSelf(player, new S2CExecutionEffectPacket(
                    S2CExecutionEffectPacket.EffectType.KATANA_PARRY_FAIL,
                    player.getId(),
                    player.getId(),
                    1.0F
            ));
        }
    }

    private static void decrementTimerMap(Map<UUID, Integer> map) {
        if (map.isEmpty()) {
            return;
        }
        var it = map.entrySet().iterator();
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

    private void tickSession(MinecraftServer server, ExecutionSession session) {
        ServerPlayer initiator = server.getPlayerList().getPlayer(session.getInitiatorUuid());
        LivingEntity target = findTargetInServer(server, session);

        if (initiator == null || initiator.isRemoved() || !initiator.isAlive() || isOutOfWorld(initiator)) {
            abortSession(session, initiator, target, true, false, false);
            return;
        }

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
            case GRAPPLING -> {
                if (session.isInPlaceCharge()) {
                    tickKatanaInPlaceCharge(initiator, target, session);
                } else {
                    tickGrappling(initiator, target, session);
                }
            }
            case EXECUTING -> tickExecuting(initiator, target, session);
            case IDLE -> abortSession(session, initiator, target, false, false, false);
        }
    }

    /**
     * Handles Katana in-place stealth iai charging:
     * - No physical grapple or target freeze.
     * - If target spots the player, moves out of range, or player switches off Katana,
     *   immediately cancels with a clean back-hop retreat.
     */
    private void tickKatanaInPlaceCharge(ServerPlayer initiator, LivingEntity target, ExecutionSession session) {
        // Cancel if player swapped away from Katana
        if (!BetterCombatCompat.isKatanaWeapon(initiator)) {
            applyBackHop(initiator, target);
            abortSession(session, initiator, target, false, true, false);
            return;
        }

        // Check if detected by target or out of strike range
        double moveSpeed = initiator.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double maxStrikeDist = ExecutionFormula.maxHorizontalRange(moveSpeed, ExecutionStyle.KATANA) + 3.0;
        double dist = initiator.position().distanceTo(target.position());

        boolean detected = false;
        if (target instanceof Mob mob && mob.getTarget() != null) {
            detected = true;
        } else if (target instanceof Player targetPlayer) {
            Vec3 look = targetPlayer.getLookAngle();
            Vec3 toInitiator = initiator.position().subtract(targetPlayer.position());
            if (!ExecutionFormula.isWithinRearBlindSpot(
                    look.x, look.z, toInitiator.x, toInitiator.z,
                    ExecutionConfig.PVP_BACKSTAB_ANGLE_DEGREES.get())) {
                detected = true;
            }
        }

        boolean verticalExceeded = Math.abs(target.getY() - initiator.getY()) >= ExecutionConfig.MAX_VERTICAL_DIFF.get();
        boolean blockedLos = initiator.level().clip(new ClipContext(
                initiator.getEyePosition(),
                target.getBoundingBox().getCenter(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                initiator
        )).getType() != HitResult.Type.MISS;

        if (detected || dist > maxStrikeDist || verticalExceeded || blockedLos) {
            applyBackHop(initiator, target);
            initiator.level().playSound(
                    null,
                    initiator.getX(), initiator.getY(), initiator.getZ(),
                    ExecutionSounds.GRAPPLE_BREAK.get(),
                    SoundSource.PLAYERS,
                    0.7F,
                    1.35F
            );
            abortSession(session, initiator, target, false, true, false);
            return;
        }

        session.incrementStateTicks();
        int chargeTicks = Math.max(1, session.getMaxStateTicks());
        session.setProgress((float) Math.min(1.0, (double) session.getStateTicks() / chargeTicks));

        // Crisp subtle metallic tsuba-glint cue right before draw release
        if (session.getStateTicks() == Math.max(1, chargeTicks - 3)) {
            initiator.level().playSound(
                    null,
                    initiator.getX(), initiator.getY(), initiator.getZ(),
                    SoundEvents.TRIDENT_RETURN,
                    SoundSource.PLAYERS,
                    0.42F,
                    1.95F
            );
            if (initiator.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(
                        ParticleTypes.CRIT,
                        initiator.getX(), initiator.getY() + 0.9, initiator.getZ(),
                        5, 0.20, 0.15, 0.20, 0.08
                );
            }
        }

        // Hold initiator steady in place while facing target
        Vec3 toTarget = target.position().subtract(initiator.position());
        float faceYaw = (float) (Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z)));
        initiator.setDeltaMovement(0.0, Math.min(0.0, initiator.getDeltaMovement().y), 0.0);
        initiator.setYRot(faceYaw);
        initiator.setYBodyRot(faceYaw);
        initiator.setYHeadRot(faceYaw);
        initiator.hurtMarked = true;

        if (session.getStateTicks() >= chargeTicks) {
            // Release explosive iai flash strike!
            freezeTargetMovement(target);
            lockInitiatorBehindTarget(initiator, target, 0);
            enterExecuting(initiator, target, session);
            return;
        }

        syncSession(initiator, target, session, true);
    }

    private void tickDashing(ServerPlayer initiator, @Nullable LivingEntity target, ExecutionSession session) {
        session.incrementStateTicks();
        int maxTicks = Math.max(1, session.getMaxStateTicks());
        double t = Math.min(1.0, (double) session.getStateTicks() / maxTicks);

        boolean targetValid = target != null
                && !target.isRemoved()
                && target.isAlive()
                && target.level() == initiator.level();
        double displacement = targetValid
                ? target.position().distanceTo(session.getInitialTargetPos())
                : Double.MAX_VALUE;
        boolean warpedAway = displacement > ExecutionConfig.DASH_MISS_DISTANCE_THRESHOLD.get();

        // Only home toward live target position if target hasn't warped/teleported far away
        Vec3 targetBase = (targetValid && !warpedAway)
                ? target.position()
                : session.getInitialTargetPos();
        Vec3 targetLook = targetValid
                ? Vec3.directionFromRotation(0.0F, target.getYRot())
                : Vec3.directionFromRotation(0.0F, initiator.getYRot());
        double offsetDist = ExecutionConfig.GRAPPLE_OFFSET_DISTANCE.get();
        Vec3 dest = targetBase.subtract(targetLook.scale(offsetDist));

        double jumpY = targetValid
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
            boolean blockedWall = targetValid && initiator.level().clip(new ClipContext(
                    initiator.getEyePosition(),
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    initiator
            )).getType() != HitResult.Type.MISS;
            boolean tooFarAtEnd = !targetValid
                    || initiator.position().distanceTo(target.position()) > (offsetDist + 1.6);
            boolean missed = !targetValid || warpedAway || blockedWall || tooFarAtEnd;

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
        session.setExecutionStyle(BetterCombatCompat.resolveStyle(initiator));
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

        freezeTargetMovement(target);
        lockInitiatorBehindTarget(initiator, target, session.getStateTicks());

        ExecutionStyle style = BetterCombatCompat.resolveStyle(initiator);
        session.setExecutionStyle(style);
        int effectiveMinGrapple = ExecutionFormula.computeEffectiveMinGrappleTicks(style);
        int effectiveStackInterval = Math.max(3, (int) Math.round(
                ExecutionConfig.DEBUFF_STACK_INTERVAL_TICKS.get() / Math.max(0.5, style.getGrappleSpeedMultiplier())));

        int prevStacks = session.getDebuffStacks();
        int prevEnemyDir = session.getEnemyDir();

        double playerAtk = ExecutionSession.getEntityAttack(initiator, 1.0);
        double targetAtk = ExecutionSession.getEntityAttack(target, 2.0);
        double playerVol = ExecutionFormula.computeVolume(initiator.getBbWidth(), initiator.getBbHeight());
        double targetVol = ExecutionFormula.computeVolume(target.getBbWidth(), target.getBbHeight());
        double targetArmor = target.getArmorValue();
        double targetHpRatio = target.getMaxHealth() > 0.0F ? (target.getHealth() / target.getMaxHealth()) : 1.0;

        boolean balanceOk = session.stepGrapplePhysics(
                playerAtk,
                targetAtk,
                playerVol,
                targetVol,
                target.getMaxHealth(),
                targetArmor,
                targetHpRatio,
                target instanceof Player,
                effectiveStackInterval,
                ExecutionConfig.MAX_DEBUFF_STACKS.get(),
                effectiveMinGrapple,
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

        if (ExecutionFormula.canFinishGrapple(rawProgress, session.getStateTicks(), effectiveMinGrapple)) {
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
        ExecutionStyle style = session.isCounterFlash()
                ? ExecutionStyle.KATANA
                : BetterCombatCompat.resolveStyle(initiator);
        session.setExecutionStyle(style);
        session.setInPlaceCharge(false);

        // Determine lethal trash-clear vs. non-lethal armor-piercing heavy wound
        double playerAtk = ExecutionSession.getEntityAttack(initiator, 1.0);
        double lethalCap = ExecutionFormula.computeLethalCap(playerAtk, style);
        boolean woundOnly = ExecutionLethalHandler.isBossEntity(target) || target.getHealth() > lethalCap;
        session.setWoundOnly(woundOnly);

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
        if (session.shouldControlExecutingEntities(targetAlive) && !(session.isWoundOnly() && session.isLethalSettled())) {
            freezeTargetMovement(target);
            lockInitiatorBehindTarget(initiator, target, session.getStateTicks());
        }

        int hitTick = Math.min(ExecutionConfig.EXECUTING_HIT_TICK.get(), Math.max(1, session.getMaxStateTicks()));
        if (!session.isLethalSettled() && session.getStateTicks() >= hitTick && target != null) {
            session.setLethalSettled(true);
            ExecutionStyle style = session.getExecutionStyle();

            consumeWeaponDurability(initiator, style, session.isWoundOnly());
            alertNearbyMobs(initiator, target, style);

            if (session.isWoundOnly()) {
                double playerAtk = ExecutionSession.getEntityAttack(initiator, 1.0);
                double armor = target.getArmorValue();
                double toughness = target.getAttribute(Attributes.ARMOR_TOUGHNESS) != null
                        ? target.getAttributeValue(Attributes.ARMOR_TOUGHNESS)
                        : 0.0;
                float woundDmg = ExecutionFormula.computeWoundDamage(playerAtk, style, armor, toughness);

                initiator.level().playSound(
                        null,
                        target.getX(), target.getY(), target.getZ(),
                        SoundEvents.ANVIL_PLACE,
                        SoundSource.PLAYERS,
                        0.65F,
                        1.45F
                );
                NetworkHandler.sendToTrackingAndSelf(target, new S2CExecutionEffectPacket(
                        S2CExecutionEffectPacket.EffectType.HEAVY_WOUND,
                        initiator.getId(),
                        target.getId(),
                        1.0F
                ));

                ExecutionLethalHandler.SettlementResult result = ExecutionLethalHandler.settleHeavyWound(
                        initiator,
                        target,
                        woundDmg,
                        ExecutionConfig.WOUND_DEBUFF_TICKS.get()
                );
                if (result == ExecutionLethalHandler.SettlementResult.KILLED) {
                    grantExecutionRewards(initiator);
                }
            } else {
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
                    applySuccessCooldown(initiator);
                    abortSession(session, initiator, target, false, false, result == ExecutionLethalHandler.SettlementResult.TOTEM_SAVED);
                    return;
                }
                if (result == ExecutionLethalHandler.SettlementResult.KILLED) {
                    grantExecutionRewards(initiator);
                }
            }
        }

        if (session.getStateTicks() >= session.getMaxStateTicks()) {
            applySuccessCooldown(initiator);
            abortSession(session, initiator, target, false, false, false);
        } else {
            syncSession(initiator, target, session, true);
        }
    }

    private void applySuccessCooldown(ServerPlayer initiator) {
        int cd = ExecutionConfig.SUCCESS_COOLDOWN_TICKS.get();
        if (cd > 0) {
            setCooldown(initiator.getUUID(), cd);
        }
    }

    private static void consumeWeaponDurability(ServerPlayer initiator, ExecutionStyle style, boolean woundOnly) {
        if (initiator.isCreative() || initiator.isSpectator() || !style.isWeapon()) {
            return;
        }
        ItemStack stack = initiator.getMainHandItem();
        if (stack.isEmpty() || !stack.isDamageableItem()) {
            return;
        }
        int baseCost = style.getDurabilityCost() + (woundOnly ? 2 : 0);
        int finalCost = (int) Math.round(baseCost * ExecutionConfig.DURABILITY_COST_SCALE.get());
        if (finalCost > 0) {
            stack.hurtAndBreak(finalCost, initiator, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    private static void alertNearbyMobs(ServerPlayer initiator, LivingEntity target, ExecutionStyle style) {
        if (!ExecutionConfig.ENABLE_ALERT_NOISE.get() || initiator.isCreative() || initiator.isSpectator()) {
            return;
        }
        double radius = style.getNoiseRadius() * ExecutionConfig.ALERT_NOISE_SCALE.get();
        if (radius <= 0.5) {
            return;
        }
        AABB box = target.getBoundingBox().inflate(radius, 4.0, radius);
        List<Mob> nearby = target.level().getEntitiesOfClass(
                Mob.class,
                box,
                mob -> mob != target && mob.isAlive() && mob instanceof Enemy && mob.getTarget() == null
        );
        for (Mob mob : nearby) {
            if (mob.distanceTo(target) <= radius) {
                mob.setTarget(initiator);
            }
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
        katanaParryTimers.clear();
        katanaParryCooldowns.clear();
        lastVariantByPlayer.clear();
        ExecutionDebuffHandler.clearAll();
    }

    private static void freezeTargetMovement(LivingEntity target) {
        if (target instanceof Mob mob) {
            mob.getNavigation().stop();
            if (mob.getTarget() != null) {
                mob.setTarget(null);
            }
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
        double offset = Math.max(ExecutionConfig.GRAPPLE_OFFSET_DISTANCE.get(), target.getBbWidth() * 0.5 + 0.25);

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

    @Nullable
    public LivingEntity findTargetInServer(@Nullable MinecraftServer server, ExecutionSession session) {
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
