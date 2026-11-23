package com.chokehold.client;

import com.chokehold.common.network.S2CSyncSessionPacket;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.config.ExecutionClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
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
            boolean weaponExecute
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
    private static int lastLocalEnemyDir = 0;
    private static boolean hitstopTriggeredForFinisher = false;
    private static int hitstopTicksRemaining = 0;
    private static int impactFlashTicksRemaining = 0;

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
                pkt.isWeaponExecute()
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
        }

        if (newState != ExecutionState.GRAPPLING) {
            lastLocalEnemyDir = 0;
        } else {
            lastLocalEnemyDir = snapshot.enemyDir();
        }

        if (newState == ExecutionState.EXECUTING && snapshot.stateTicks() >= 18 && !hitstopTriggeredForFinisher) {
            triggerFinisherImpact();
        } else if (newState != ExecutionState.EXECUTING) {
            hitstopTriggeredForFinisher = false;
        }

        lastLocalState = newState;
    }

    public static void triggerFinisherImpact() {
        if (hitstopTriggeredForFinisher) {
            return;
        }
        hitstopTriggeredForFinisher = true;
        if (ExecutionClientConfig.ENABLE_FINISHER_HITSTOP.get()) {
            hitstopTicksRemaining = 3;
        }
        impactFlashTicksRemaining = 3;
        ExecutionCameraController.onFinisherImpact();
    }

    public static void tick() {
        if (hitstopTicksRemaining > 0) {
            hitstopTicksRemaining--;
        }
        if (impactFlashTicksRemaining > 0) {
            impactFlashTicksRemaining--;
        }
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

    public static boolean isHitstopActive() {
        return hitstopTicksRemaining > 0;
    }

    public static int getImpactFlashTicksRemaining() {
        return impactFlashTicksRemaining;
    }

    @Nullable
    public static Entity getEntity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getEntity(entityId) : null;
    }

    public static void clear() {
        SESSIONS_BY_ENTITY.clear();
        lastLocalState = ExecutionState.IDLE;
        lastLocalEnemyDir = 0;
        hitstopTriggeredForFinisher = false;
        hitstopTicksRemaining = 0;
        impactFlashTicksRemaining = 0;
        ExecutionCameraController.reset();
    }
}
