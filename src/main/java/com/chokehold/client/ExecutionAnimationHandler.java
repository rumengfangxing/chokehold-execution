package com.chokehold.client;

import com.chokehold.common.state.ExecutionState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public final class ExecutionAnimationHandler {
    private ExecutionAnimationHandler() {
    }

    public static void applyExecutionPose(HumanoidModel<?> model, LivingEntity entity, float ageInTicks) {
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || session.state() == ExecutionState.IDLE) {
            return;
        }

        boolean isInitiator = entity.getId() == session.initiatorId();
        boolean isTarget = entity.getId() == session.targetId();
        if (!isInitiator && !isTarget) {
            return;
        }

        float partialTick = Minecraft.getInstance().getFrameTime();
        float animTicks = session.stateTicks() + partialTick;
        if (session.state() == ExecutionState.EXECUTING && ClientExecutionCache.isHitstopActive()) {
            animTicks = 18.0f;
        }

        if (isInitiator) {
            applyInitiatorPose(model, session, animTicks, ageInTicks);
        } else {
            applyTargetPose(model, session, animTicks, ageInTicks);
        }

        model.hat.copyFrom(model.head);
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
                model.rightArm.xRot = swing;
                model.leftArm.xRot = swing * 0.9f;
            }
            case GRAPPLING -> {
                float balanceRatio = session.balanceRatio();
                float struggle = Mth.sin(ageInTicks * 0.75f) * 0.08f;
                float twist = balanceRatio * 0.32f + struggle;

                model.body.xRot = 0.12f;
                model.body.yRot = twist * 0.6f;
                model.body.zRot = balanceRatio * 0.12f;
                model.head.xRot = 0.10f;
                model.head.yRot = twist * 0.4f;

                // Right arm locks across target's neck; left arm reinforces
                model.rightArm.xRot = -1.45f;
                model.rightArm.yRot = 0.65f + twist * 0.4f;
                model.rightArm.zRot = -0.35f;

                model.leftArm.xRot = -1.25f;
                model.leftArm.yRot = -0.55f + twist * 0.4f;
                model.leftArm.zRot = 0.25f;
            }
            case EXECUTING -> {
                if (session.weaponExecute()) {
                    applyInitiatorWeaponExecute(model, animTicks);
                } else {
                    applyInitiatorNeckSnap(model, animTicks);
                }
            }
            default -> {
            }
        }
    }

    private static void applyInitiatorWeaponExecute(HumanoidModel<?> model, float animTicks) {
        // Left arm holds target steady
        model.leftArm.xRot = -1.35f;
        model.leftArm.yRot = -0.45f;
        model.leftArm.zRot = 0.20f;

        if (animTicks < 12.0f) {
            float t = Mth.clamp(animTicks / 12.0f, 0.0f, 1.0f);
            model.body.yRot = Mth.lerp(t, 0.0f, 0.45f);
            model.rightArm.xRot = Mth.lerp(t, -1.2f, -2.45f);
            model.rightArm.yRot = Mth.lerp(t, 0.2f, -0.35f);
            model.rightArm.zRot = Mth.lerp(t, 0.0f, 0.45f);
        } else if (animTicks < 18.0f) {
            float t = Mth.clamp((animTicks - 12.0f) / 6.0f, 0.0f, 1.0f);
            float ease = t * t;
            model.body.yRot = Mth.lerp(ease, 0.45f, -0.55f);
            model.body.xRot = Mth.lerp(ease, 0.05f, 0.28f);
            model.rightArm.xRot = Mth.lerp(ease, -2.45f, -0.25f);
            model.rightArm.yRot = Mth.lerp(ease, -0.35f, 0.85f);
            model.rightArm.zRot = Mth.lerp(ease, 0.45f, -0.40f);
        } else {
            float t = Mth.clamp((animTicks - 18.0f) / 8.0f, 0.0f, 1.0f);
            model.body.yRot = Mth.lerp(t, -0.55f, 0.0f);
            model.body.xRot = Mth.lerp(t, 0.28f, 0.0f);
            model.rightArm.xRot = Mth.lerp(t, -0.25f, -0.65f);
            model.rightArm.yRot = Mth.lerp(t, 0.85f, 0.10f);
            model.rightArm.zRot = Mth.lerp(t, -0.40f, 0.0f);
        }
    }

    private static void applyInitiatorNeckSnap(HumanoidModel<?> model, float animTicks) {
        if (animTicks < 14.0f) {
            float t = Mth.clamp(animTicks / 14.0f, 0.0f, 1.0f);
            model.body.xRot = 0.12f;
            model.body.yRot = Mth.lerp(t, 0.0f, -0.18f);
            model.rightArm.xRot = -1.75f;
            model.rightArm.yRot = 0.35f;
            model.rightArm.zRot = -0.20f;
            model.leftArm.xRot = -1.75f;
            model.leftArm.yRot = -0.35f;
            model.leftArm.zRot = 0.20f;
        } else if (animTicks < 18.0f) {
            float t = Mth.clamp((animTicks - 14.0f) / 4.0f, 0.0f, 1.0f);
            model.body.yRot = Mth.lerp(t, -0.18f, 0.52f);
            model.rightArm.xRot = -1.65f;
            model.rightArm.yRot = Mth.lerp(t, 0.35f, -0.55f);
            model.rightArm.zRot = Mth.lerp(t, -0.20f, -0.65f);
            model.leftArm.xRot = -1.85f;
            model.leftArm.yRot = Mth.lerp(t, -0.35f, 0.55f);
            model.leftArm.zRot = Mth.lerp(t, 0.20f, 0.65f);
        } else {
            float t = Mth.clamp((animTicks - 18.0f) / 8.0f, 0.0f, 1.0f);
            model.body.yRot = Mth.lerp(t, 0.52f, 0.10f);
            model.rightArm.xRot = Mth.lerp(t, -1.65f, -0.85f);
            model.leftArm.xRot = Mth.lerp(t, -1.85f, -0.85f);
        }
    }

    private static void applyTargetPose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float animTicks,
            float ageInTicks
    ) {
        switch (session.state()) {
            case GRAPPLING -> {
                float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;
                float struggle = Mth.sin(ageInTicks * 0.95f) * 0.22f + dir * 0.25f;

                model.head.xRot = -0.22f;
                model.head.yRot = struggle * 0.85f;
                model.head.zRot = struggle * 0.35f;

                model.body.yRot = struggle * 0.45f;
                model.body.zRot = struggle * 0.15f;

                // Arms raised gripping initiator's lock
                model.rightArm.xRot = -1.25f + Mth.sin(ageInTicks * 0.8f) * 0.15f;
                model.rightArm.yRot = -0.45f;
                model.rightArm.zRot = 0.25f;

                model.leftArm.xRot = -1.25f - Mth.sin(ageInTicks * 0.8f) * 0.15f;
                model.leftArm.yRot = 0.45f;
                model.leftArm.zRot = -0.25f;
            }
            case EXECUTING -> {
                if (animTicks < 18.0f) {
                    model.head.xRot = -0.30f;
                    model.rightArm.xRot = -1.35f;
                    model.leftArm.xRot = -1.35f;
                } else {
                    float t = Mth.clamp((animTicks - 18.0f) / 4.0f, 0.0f, 1.0f);
                    if (session.weaponExecute()) {
                        model.head.xRot = Mth.lerp(t, -0.30f, -0.85f);
                        model.body.xRot = Mth.lerp(t, 0.0f, -0.38f);
                        model.rightArm.xRot = Mth.lerp(t, -1.35f, -0.40f);
                        model.leftArm.xRot = Mth.lerp(t, -1.35f, -0.40f);
                    } else {
                        model.head.yRot = Mth.lerp(t, 0.0f, 1.35f);
                        model.head.zRot = Mth.lerp(t, 0.0f, 0.65f);
                        model.body.yRot = Mth.lerp(t, 0.0f, 0.30f);
                        model.rightArm.xRot = Mth.lerp(t, -1.35f, 0.25f);
                        model.leftArm.xRot = Mth.lerp(t, -1.35f, 0.25f);
                    }
                }
            }
            default -> {
            }
        }
    }
}
