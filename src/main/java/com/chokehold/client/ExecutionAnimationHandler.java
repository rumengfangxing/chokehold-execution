package com.chokehold.client;

import com.chokehold.common.state.ExecutionState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.WeakHashMap;

public final class ExecutionAnimationHandler {
    private static final Set<HumanoidModel<?>> MODIFIED_MODELS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<HierarchicalModel<?>> MODIFIED_HIERARCHICAL_MODELS =
            Collections.newSetFromMap(new WeakHashMap<>());

    private ExecutionAnimationHandler() {
    }

    public static void applyExecutionPose(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || session.state() == ExecutionState.IDLE) {
            resetSharedRotationsIfModified(model);
            return;
        }

        boolean isInitiator = entity.getId() == session.initiatorId();
        boolean isTarget = entity.getId() == session.targetId();
        if (!isInitiator && !isTarget) {
            resetSharedRotationsIfModified(model);
            return;
        }

        MODIFIED_MODELS.add(model);
        model.head.zRot = 0.0f;
        model.body.zRot = 0.0f;
        model.leftLeg.zRot = 0.0f;
        model.rightLeg.zRot = 0.0f;

        if (session.state() == ExecutionState.GRAPPLING || session.state() == ExecutionState.EXECUTING) {
            float yaw = entity.getYRot();
            entity.yBodyRot = yaw;
            entity.yBodyRotO = yaw;
            entity.yHeadRot = yaw;
            entity.yHeadRotO = yaw;
        }

        float partialTick = Minecraft.getInstance().getFrameTime();
        float animTicks = session.stateTicks() + partialTick;
        float hitTick = Math.max(1, session.hitTick());
        if (session.state() == ExecutionState.EXECUTING && ClientExecutionCache.isHitstopActive()) {
            animTicks = hitTick;
        }

        if (isInitiator) {
            applyInitiatorPose(model, session, animTicks, ageInTicks);
        } else {
            applyTargetPose(model, session, animTicks, ageInTicks);
        }

        syncOuterLayers(model);
    }

    private static void syncOuterLayers(HumanoidModel<?> model) {
        model.hat.copyFrom(model.head);
        if (model instanceof PlayerModel<?> playerModel) {
            playerModel.rightSleeve.copyFrom(playerModel.rightArm);
            playerModel.leftSleeve.copyFrom(playerModel.leftArm);
            playerModel.jacket.copyFrom(playerModel.body);
            playerModel.rightPants.copyFrom(playerModel.rightLeg);
            playerModel.leftPants.copyFrom(playerModel.leftLeg);
        }
    }

    private static void resetSharedRotationsIfModified(HumanoidModel<?> model) {
        if (MODIFIED_MODELS.contains(model)) {
            // Vanilla HumanoidModel#setupAnim does not reset zRot on head/body/legs,
            // which would otherwise leak onto all other entities sharing this model instance.
            model.head.zRot = 0.0f;
            model.hat.zRot = 0.0f;
            model.body.zRot = 0.0f;
            model.leftLeg.zRot = 0.0f;
            model.rightLeg.zRot = 0.0f;
            if (model instanceof PlayerModel<?> playerModel) {
                playerModel.jacket.zRot = 0.0f;
                playerModel.leftPants.zRot = 0.0f;
                playerModel.rightPants.zRot = 0.0f;
            }
        }
    }

    private static void applyInitiatorPose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float animTicks,
            float ageInTicks
    ) {
        switch (session.state()) {
            case DASHING -> {
                model.body.xRot = 0.52f;
                model.head.xRot = -0.25f;
                model.rightLeg.xRot = -0.55f;
                model.leftLeg.xRot = 0.55f;
                model.rightArm.xRot = -1.35f;
                model.rightArm.yRot = -0.18f;
                model.rightArm.zRot = 0.15f;
                model.leftArm.xRot = -1.35f;
                model.leftArm.yRot = 0.18f;
                model.leftArm.zRot = -0.15f;
            }
            case WHIFFED -> {
                float t = Mth.clamp(animTicks / 12.0f, 0.0f, 1.0f);
                float swing = Mth.lerp(t, -1.2f, 0.35f);
                float sway = Mth.sin(t * Mth.PI) * 0.25f;
                model.body.xRot = 0.30f * (1.0f - t * 0.5f);
                model.body.yRot = sway;
                model.rightLeg.xRot = Mth.lerp(t, -0.35f, 0.15f);
                model.leftLeg.xRot = Mth.lerp(t, 0.35f, -0.10f);
                model.rightArm.xRot = swing;
                model.leftArm.xRot = swing * 0.9f;
            }
            case GRAPPLING -> {
                float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
                float balanceRatio = session.balanceRatio();
                float struggle = Mth.sin(ageInTicks * 0.75f) * (0.08f - 0.03f * progress);
                float twist = balanceRatio * 0.32f + struggle;

                model.body.xRot = 0.10f + 0.16f * progress;
                model.body.yRot = twist * 0.6f;
                model.body.zRot = balanceRatio * 0.12f;
                model.head.xRot = 0.10f + 0.08f * progress;
                model.head.yRot = twist * 0.4f;

                model.leftLeg.xRot = -0.22f - 0.18f * progress + balanceRatio * 0.12f;
                model.leftLeg.zRot = -0.12f;
                model.rightLeg.xRot = 0.24f + 0.16f * progress - balanceRatio * 0.12f;
                model.rightLeg.zRot = 0.12f;

                // Right arm locks across target's neck; left arm reinforces
                model.rightArm.xRot = -1.45f - 0.10f * progress;
                model.rightArm.yRot = 0.65f + twist * 0.4f;
                model.rightArm.zRot = -0.35f;

                model.leftArm.xRot = -1.25f - 0.10f * progress;
                model.leftArm.yRot = -0.55f + twist * 0.4f;
                model.leftArm.zRot = 0.25f;
            }
            case EXECUTING -> {
                float hitTick = Math.max(1, session.hitTick());
                float maxTicks = Math.max(hitTick + 1.0f, session.maxStateTicks());
                if (session.weaponExecute()) {
                    applyInitiatorWeaponExecute(model, animTicks, hitTick, maxTicks);
                } else {
                    applyInitiatorNeckSnap(model, animTicks, hitTick, maxTicks);
                }
            }
            default -> {
            }
        }
    }

    private static void applyInitiatorWeaponExecute(HumanoidModel<?> model, float animTicks, float hitTick, float maxTicks) {
        float windupEnd = hitTick * 0.65f;
        if (animTicks < windupEnd) {
            float t = Mth.clamp(animTicks / Math.max(1.0f, windupEnd), 0.0f, 1.0f);
            float e = easeInOutQuad(t);
            model.body.yRot = Mth.lerp(e, 0.0f, 0.52f);
            model.body.xRot = Mth.lerp(e, 0.12f, -0.05f);
            model.rightLeg.xRot = Mth.lerp(e, 0.20f, 0.38f);
            model.leftLeg.xRot = Mth.lerp(e, -0.20f, -0.32f);
            model.rightLeg.zRot = 0.15f;
            model.leftLeg.zRot = -0.15f;
            model.rightArm.xRot = Mth.lerp(e, -1.20f, -2.55f);
            model.rightArm.yRot = Mth.lerp(e, 0.20f, -0.40f);
            model.rightArm.zRot = Mth.lerp(e, 0.0f, 0.50f);
            model.leftArm.xRot = -1.35f;
            model.leftArm.yRot = -0.45f;
            model.leftArm.zRot = 0.20f;
        } else if (animTicks < hitTick) {
            float t = Mth.clamp((animTicks - windupEnd) / Math.max(1.0f, hitTick - windupEnd), 0.0f, 1.0f);
            float e = easeInQuart(t);
            model.body.yRot = Mth.lerp(e, 0.52f, -0.62f);
            model.body.xRot = Mth.lerp(e, -0.05f, 0.34f);
            model.rightLeg.xRot = Mth.lerp(e, 0.38f, -0.32f);
            model.leftLeg.xRot = Mth.lerp(e, -0.32f, 0.36f);
            model.rightLeg.zRot = 0.15f;
            model.leftLeg.zRot = -0.15f;
            model.rightArm.xRot = Mth.lerp(e, -2.55f, -0.20f);
            model.rightArm.yRot = Mth.lerp(e, -0.40f, 0.90f);
            model.rightArm.zRot = Mth.lerp(e, 0.50f, -0.45f);
            model.leftArm.xRot = -1.35f;
            model.leftArm.yRot = -0.45f;
            model.leftArm.zRot = 0.20f;
        } else {
            float postT = Mth.clamp((animTicks - hitTick) / Math.max(1.0f, maxTicks - hitTick), 0.0f, 1.0f);
            float recover = postT <= 0.25f ? 0.0f : easeOutCubic((postT - 0.25f) / 0.75f);
            model.body.yRot = Mth.lerp(recover, -0.62f, 0.0f);
            model.body.xRot = Mth.lerp(recover, 0.34f, 0.0f);
            model.rightLeg.xRot = Mth.lerp(recover, -0.32f, 0.08f);
            model.leftLeg.xRot = Mth.lerp(recover, 0.36f, -0.08f);
            model.rightLeg.zRot = Mth.lerp(recover, 0.15f, 0.03f);
            model.leftLeg.zRot = Mth.lerp(recover, -0.15f, -0.03f);
            model.rightArm.xRot = Mth.lerp(recover, -0.20f, -0.55f);
            model.rightArm.yRot = Mth.lerp(recover, 0.90f, 0.08f);
            model.rightArm.zRot = Mth.lerp(recover, -0.45f, 0.0f);
            model.leftArm.xRot = Mth.lerp(recover, -1.35f, -0.45f);
            model.leftArm.yRot = Mth.lerp(recover, -0.45f, 0.0f);
            model.leftArm.zRot = Mth.lerp(recover, 0.20f, 0.0f);
        }
    }

    private static void applyInitiatorNeckSnap(HumanoidModel<?> model, float animTicks, float hitTick, float maxTicks) {
        float grabEnd = hitTick * 0.75f;
        if (animTicks < grabEnd) {
            float t = Mth.clamp(animTicks / Math.max(1.0f, grabEnd), 0.0f, 1.0f);
            float e = easeInCubic(t);
            model.body.xRot = Mth.lerp(e, 0.14f, 0.24f);
            model.body.yRot = Mth.lerp(e, 0.0f, -0.24f);
            model.rightLeg.xRot = Mth.lerp(e, 0.20f, 0.35f);
            model.leftLeg.xRot = Mth.lerp(e, -0.20f, -0.38f);
            model.rightLeg.zRot = 0.14f;
            model.leftLeg.zRot = -0.14f;
            model.rightArm.xRot = Mth.lerp(e, -1.55f, -1.80f);
            model.rightArm.yRot = 0.35f;
            model.rightArm.zRot = -0.20f;
            model.leftArm.xRot = Mth.lerp(e, -1.55f, -1.80f);
            model.leftArm.yRot = -0.35f;
            model.leftArm.zRot = 0.20f;
        } else if (animTicks < hitTick) {
            float t = Mth.clamp((animTicks - grabEnd) / Math.max(1.0f, hitTick - grabEnd), 0.0f, 1.0f);
            float e = easeInQuart(t);
            model.body.xRot = Mth.lerp(e, 0.24f, 0.06f);
            model.body.yRot = Mth.lerp(e, -0.32f, 0.85f);
            model.body.zRot = Mth.lerp(e, -0.06f, 0.22f);
            model.head.yRot = Mth.lerp(e, 0.0f, 0.35f);
            model.rightLeg.xRot = 0.42f;
            model.leftLeg.xRot = -0.45f;
            model.rightLeg.zRot = 0.20f;
            model.leftLeg.zRot = -0.20f;
            model.rightArm.xRot = Mth.lerp(e, -1.80f, -1.45f);
            model.rightArm.yRot = Mth.lerp(e, 0.42f, -0.85f);
            model.rightArm.zRot = Mth.lerp(e, -0.25f, -0.95f);
            model.leftArm.xRot = Mth.lerp(e, -1.80f, -2.05f);
            model.leftArm.yRot = Mth.lerp(e, -0.42f, 0.80f);
            model.leftArm.zRot = Mth.lerp(e, 0.25f, 0.95f);
        } else {
            float postT = Mth.clamp((animTicks - hitTick) / Math.max(1.0f, maxTicks - hitTick), 0.0f, 1.0f);
            float recover = postT <= 0.22f ? 0.0f : easeOutCubic((postT - 0.22f) / 0.78f);
            model.body.xRot = Mth.lerp(recover, 0.06f, 0.16f);
            model.body.yRot = Mth.lerp(recover, 0.85f, 0.12f);
            model.body.zRot = Mth.lerp(recover, 0.22f, 0.0f);
            model.head.yRot = Mth.lerp(recover, 0.35f, 0.0f);
            model.rightLeg.xRot = Mth.lerp(recover, 0.42f, 0.18f);
            model.leftLeg.xRot = Mth.lerp(recover, -0.45f, -0.18f);
            model.rightLeg.zRot = Mth.lerp(recover, 0.20f, 0.08f);
            model.leftLeg.zRot = Mth.lerp(recover, -0.20f, -0.08f);
            model.rightArm.xRot = Mth.lerp(recover, -1.45f, -0.65f);
            model.rightArm.yRot = Mth.lerp(recover, -0.85f, 0.08f);
            model.rightArm.zRot = Mth.lerp(recover, -0.95f, 0.08f);
            model.leftArm.xRot = Mth.lerp(recover, -2.05f, -0.65f);
            model.leftArm.yRot = Mth.lerp(recover, 0.80f, -0.08f);
            model.leftArm.zRot = Mth.lerp(recover, 0.95f, -0.08f);
        }
    }

    private static void applyTargetPose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float animTicks,
            float ageInTicks
    ) {
        switch (session.state()) {
            case GRAPPLING -> applyTargetGrapplePose(model, session, ageInTicks);
            case EXECUTING -> {
                float hitTick = Math.max(1, session.hitTick());
                if (animTicks < hitTick) {
                    model.head.xRot = -0.38f;
                    model.body.xRot = 0.15f;
                    model.rightArm.xRot = -1.25f;
                    model.leftArm.xRot = -1.25f;
                    model.rightLeg.xRot = 0.50f;
                    model.leftLeg.xRot = -0.45f;
                    model.rightLeg.zRot = 0.16f;
                    model.leftLeg.zRot = -0.16f;
                } else {
                    float t = easeOutCubic(Mth.clamp((animTicks - hitTick) / 5.0f, 0.0f, 1.0f));
                    if (session.weaponExecute()) {
                        model.head.xRot = Mth.lerp(t, -0.38f, -0.95f);
                        model.body.xRot = Mth.lerp(t, 0.15f, -0.42f);
                        model.rightArm.xRot = Mth.lerp(t, -1.25f, 0.30f);
                        model.leftArm.xRot = Mth.lerp(t, -1.25f, 0.30f);
                        model.rightLeg.xRot = Mth.lerp(t, 0.50f, 0.70f);
                        model.leftLeg.xRot = Mth.lerp(t, -0.45f, 0.65f);
                    } else {
                        model.head.yRot = Mth.lerp(t, 0.0f, 1.40f);
                        model.head.zRot = Mth.lerp(t, 0.0f, 0.72f);
                        model.body.yRot = Mth.lerp(t, 0.0f, 0.35f);
                        model.rightArm.xRot = Mth.lerp(t, -1.25f, 0.30f);
                        model.leftArm.xRot = Mth.lerp(t, -1.25f, 0.30f);
                        model.rightLeg.xRot = Mth.lerp(t, 0.50f, 0.65f);
                        model.leftLeg.xRot = Mth.lerp(t, -0.45f, 0.55f);
                    }
                }
            }
            default -> {
            }
        }
    }

    private static void applyTargetGrapplePose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float ageInTicks
    ) {
        float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
        float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;

        if (progress < 0.33f) {
            // Stage 1: Initial Lock & Resist — braced stance, high-energy struggle, arms clawing forearm
            float s = progress / 0.33f;
            float struggle = Mth.sin(ageInTicks * 1.05f) * 0.24f + dir * 0.25f;
            float armJitter = Mth.sin(ageInTicks * 0.95f) * 0.18f;

            model.head.xRot = -0.18f - 0.08f * s;
            model.head.yRot = struggle * 0.85f;
            model.head.zRot = struggle * 0.35f;

            model.body.xRot = 0.05f * s;
            model.body.yRot = struggle * 0.45f;
            model.body.zRot = struggle * 0.16f;

            model.rightLeg.xRot = 0.22f;
            model.leftLeg.xRot = -0.22f;
            model.rightLeg.zRot = 0.12f;
            model.leftLeg.zRot = -0.12f;

            model.rightArm.xRot = -1.35f + armJitter;
            model.rightArm.yRot = -0.45f;
            model.rightArm.zRot = 0.25f;

            model.leftArm.xRot = -1.35f - armJitter;
            model.leftArm.yRot = 0.45f;
            model.leftArm.zRot = -0.25f;
        } else if (progress < 0.66f) {
            // Stage 2: Weakening & Gasping — head tilts back, slower heavier sway, arms dropping
            float s = (progress - 0.33f) / 0.33f;
            float struggle = Mth.sin(ageInTicks * 0.65f) * 0.18f + dir * 0.22f;
            float armJitter = Mth.sin(ageInTicks * 0.60f) * 0.12f;

            model.head.xRot = Mth.lerp(s, -0.26f, -0.48f);
            model.head.yRot = struggle * 0.65f;
            model.head.zRot = struggle * 0.28f;

            model.body.xRot = Mth.lerp(s, 0.05f, 0.16f);
            model.body.yRot = struggle * 0.35f;
            model.body.zRot = struggle * 0.14f;

            model.rightLeg.xRot = Mth.lerp(s, 0.22f, 0.36f);
            model.leftLeg.xRot = Mth.lerp(s, -0.22f, -0.34f);
            model.rightLeg.zRot = 0.14f;
            model.leftLeg.zRot = -0.14f;

            model.rightArm.xRot = Mth.lerp(s, -1.30f, -0.95f) + armJitter;
            model.rightArm.yRot = -0.35f;
            model.rightArm.zRot = 0.22f;

            model.leftArm.xRot = Mth.lerp(s, -1.30f, -0.85f) - armJitter;
            model.leftArm.yRot = 0.35f;
            model.leftArm.zRot = -0.22f;
        } else {
            // Stage 3: Knees Buckling & Desperate Clawing — legs buckle, torso slumps, asymmetric weak flail
            float s = (progress - 0.66f) / 0.34f;
            float weakFlail = Mth.sin(ageInTicks * 0.48f) * 0.16f;

            model.head.xRot = Mth.lerp(s, -0.48f, -0.62f);
            model.head.yRot = dir * 0.20f + weakFlail * 0.8f;
            model.head.zRot = dir * 0.18f;

            model.body.xRot = Mth.lerp(s, 0.16f, 0.32f);
            model.body.yRot = dir * 0.18f + weakFlail * 0.4f;
            model.body.zRot = dir * 0.12f;

            model.rightLeg.xRot = Mth.lerp(s, 0.36f, 0.62f);
            model.leftLeg.xRot = Mth.lerp(s, -0.34f, -0.52f);
            model.rightLeg.zRot = 0.18f;
            model.leftLeg.zRot = -0.18f;

            model.rightArm.xRot = Mth.lerp(s, -0.95f, -0.75f) + weakFlail;
            model.rightArm.yRot = -0.25f;
            model.rightArm.zRot = 0.18f;

            model.leftArm.xRot = Mth.lerp(s, -0.85f, -0.20f);
            model.leftArm.yRot = 0.15f;
            model.leftArm.zRot = -0.12f;
        }
    }

    private static float easeInCubic(float t) {
        return t * t * t;
    }

    private static float easeInQuart(float t) {
        return t * t * t * t;
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private static float easeInOutQuad(float t) {
        return t < 0.5f ? 2.0f * t * t : 1.0f - ((-2.0f * t + 2.0f) * (-2.0f * t + 2.0f)) * 0.5f;
    }

    /**
     * Drives head struggle and finisher neck-snap on HierarchicalModel mobs (e.g., IllagerModel).
     */
    public static void applyHierarchicalPose(HierarchicalModel<?> model, LivingEntity entity, float ageInTicks) {
        ModelPart head = findHeadPart(model);
        if (head == null) {
            return;
        }

        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || session.state() == ExecutionState.IDLE
                || entity.getId() != session.targetId()) {
            if (MODIFIED_HIERARCHICAL_MODELS.contains(model)) {
                head.zRot = 0.0f;
            }
            return;
        }

        MODIFIED_HIERARCHICAL_MODELS.add(model);
        head.zRot = 0.0f;

        float partialTick = Minecraft.getInstance().getFrameTime();
        float animTicks = session.stateTicks() + partialTick;
        float hitTick = Math.max(1, session.hitTick());
        if (session.state() == ExecutionState.EXECUTING && ClientExecutionCache.isHitstopActive()) {
            animTicks = hitTick;
        }

        if (session.state() == ExecutionState.GRAPPLING) {
            float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
            float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;
            float freq = progress < 0.33f ? 1.05f : (progress < 0.66f ? 0.72f : 0.45f);
            float struggle = Mth.sin(ageInTicks * freq) * 0.25f + dir * 0.22f;
            head.xRot = -0.25f - 0.22f * progress;
            head.yRot = struggle * 0.75f;
            head.zRot = struggle * 0.25f;
        } else if (session.state() == ExecutionState.EXECUTING) {
            if (animTicks < hitTick) {
                head.xRot = -0.45f;
            } else {
                float t = easeOutCubic(Mth.clamp((animTicks - hitTick) / 4.0f, 0.0f, 1.0f));
                if (session.weaponExecute()) {
                    head.xRot = Mth.lerp(t, -0.45f, -0.95f);
                } else {
                    head.yRot = Mth.lerp(t, 0.0f, 1.25f);
                    head.zRot = Mth.lerp(t, 0.0f, 0.55f);
                }
            }
        }
    }

    private static ModelPart findHeadPart(HierarchicalModel<?> model) {
        try {
            ModelPart root = model.root();
            return root.hasChild("head") ? root.getChild("head") : null;
        } catch (NoSuchElementException ignored) {
            return null;
        }
    }
}
