package com.chokehold.client;

import com.chokehold.client.compat.PlayerAnimatorCompat;
import com.chokehold.client.vfx.ExecutionVfxRenderer;
import com.chokehold.common.network.S2CSyncSessionPacket;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import com.chokehold.config.ExecutionClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientExecutionCache {
    public record SessionSnapshot(
            boolean active,
            int initiatorId,
            int targetId,
            ExecutionState state,
            int stateTicks,
            int maxStateTicks,
            float progress,
            float balance,
            float maxBalance,
            int debuffStacks,
            int enemyDir,
            int pendingEnemyDir,
            int enemyDirSwitchCountdown,
            boolean weaponExecute,
            int hitTick,
            ExecutionStyle executionStyle,
            int variantSeed,
            boolean woundOnly,
            boolean inPlaceCharge
    ) {
        public float balanceRatio() {
            if (maxBalance <= 0.0f) {
                return 0.0f;
            }
            return Math.max(-1.0f, Math.min(1.0f, balance / maxBalance));
        }
    }

    private static final Map<Integer, SessionSnapshot> SESSIONS_BY_ENTITY = new ConcurrentHashMap<>();

    private static ExecutionState lastLocalState = ExecutionState.IDLE;
    private static boolean hitstopTriggeredForFinisher = false;
    private static int hitstopTicksRemaining = 0;
    private static float hitstopFreezeTick = -1.0f;
    private static int impactFlashTicksRemaining = 0;
    private static float impactFlashStrength = 1.0f;
    private static int katanaParryWindowTicks = 0;
    private static int katanaParryMaxWindowTicks = 6;
    private static int katanaParryCooldownTicks = 0;
    private static int katanaParryMaxCooldownTicks = 120;

    private ClientExecutionCache() {
    }

    public static void handleSyncPacket(S2CSyncSessionPacket pkt) {
        SessionSnapshot snapshot = new SessionSnapshot(
                pkt.isActive(),
                pkt.getInitiatorId(),
                pkt.getTargetId(),
                pkt.getState(),
                pkt.getStateTicks(),
                pkt.getMaxStateTicks(),
                pkt.getProgress(),
                pkt.getBalance(),
                pkt.getMaxBalance(),
                pkt.getDebuffStacks(),
                pkt.getEnemyDir(),
                pkt.getPendingEnemyDir(),
                pkt.getEnemyDirSwitchCountdown(),
                pkt.isWeaponExecute(),
                pkt.hitTick(),
                pkt.getExecutionStyle(),
                pkt.getVariantSeed(),
                pkt.isWoundOnly(),
                pkt.isInPlaceCharge()
        );

        if (!pkt.isActive() || pkt.getState() == ExecutionState.IDLE) {
            SESSIONS_BY_ENTITY.remove(pkt.getInitiatorId());
            SESSIONS_BY_ENTITY.remove(pkt.getTargetId());
        } else {
            SESSIONS_BY_ENTITY.put(pkt.getInitiatorId(), snapshot);
            SESSIONS_BY_ENTITY.put(pkt.getTargetId(), snapshot);
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && (mc.player.getId() == pkt.getInitiatorId() || mc.player.getId() == pkt.getTargetId())) {
            onLocalSessionUpdated(snapshot);
        }
    }

    private static void onLocalSessionUpdated(SessionSnapshot snapshot) {
        ExecutionState newState = snapshot.active() ? snapshot.state() : ExecutionState.IDLE;

        if (lastLocalState == ExecutionState.DASHING && newState == ExecutionState.GRAPPLING) {
            ExecutionCameraController.onGrappleLocked();
        } else if (lastLocalState != ExecutionState.IDLE && newState == ExecutionState.IDLE) {
            ExecutionCameraController.onExecutionEnded();
            hitstopTriggeredForFinisher = false;
            hitstopFreezeTick = -1.0f;
        }

        if (newState != ExecutionState.EXECUTING) {
            hitstopTriggeredForFinisher = false;
            hitstopFreezeTick = -1.0f;
        }

        lastLocalState = newState;
    }

    /**
     * Triggers a lighter mid-combo hitstop & micro-shake for two-beat finishers (e.g. dagger rib stab).
     */
    public static void triggerSubImpact(float intensity) {
        SessionSnapshot local = getLocalSession();
        if (ExecutionClientConfig.ENABLE_FINISHER_HITSTOP.get()) {
            hitstopTicksRemaining = Math.max(hitstopTicksRemaining, 2);
            if (local != null) {
                hitstopFreezeTick = local.stateTicks();
            }
        }
        impactFlashTicksRemaining = Math.max(impactFlashTicksRemaining, 2);
        impactFlashStrength = Math.max(impactFlashStrength, 0.45f * intensity);
        ExecutionCameraController.addTrauma(0.50f * intensity);
    }

    public static void triggerFinisherImpact() {
        if (hitstopTriggeredForFinisher) {
            return;
        }
        hitstopTriggeredForFinisher = true;
        SessionSnapshot local = getLocalSession();
        if (ExecutionClientConfig.ENABLE_FINISHER_HITSTOP.get()) {
            hitstopTicksRemaining = 4;
            hitstopFreezeTick = local != null ? Math.max(1.0f, local.hitTick()) : -1.0f;
        }
        impactFlashTicksRemaining = 3;
        impactFlashStrength = 1.0f;
        ExecutionCameraController.onFinisherImpact();
    }

    public static void tick() {
        if (hitstopTicksRemaining > 0) {
            hitstopTicksRemaining--;
            if (hitstopTicksRemaining == 0) {
                hitstopFreezeTick = -1.0f;
            }
        }
        if (impactFlashTicksRemaining > 0) {
            impactFlashTicksRemaining--;
        }
        if (katanaParryWindowTicks > 0) {
            katanaParryWindowTicks--;
        }
        if (katanaParryCooldownTicks > 0) {
            katanaParryCooldownTicks--;
        }
    }

    public static void onKatanaParryStart(int windowTicks) {
        katanaParryMaxWindowTicks = Math.max(1, windowTicks);
        katanaParryWindowTicks = katanaParryMaxWindowTicks;
    }

    public static void onKatanaParrySuccess(int successCooldownTicks) {
        katanaParryWindowTicks = 0;
        if (successCooldownTicks > 0) {
            katanaParryMaxCooldownTicks = successCooldownTicks;
            katanaParryCooldownTicks = successCooldownTicks;
        }
    }

    public static void onKatanaParryFail(int failCooldownTicks) {
        katanaParryWindowTicks = 0;
        if (failCooldownTicks > 0) {
            katanaParryMaxCooldownTicks = failCooldownTicks;
            katanaParryCooldownTicks = failCooldownTicks;
        }
    }

    public static int getKatanaParryWindowTicks() {
        return katanaParryWindowTicks;
    }

    public static int getKatanaParryMaxWindowTicks() {
        return katanaParryMaxWindowTicks;
    }

    public static int getKatanaParryCooldownTicks() {
        return katanaParryCooldownTicks;
    }

    public static int getKatanaParryMaxCooldownTicks() {
        return katanaParryMaxCooldownTicks;
    }

    public static Collection<SessionSnapshot> getActiveSessions() {
        Map<Integer, SessionSnapshot> uniqueByInitiator = new HashMap<>();
        for (SessionSnapshot s : SESSIONS_BY_ENTITY.values()) {
            if (s.active()) {
                uniqueByInitiator.putIfAbsent(s.initiatorId(), s);
            }
        }
        return uniqueByInitiator.values();
    }

    @Nullable
    public static SessionSnapshot getSession(int entityId) {
        return SESSIONS_BY_ENTITY.get(entityId);
    }

    @Nullable
    public static SessionSnapshot getLocalSession() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return null;
        }
        return SESSIONS_BY_ENTITY.get(mc.player.getId());
    }

    public static ExecutionState getLocalState() {
        SessionSnapshot session = getLocalSession();
        return (session != null && session.active()) ? session.state() : ExecutionState.IDLE;
    }

    public static boolean isLocalPlayerInvolved() {
        return getLocalState().isActive();
    }

    public static boolean isLocalPlayerInitiator() {
        Minecraft mc = Minecraft.getInstance();
        SessionSnapshot session = getLocalSession();
        return mc.player != null && session != null && session.active() && session.initiatorId() == mc.player.getId();
    }

    public static boolean isLocalPlayerUnawareChargeTarget() {
        Minecraft mc = Minecraft.getInstance();
        SessionSnapshot session = getLocalSession();
        return mc.player != null
                && session != null
                && session.active()
                && session.inPlaceCharge()
                && session.state() == ExecutionState.GRAPPLING
                && session.targetId() == mc.player.getId();
    }

    public static boolean isHitstopActive() {
        return hitstopTicksRemaining > 0;
    }

    public static float getHitstopFreezeTick(float defaultTick) {
        return hitstopFreezeTick >= 0.0f ? hitstopFreezeTick : defaultTick;
    }

    public static int getImpactFlashTicksRemaining() {
        return impactFlashTicksRemaining;
    }

    public static float getImpactFlashStrength() {
        return impactFlashStrength;
    }

    @Nullable
    public static Entity getEntity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getEntity(entityId) : null;
    }

    public static void clear() {
        SESSIONS_BY_ENTITY.clear();
        lastLocalState = ExecutionState.IDLE;
        hitstopTriggeredForFinisher = false;
        hitstopTicksRemaining = 0;
        hitstopFreezeTick = -1.0f;
        impactFlashTicksRemaining = 0;
        impactFlashStrength = 1.0f;
        katanaParryWindowTicks = 0;
        katanaParryCooldownTicks = 0;
        PlayerAnimatorCompat.clear();
        ExecutionCameraController.reset();
        ExecutionVfxRenderer.clear();
        ExecutionHudOverlay.reset();
        ExecutionKeybinds.reset();
        ExecutionInputBlocker.reset();
        ExecutionRenderEvents.clearStack();
    }
}
