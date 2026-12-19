package com.chokehold.client;

import com.chokehold.client.anim.ExecutionAnimationRegistry;
import com.chokehold.client.anim.ExecutionClip;
import com.chokehold.client.anim.PoseTransform;
import com.chokehold.client.compat.PlayerAnimatorCompat;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;

import java.util.Collections;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Drives execution poses via the custom JSON keyframe pipeline (ExecutionClip)
 * with weapon-specific grapple holds, Katana in-place iai crouch, smooth cross-fade blending,
 * and automatic yield to KosmX's playerAnimator when a Blockbench/GeckoLib player_animation JSON is active.
 */
public final class ExecutionAnimationHandler {
    private static final float TRANSITION_BLEND_TICKS = 3.0f;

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

        // During Katana in-place iai charge, the target is free and unaware — do not alter target pose
        if (isTarget && session.inPlaceCharge() && session.state() == ExecutionState.GRAPPLING) {
            resetSharedRotationsIfModified(model);
            return;
        }

        // Yield initiator bones to playerAnimator when a Blockbench/GeckoLib player_animation is active
        if (isInitiator && PlayerAnimatorCompat.isPlayingFor(entity)) {
            resetSharedRotationsIfModified(model);
            if (session.state() == ExecutionState.GRAPPLING || session.state() == ExecutionState.EXECUTING) {
                float yaw = entity.getYRot();
                entity.yBodyRot = yaw;
                entity.yBodyRotO = yaw;
                entity.yHeadRot = yaw;
                entity.yHeadRotO = yaw;
            }
            return;
        }

        MODIFIED_MODELS.add(model);
        resetVanillaPivots(model);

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
            animTicks = ClientExecutionCache.getHitstopFreezeTick(hitTick);
        }

        if (session.state() == ExecutionState.EXECUTING) {
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(
                    session.executionStyle(), session.variantSeed(), session.woundOnly());
            if (clip != null) {
                float clipTick = clip.mapRuntimeTick(animTicks, hitTick, session.maxStateTicks());
                float blend = Mth.clamp(animTicks / TRANSITION_BLEND_TICKS, 0.0f, 1.0f);
                if (blend < 0.999f) {
                    if (!session.inPlaceCharge()) {
                        if (isInitiator) {
                            applyInitiatorGrapplePose(model, session, ageInTicks);
                        } else {
                            applyTargetGrapplePose(model, session, ageInTicks);
                        }
                    } else if (isInitiator) {
                        applyInitiatorGrapplePose(model, session, ageInTicks);
                    }
                    applyClipBonesBlended(model, clip, isInitiator, clipTick, easeOutCubic(blend));
                } else {
                    applyClipBonesBlended(model, clip, isInitiator, clipTick, 1.0f);
                }
                syncOuterLayers(model);
                return;
            }
        }

        if (isInitiator) {
            applyInitiatorProceduralPose(model, session, animTicks, ageInTicks);
        } else {
            applyTargetProceduralPose(model, session, animTicks, ageInTicks);
        }

        syncOuterLayers(model);
    }

    private static void applyClipBonesBlended(
            HumanoidModel<?> model,
            ExecutionClip clip,
            boolean isInitiator,
            float clipTick,
            float blend
    ) {
        applyBone(model.head, isInitiator ? clip.sampleInitiatorBone("head", clipTick) : clip.sampleTargetBone("head", clipTick), blend);
        applyBone(model.body, isInitiator ? clip.sampleInitiatorBone("body", clipTick) : clip.sampleTargetBone("body", clipTick), blend);
        applyBone(model.rightArm, isInitiator ? clip.sampleInitiatorBone("rightArm", clipTick) : clip.sampleTargetBone("rightArm", clipTick), blend);
        applyBone(model.leftArm, isInitiator ? clip.sampleInitiatorBone("leftArm", clipTick) : clip.sampleTargetBone("leftArm", clipTick), blend);
        applyBone(model.rightLeg, isInitiator ? clip.sampleInitiatorBone("rightLeg", clipTick) : clip.sampleTargetBone("rightLeg", clipTick), blend);
        applyBone(model.leftLeg, isInitiator ? clip.sampleInitiatorBone("leftLeg", clipTick) : clip.sampleTargetBone("leftLeg", clipTick), blend);
    }

    private static void applyBone(ModelPart part, PoseTransform tf, float blend) {
        if (tf == null) {
            return;
        }
        if (blend >= 0.999f) {
            part.xRot = tf.rotX();
            part.yRot = tf.rotY();
            part.zRot = tf.rotZ();
        } else {
            part.xRot = Mth.lerp(blend, part.xRot, tf.rotX());
            part.yRot = Mth.lerp(blend, part.yRot, tf.rotY());
            part.zRot = Mth.lerp(blend, part.zRot, tf.rotZ());
        }
        if (Math.abs(tf.posX()) > 1e-4f || Math.abs(tf.posY()) > 1e-4f || Math.abs(tf.posZ()) > 1e-4f) {
            part.x += tf.posX() * blend;
            part.y += tf.posY() * blend;
            part.z += tf.posZ() * blend;
        }
    }

    private static void resetVanillaPivots(HumanoidModel<?> model) {
        model.head.setPos(0.0f, 0.0f, 0.0f);
        model.body.setPos(0.0f, 0.0f, 0.0f);
        model.rightArm.setPos(-5.0f, 2.0f, 0.0f);
        model.leftArm.setPos(5.0f, 2.0f, 0.0f);
        model.rightLeg.setPos(-1.9f, 12.0f, 0.0f);
        model.leftLeg.setPos(1.9f, 12.0f, 0.0f);
        model.head.zRot = 0.0f;
        model.body.zRot = 0.0f;
        model.leftLeg.zRot = 0.0f;
        model.rightLeg.zRot = 0.0f;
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

    private static void restorePartPivot(ModelPart part) {
        var init = part.getInitialPose();
        part.setPos(init.x, init.y, init.z);
        part.zRot = 0.0f;
    }

    private static void resetSharedRotationsIfModified(HumanoidModel<?> model) {
        if (MODIFIED_MODELS.remove(model)) {
            restorePartPivot(model.head);
            restorePartPivot(model.hat);
            restorePartPivot(model.body);
            restorePartPivot(model.rightArm);
            restorePartPivot(model.leftArm);
            restorePartPivot(model.leftLeg);
            restorePartPivot(model.rightLeg);
            if (model instanceof PlayerModel<?> playerModel) {
                restorePartPivot(playerModel.jacket);
                restorePartPivot(playerModel.rightSleeve);
                restorePartPivot(playerModel.leftSleeve);
                restorePartPivot(playerModel.leftPants);
                restorePartPivot(playerModel.rightPants);
            }
        }
    }

    private static void applyInitiatorProceduralPose(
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
            case GRAPPLING -> applyInitiatorGrapplePose(model, session, ageInTicks);
            default -> {
            }
        }
    }

    /**
     * Weapon-specific grappling hold poses (plus Katana coiled in-place iai draw stance).
     */
    private static void applyInitiatorGrapplePose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float ageInTicks
    ) {
        float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
        ExecutionStyle style = session.executionStyle() != null ? session.executionStyle() : ExecutionStyle.UNARMED;

        // Katana in-place stealth iai crouch (deep coiled stance, left hand on saya, right hand on tsuka)
        if (session.inPlaceCharge() || style == ExecutionStyle.KATANA) {
            float breath = Mth.sin(ageInTicks * 0.35f) * 0.02f;
            float dropY = 2.6f + 1.2f * progress;
            model.body.y += dropY;
            model.head.y += dropY;
            model.rightArm.y += dropY;
            model.leftArm.y += dropY;

            model.body.xRot = 0.42f + 0.16f * progress + breath;
            model.body.yRot = -0.42f - 0.14f * progress;
            model.body.zRot = -0.08f;
            model.head.xRot = -0.24f - 0.06f * progress;
            model.head.yRot = 0.36f + 0.12f * progress;

            model.leftLeg.xRot = -0.58f - 0.14f * progress;
            model.leftLeg.zRot = -0.16f;
            model.rightLeg.xRot = 0.56f + 0.14f * progress;
            model.rightLeg.zRot = 0.16f;

            // Left hand steadies scabbard at left hip; right hand reaches across torso onto tsuka
            model.leftArm.xRot = -0.52f - 0.10f * progress;
            model.leftArm.yRot = 0.42f;
            model.leftArm.zRot = 0.28f;

            model.rightArm.xRot = -0.68f - 0.14f * progress;
            model.rightArm.yRot = 0.78f + 0.12f * progress;
            model.rightArm.zRot = -0.34f;
            return;
        }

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

        switch (style) {
            case DAGGER -> {
                // Left hand clamps shoulder/mouth; right arm cocked low reverse-grip at target's ribs/neck
                model.leftArm.xRot = -1.52f - 0.10f * progress;
                model.leftArm.yRot = -0.42f + twist * 0.35f;
                model.leftArm.zRot = 0.24f;

                model.rightArm.xRot = -0.92f - 0.18f * progress;
                model.rightArm.yRot = 0.38f + twist * 0.45f;
                model.rightArm.zRot = -0.42f;
            }
            case SWORD -> {
                // Left arm locks shoulder; right arm holds blade horizontally across target's throat
                model.leftArm.xRot = -1.36f - 0.10f * progress;
                model.leftArm.yRot = -0.52f + twist * 0.35f;
                model.leftArm.zRot = 0.22f;

                model.rightArm.xRot = -1.26f - 0.12f * progress;
                model.rightArm.yRot = 0.78f + twist * 0.42f;
                model.rightArm.zRot = -0.52f;
            }
            case HEAVY -> {
                // Both hands brace heavy shaft/haft high against target's neck & pull back with weight
                model.body.xRot = -0.04f + 0.12f * progress;
                model.leftArm.xRot = -1.56f - 0.14f * progress;
                model.leftArm.yRot = -0.28f + twist * 0.4f;
                model.leftArm.zRot = 0.34f;

                model.rightArm.xRot = -1.62f - 0.14f * progress;
                model.rightArm.yRot = 0.32f + twist * 0.4f;
                model.rightArm.zRot = -0.34f;
            }
            case POLEARM -> {
                // Diagonal shaft leverage lock across shoulder & neck, low wide stance
                model.leftLeg.xRot = -0.32f - 0.16f * progress + balanceRatio * 0.12f;
                model.rightLeg.xRot = 0.34f + 0.16f * progress - balanceRatio * 0.12f;

                model.leftArm.xRot = -1.64f - 0.10f * progress;
                model.leftArm.yRot = -0.18f + twist * 0.35f;
                model.leftArm.zRot = 0.28f;

                model.rightArm.xRot = -0.84f - 0.12f * progress;
                model.rightArm.yRot = 0.56f + twist * 0.40f;
                model.rightArm.zRot = -0.44f;
            }
            default -> {
                // UNARMED: classic rear naked chokehold
                model.rightArm.xRot = -1.45f - 0.10f * progress;
                model.rightArm.yRot = 0.65f + twist * 0.4f;
                model.rightArm.zRot = -0.35f;

                model.leftArm.xRot = -1.25f - 0.10f * progress;
                model.leftArm.yRot = -0.55f + twist * 0.4f;
                model.leftArm.zRot = 0.25f;
            }
        }
    }

    private static void applyTargetProceduralPose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float animTicks,
            float ageInTicks
    ) {
        if (session.state() == ExecutionState.GRAPPLING && !session.inPlaceCharge()) {
            applyTargetGrapplePose(model, session, ageInTicks);
        }
    }

    private static void applyTargetGrapplePose(
            HumanoidModel<?> model,
            ClientExecutionCache.SessionSnapshot session,
            float ageInTicks
    ) {
        float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
        float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;
        ExecutionStyle style = session.executionStyle() != null ? session.executionStyle() : ExecutionStyle.UNARMED;

        // Weapon-specific head/torso tilt reaction (e.g., pulled back harder by heavy/polearm shaft)
        float neckPullBias = (style == ExecutionStyle.HEAVY || style == ExecutionStyle.POLEARM) ? -0.16f
                : (style == ExecutionStyle.DAGGER ? 0.08f : 0.0f);

        if (progress < 0.33f) {
            float s = progress / 0.33f;
            float struggle = Mth.sin(ageInTicks * 1.05f) * 0.24f + dir * 0.25f;
            float armJitter = Mth.sin(ageInTicks * 0.95f) * 0.18f;

            model.head.xRot = -0.18f - 0.08f * s + neckPullBias;
            model.head.yRot = struggle * 0.85f;
            model.head.zRot = struggle * 0.35f;

            model.body.xRot = 0.05f * s + neckPullBias * 0.4f;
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
            float s = (progress - 0.33f) / 0.33f;
            float struggle = Mth.sin(ageInTicks * 0.65f) * 0.18f + dir * 0.22f;
            float armJitter = Mth.sin(ageInTicks * 0.60f) * 0.12f;

            model.head.xRot = Mth.lerp(s, -0.26f, -0.48f) + neckPullBias;
            model.head.yRot = struggle * 0.65f;
            model.head.zRot = struggle * 0.28f;

            model.body.xRot = Mth.lerp(s, 0.05f, 0.16f) + neckPullBias * 0.3f;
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
            float s = (progress - 0.66f) / 0.34f;
            float weakFlail = Mth.sin(ageInTicks * 0.48f) * 0.16f;

            model.head.xRot = Mth.lerp(s, -0.48f, -0.62f) + neckPullBias * 0.5f;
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

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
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
                || entity.getId() != session.targetId()
                || (session.inPlaceCharge() && session.state() == ExecutionState.GRAPPLING)) {
            if (MODIFIED_HIERARCHICAL_MODELS.remove(model)) {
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
            animTicks = ClientExecutionCache.getHitstopFreezeTick(hitTick);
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
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(
                    session.executionStyle(), session.variantSeed(), session.woundOnly());
            if (clip != null) {
                float clipTick = clip.mapRuntimeTick(animTicks, hitTick, session.maxStateTicks());
                PoseTransform tf = clip.sampleTargetBone("head", clipTick);
                if (tf != null) {
                    head.xRot = tf.rotX();
                    head.yRot = tf.rotY();
                    head.zRot = tf.rotZ();
                    return;
                }
            }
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

    /**
     * Applies independent held-weapon PoseStack translation and 3-axis rotation
     * from the active ExecutionClip's optional "weapon" track or per-style grapple grip.
     */
    public static void applyWeaponTransform(LivingEntity entity, HumanoidArm arm, PoseStack poseStack) {
        if (entity.getMainArm() != arm) {
            return;
        }
        if (PlayerAnimatorCompat.isPlayingFor(entity)) {
            return;
        }
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || entity.getId() != session.initiatorId()) {
            return;
        }
        ExecutionState state = session.state();
        if (state != ExecutionState.GRAPPLING && state != ExecutionState.EXECUTING) {
            return;
        }

        ExecutionStyle style = session.executionStyle() != null ? session.executionStyle() : ExecutionStyle.UNARMED;
        PoseTransform tf = PoseTransform.IDENTITY;

        if (state == ExecutionState.GRAPPLING) {
            tf = computeGrappleWeaponTransform(style, session.progress(), entity.tickCount + Minecraft.getInstance().getFrameTime());
        } else if (state == ExecutionState.EXECUTING) {
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(style, session.variantSeed(), session.woundOnly());
            if (clip != null && clip.hasWeaponTrack()) {
                float partialTick = Minecraft.getInstance().getFrameTime();
                float animTicks = session.stateTicks() + partialTick;
                float hitTick = Math.max(1, session.hitTick());
                if (ClientExecutionCache.isHitstopActive()) {
                    animTicks = ClientExecutionCache.getHitstopFreezeTick(hitTick);
                }
                float clipTick = clip.mapRuntimeTick(animTicks, hitTick, session.maxStateTicks());
                PoseTransform clipWeapon = clip.sampleWeapon(clipTick);
                float blend = Mth.clamp(animTicks / 2.5f, 0.0f, 1.0f);
                if (blend < 0.999f) {
                    PoseTransform from = computeGrappleWeaponTransform(style, 1.0f, entity.tickCount + partialTick);
                    tf = from.lerp(clipWeapon, easeOutCubic(blend));
                } else {
                    tf = clipWeapon;
                }
            } else {
                tf = computeGrappleWeaponTransform(style, 1.0f, entity.tickCount);
            }
        }

        if (tf.isIdentity()) {
            return;
        }
        float handMirror = arm == HumanoidArm.LEFT ? -1.0f : 1.0f;
        poseStack.translate(tf.posX() * handMirror, tf.posY(), tf.posZ());
        if (tf.rotY() != 0.0f) {
            poseStack.mulPose(Axis.YP.rotationDegrees(tf.rotY() * handMirror));
        }
        if (tf.rotX() != 0.0f) {
            poseStack.mulPose(Axis.XP.rotationDegrees(tf.rotX()));
        }
        if (tf.rotZ() != 0.0f) {
            poseStack.mulPose(Axis.ZP.rotationDegrees(tf.rotZ() * handMirror));
        }
    }

    private static PoseTransform computeGrappleWeaponTransform(ExecutionStyle style, float progress, float ageInTicks) {
        return switch (style) {
            case KATANA -> {
                // Tucked flat along the left hip scabbard (saya) pointing backward, subtle tremor near 100%
                float tension = progress > 0.75f ? Mth.sin(ageInTicks * 2.2f) * 1.8f * (progress - 0.75f) : 0.0f;
                yield new PoseTransform(82.0f + tension, -18.0f, 102.0f, -0.08f, -0.05f, 0.16f);
            }
            case DAGGER -> new PoseTransform(172.0f, 0.0f, 12.0f, 0.0f, -0.07f, 0.08f);
            case SWORD -> new PoseTransform(14.0f, -12.0f, -72.0f, -0.04f, 0.02f, 0.0f);
            case HEAVY -> new PoseTransform(-18.0f, 8.0f, -24.0f, 0.02f, 0.04f, -0.04f);
            case POLEARM -> new PoseTransform(8.0f, -6.0f, -84.0f, -0.14f, 0.04f, 0.02f);
            case UNARMED -> PoseTransform.IDENTITY;
        };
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
