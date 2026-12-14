package com.chokehold.client;

import com.chokehold.ChokeholdMod;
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
 * Handles non-HumanoidModel (e.g., Spore / GeckoLib) procedural PoseStack animation
 * and clean-screen hiding (first-person hand & crosshair) during executions.
 */
@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExecutionRenderEvents {
    private static final ThreadLocal<Deque<Boolean>> PUSHED_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    private ExecutionRenderEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (event.getRenderer().getModel() instanceof HumanoidModel<?>) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        LivingEntity entity = event.getEntity();
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getSession(entity.getId());
        if (session == null || !session.active() || session.state() == ExecutionState.IDLE) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        if (session.state() != ExecutionState.GRAPPLING && session.state() != ExecutionState.EXECUTING) {
            PUSHED_STACK.get().push(Boolean.FALSE);
            return;
        }

        // Keep body yaw synced with entity yaw so non-humanoid targets always face away from initiator
        float yaw = entity.getYRot();
        entity.yBodyRot = yaw;
        entity.yBodyRotO = yaw;
        entity.yHeadRot = yaw;
        entity.yHeadRotO = yaw;

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        PUSHED_STACK.get().push(Boolean.TRUE);

        float partialTick = event.getPartialTick();
        float ageInTicks = entity.tickCount + partialTick;
        float dir = session.enemyDir() != 0 ? session.enemyDir() : 1.0f;

        float sinkY = 0.0f;
        float pitchDeg = 0.0f;
        float yawDeg = 0.0f;
        float rollDeg = 0.0f;

        if (session.state() == ExecutionState.GRAPPLING) {
            float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);
            float freq = progress < 0.33f ? 0.95f : (progress < 0.66f ? 0.68f : 0.48f);
            float shake = Mth.sin(ageInTicks * freq);

            rollDeg = shake * (6.0f + 4.0f * (1.0f - progress)) + session.balanceRatio() * 6.0f;
            yawDeg = shake * 8.0f + dir * 10.0f;
            pitchDeg = -8.0f - 14.0f * progress;
            if (progress >= 0.66f) {
                float s = (progress - 0.66f) / 0.34f;
                sinkY = -Mth.lerp(s, 0.06f, 0.14f);
            }
        } else {
            float hitTick = Math.max(1, session.hitTick());
            float animTicks = ClientExecutionCache.isHitstopActive()
                    ? hitTick
                    : session.stateTicks() + partialTick;

            if (session.weaponExecute()) {
                if (animTicks < hitTick) {
                    float t = Mth.clamp(animTicks / hitTick, 0.0f, 1.0f);
                    yawDeg = Mth.lerp(t, 0.0f, 8.0f);
                    pitchDeg = Mth.lerp(t, -8.0f, -16.0f);
                    sinkY = -0.06f;
                } else {
                    float t = easeOutCubic(Mth.clamp((animTicks - hitTick) / 5.0f, 0.0f, 1.0f));
                    pitchDeg = Mth.lerp(t, -16.0f, -38.0f);
                    rollDeg = Mth.lerp(t, 0.0f, 10.0f * dir);
                    sinkY = Mth.lerp(t, -0.06f, -0.28f);
                }
            } else {
                if (animTicks < hitTick) {
                    float t = Mth.clamp(animTicks / hitTick, 0.0f, 1.0f);
                    float e = t * t * t;
                    yawDeg = Mth.lerp(e, 0.0f, -12.0f);
                    rollDeg = Mth.lerp(e, 0.0f, -6.0f);
                    pitchDeg = -10.0f;
                    sinkY = -0.08f;
                } else {
                    float t = easeOutCubic(Mth.clamp((animTicks - hitTick) / 5.0f, 0.0f, 1.0f));
                    yawDeg = Mth.lerp(t, -12.0f, 35.0f * dir);
                    rollDeg = Mth.lerp(t, -6.0f, 18.0f * dir);
                    pitchDeg = Mth.lerp(t, -10.0f, -18.0f);
                    sinkY = Mth.lerp(t, -0.08f, -0.26f);
                }
            }
        }

        float halfHeight = Math.max(0.6f, entity.getBbHeight()) * 0.5f;
        poseStack.translate(0.0, sinkY, 0.0);
        poseStack.translate(0.0, halfHeight, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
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
        if (ClientExecutionCache.isLocalPlayerInvolved() || ExecutionCameraController.isCameraActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()
                && (ClientExecutionCache.isLocalPlayerInvolved() || ExecutionCameraController.isCameraActive())) {
            event.setCanceled(true);
        }
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }
}
