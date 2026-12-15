package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.client.anim.ExecutionAnimationRegistry;
import com.chokehold.client.anim.ExecutionClip;
import com.chokehold.client.anim.PoseTransform;
import com.chokehold.common.state.ExecutionState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Handles root-motion PoseStack choreography for BOTH humanoid and non-humanoid entities
 * during executions (weight drop, knee-drop, lunge, stagger, recoil), plus clean-screen hiding.
 */
@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExecutionRenderEvents {
    private static final ThreadLocal<Deque<Boolean>> PUSHED_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    private ExecutionRenderEvents() {
    }

    public static void clearStack() {
        PUSHED_STACK.get().clear();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity entity = event.getEntity();
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || session.state() == ExecutionState.IDLE) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        boolean isHumanoid = event.getRenderer().getModel() instanceof HumanoidModel<?>;
        boolean isInitiator = entity.getId() == session.initiatorId();
        boolean isTarget = entity.getId() == session.targetId();
        if (!isInitiator && !isTarget) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        if (session.state() != ExecutionState.GRAPPLING && session.state() != ExecutionState.EXECUTING) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        // Humanoids get root-motion PoseStack during EXECUTING (driven by ExecutionClip)
        if (isHumanoid) {
            if (session.state() != ExecutionState.EXECUTING) {
                PUSHED_STACK.get().push(Boolean.FALSE);
                return;
            }
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(session.executionStyle(), session.variantSeed(), session.woundOnly());
            if (clip == null) {
                PUSHED_STACK.get().push(Boolean.FALSE);
                return;
            }
            float partialTick = event.getPartialTick();
            float hitTick = Math.max(1, session.hitTick());
            float animTicks = ClientExecutionCache.isHitstopActive()
                    ? ClientExecutionCache.getHitstopFreezeTick(hitTick)
                    : session.stateTicks() + partialTick;
            float clipTick = clip.mapRuntimeTick(animTicks, hitTick, session.maxStateTicks());

            PoseTransform rootTf = isInitiator ? clip.sampleInitiatorRoot(clipTick) : clip.sampleTargetRoot(clipTick);
            if (rootTf.isIdentity()) {
                PUSHED_STACK.get().push(Boolean.FALSE);
                return;
            }

            applyLocalRootMotion(event.getPoseStack(), entity, rootTf);
            PUSHED_STACK.get().push(Boolean.TRUE);
            return;
        }

        // Do not alter unaware non-humanoid targets during Katana in-place charge
        if (isTarget && session.inPlaceCharge() && session.state() == ExecutionState.GRAPPLING) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        // Non-humanoid targets (Spore, Goety, etc.)
        float yaw = entity.getYRot();
        entity.yBodyRot = yaw;
        entity.yBodyRotO = yaw;
        entity.yHeadRot = yaw;
        entity.yHeadRotO = yaw;

        if (session.state() == ExecutionState.EXECUTING) {
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(session.executionStyle(), session.variantSeed(), session.woundOnly());
            if (clip != null) {
                float partialTick = event.getPartialTick();
                float hitTick = Math.max(1, session.hitTick());
                float animTicks = ClientExecutionCache.isHitstopActive()
                        ? ClientExecutionCache.getHitstopFreezeTick(hitTick)
                        : session.stateTicks() + partialTick;
                float clipTick = clip.mapRuntimeTick(animTicks, hitTick, session.maxStateTicks());
                PoseTransform tf = clip.sampleNonHumanoidTarget(clipTick);
                applyLocalRootMotion(event.getPoseStack(), entity, tf);
                PUSHED_STACK.get().push(Boolean.TRUE);
                return;
            }
        }

        // Procedural struggle for non-humanoid targets during GRAPPLING
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        PUSHED_STACK.get().push(Boolean.TRUE);

        float partialTick = event.getPartialTick();
        float ageInTicks = entity.tickCount + partialTick;
        float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;

        float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
        float freq = progress < 0.33f ? 0.95f : (progress < 0.66f ? 0.68f : 0.48f);
        float shake = Mth.sin(ageInTicks * freq);

        float rollDeg = shake * (6.0f + 4.0f * (1.0f - progress)) + session.balanceRatio() * 6.0f;
        float yawDeg = shake * 8.0f + dir * 10.0f;
        float pitchDeg = -8.0f - 14.0f * progress;
        float sinkY = progress >= 0.66f ? -Mth.lerp((progress - 0.66f) / 0.34f, 0.06f, 0.14f) : 0.0f;

        float halfHeight = Math.max(0.6f, entity.getBbHeight()) * 0.5f;
        poseStack.translate(0.0, sinkY, 0.0);
        poseStack.translate(0.0, halfHeight, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        poseStack.translate(0.0, -halfHeight, 0.0);
    }

    /**
     * Applies root-motion translation (posX = right, posY = up, posZ = forward along entity facing)
     * and pitch/yaw/roll around the entity's center of mass.
     */
    private static void applyLocalRootMotion(PoseStack poseStack, LivingEntity entity, PoseTransform tf) {
        poseStack.pushPose();
        float yawRad = entity.getYRot() * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin(yawRad);
        double fwdZ = Mth.cos(yawRad);
        double rightX = -fwdZ;
        double rightZ = fwdX;

        double worldDx = rightX * tf.posX() + fwdX * tf.posZ();
        double worldDz = rightZ * tf.posX() + fwdZ * tf.posZ();
        poseStack.translate(worldDx, tf.posY(), worldDz);

        float halfHeight = Math.max(0.6f, entity.getBbHeight()) * 0.5f;
        poseStack.translate(0.0, halfHeight, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(tf.rotY()));
        poseStack.mulPose(Axis.XP.rotationDegrees(tf.rotX()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(tf.rotZ()));
        poseStack.translate(0.0, -halfHeight, 0.0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        Deque<Boolean> stack = PUSHED_STACK.get();
        if (!stack.isEmpty() && Boolean.TRUE.equals(stack.pop())) {
            event.getPoseStack().popPose();
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (!ClientExecutionCache.isLocalPlayerUnawareChargeTarget()
                && (ClientExecutionCache.isLocalPlayerInvolved() || ExecutionCameraController.isCameraActive())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()
                && !ClientExecutionCache.isLocalPlayerUnawareChargeTarget()
                && (ClientExecutionCache.isLocalPlayerInvolved() || ExecutionCameraController.isCameraActive())) {
            event.setCanceled(true);
        }
    }
}
