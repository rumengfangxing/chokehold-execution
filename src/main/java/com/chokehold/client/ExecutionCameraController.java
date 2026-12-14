package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.config.ExecutionClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExecutionCameraController {
    @FunctionalInterface
    public interface CameraTransformConsumer {
        void apply(double x, double y, double z, float yRot, float xRot, boolean forceDetached);
    }

    private static final double RAY_LENGTH = 3.2;
    private static final int RETURN_BLEND_TICKS = 8;
    private static final int CANDIDATE_SWITCH_COOLDOWN_TICKS = 12;
    private static final float[] CANDIDATE_YAW_OFFSETS = {-56.0f, 56.0f, -78.0f, 78.0f, -120.0f, 120.0f};
    private static final float[] CANDIDATE_PITCHES = {-9.0f, -9.0f, -6.0f, -6.0f, 6.0f, 6.0f};

    private static float trauma = 0.0f;
    private static float impulseRoll = 0.0f;
    private static float springDistOffset = 0.0f;
    private static float springDistVelocity = 0.0f;
    private static float fovOffset = 0.0f;
    private static float fovKick = 0.0f;
    private static int returnTicksRemaining = 0;
    private static int candidateSwitchCooldown = 0;
    private static Vec3 lastCamPos = Vec3.ZERO;
    private static float lastCamYRot = 0.0f;
    private static float lastCamXRot = 0.0f;
    private static boolean hasValidLastCam = false;
    private static int lockedCandidateIdx = -1;
    private static long lastFrameNanos = 0L;
    private static double shakeTime = 0.0;

    private ExecutionCameraController() {
    }

    public static void reset() {
        trauma = 0.0f;
        impulseRoll = 0.0f;
        springDistOffset = 0.0f;
        springDistVelocity = 0.0f;
        fovOffset = 0.0f;
        fovKick = 0.0f;
        returnTicksRemaining = 0;
        hasValidLastCam = false;
        lockedCandidateIdx = -1;
        candidateSwitchCooldown = 0;
        lastFrameNanos = 0L;
        shakeTime = 0.0;
    }

    public static boolean isCameraActive() {
        if (returnTicksRemaining > 0) {
            return true;
        }
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        return session != null && session.active()
                && (session.state() == ExecutionState.GRAPPLING || session.state() == ExecutionState.EXECUTING);
    }

    public static void addTrauma(float amount) {
        trauma = Mth.clamp(trauma + amount, 0.0f, 1.0f);
    }

    public static void setMinTrauma(float minValue) {
        trauma = Math.max(trauma, Mth.clamp(minValue, 0.0f, 1.0f));
    }

    public static void onGrappleLocked() {
        setMinTrauma(0.55f);
        springDistOffset = -0.65f;
        springDistVelocity = 1.8f;
    }

    public static void onDirectionImpulse(int dir) {
        addTrauma(0.25f);
        impulseRoll = Mth.clamp(impulseRoll + dir * 2.5f, -3.5f, 3.5f);
    }

    public static void onPlayerCounterTwist(int dir) {
        addTrauma(0.25f);
        impulseRoll = Mth.clamp(impulseRoll + dir * 2.5f, -3.5f, 3.5f);
    }

    public static void onFinisherImpact() {
        trauma = 1.0f;
        fovKick = -7.0f;
    }

    public static void onExecutionEnded() {
        if (hasValidLastCam) {
            returnTicksRemaining = RETURN_BLEND_TICKS;
        }
    }

    public static void tick() {
        shakeTime += 1.0;

        trauma = Math.max(0.0f, trauma - 0.06f);
        impulseRoll *= 0.72f;
        if (Math.abs(impulseRoll) < 0.02f) {
            impulseRoll = 0.0f;
        }

        // Damped spring for overshoot on DASHING -> GRAPPLING
        float stiffness = 0.35f;
        float damping = 0.52f;
        float force = -stiffness * springDistOffset - damping * springDistVelocity;
        springDistVelocity += force;
        springDistOffset += springDistVelocity;
        if (Math.abs(springDistOffset) < 0.002f && Math.abs(springDistVelocity) < 0.002f) {
            springDistOffset = 0.0f;
            springDistVelocity = 0.0f;
        }

        // FOV kick decay (rebounds within ~6 ticks)
        fovKick *= 0.62f;
        if (Math.abs(fovKick) < 0.05f) {
            fovKick = 0.0f;
        }

        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        ExecutionState state = (session != null && session.active()) ? session.state() : ExecutionState.IDLE;

        if (state == ExecutionState.GRAPPLING && session != null) {
            float minTrauma = 0.08f + 0.14f * session.progress() + 0.12f * Math.abs(session.balanceRatio());
            setMinTrauma(minTrauma);
        }

        float targetFov = computeTargetFovOffset(session, state);
        fovOffset = Mth.lerp(0.35f, fovOffset, targetFov);

        if (returnTicksRemaining > 0) {
            returnTicksRemaining--;
            if (returnTicksRemaining == 0) {
                hasValidLastCam = false;
            }
        }
        if (candidateSwitchCooldown > 0) {
            candidateSwitchCooldown--;
        }
    }

    private static float computeTargetFovOffset(ClientExecutionCache.SessionSnapshot session, ExecutionState state) {
        if (state == ExecutionState.DASHING) {
            return 8.0f;
        }
        if (state == ExecutionState.GRAPPLING && session != null) {
            float base = -3.0f - 8.0f * session.progress();
            if (Math.abs(session.balanceRatio()) > 0.75f) {
                base += (float) Math.sin(shakeTime * 0.65) * 1.5f;
            }
            return base;
        }
        if (state == ExecutionState.EXECUTING) {
            if (session != null && session.hitTick() > 0) {
                int hitTick = session.hitTick();
                int stateTicks = session.stateTicks();
                if (stateTicks <= hitTick) {
                    float windupT = Mth.clamp(stateTicks / (float) hitTick, 0.0f, 1.0f);
                    return Mth.lerp(windupT * windupT, -5.0f, -14.0f) + fovKick;
                }
                int remaining = Math.max(1, session.maxStateTicks() - hitTick);
                float zanshinT = Mth.clamp((stateTicks - hitTick) / (float) remaining, 0.0f, 1.0f);
                return Mth.lerp(zanshinT * zanshinT, -14.0f, -2.0f) + fovKick;
            }
            return -14.0f + fovKick;
        }
        return 0.0f;
    }

    public static void onCameraSetup(
            BlockGetter level,
            Entity cameraEntity,
            float partialTick,
            Vec3 vanillaPos,
            float vanillaYRot,
            float vanillaXRot,
            CameraTransformConsumer consumer
    ) {
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        if (session != null && session.active()
                && (session.state() == ExecutionState.GRAPPLING || session.state() == ExecutionState.EXECUTING)) {
            Entity initiator = ClientExecutionCache.getEntity(session.initiatorId());
            Entity target = ClientExecutionCache.getEntity(session.targetId());
            if (initiator instanceof LivingEntity livingInitiator && target instanceof LivingEntity livingTarget) {
                Vec3 pEye = livingInitiator.getEyePosition(partialTick);
                Vec3 tEye = livingTarget.getEyePosition(partialTick);
                Vec3 anchor = pEye.lerp(tEye, 0.5).subtract(0.0, 0.15, 0.0);

                Vec3 pairDir = livingTarget.getPosition(partialTick).subtract(livingInitiator.getPosition(partialTick));
                float baseYaw;
                if (pairDir.horizontalDistanceSqr() > 1.0e-4) {
                    baseYaw = (float) (Mth.atan2(-pairDir.x, pairDir.z) * Mth.RAD_TO_DEG);
                } else {
                    baseYaw = Mth.lerp(partialTick, livingTarget.yBodyRotO, livingTarget.yBodyRot);
                }

                Vec3[] dirs = new Vec3[CANDIDATE_YAW_OFFSETS.length];
                double[] hitDists = new double[CANDIDATE_YAW_OFFSETS.length];
                int widestIdx = 0;
                double widestHitDist = -1.0;

                for (int i = 0; i < CANDIDATE_YAW_OFFSETS.length; i++) {
                    Vec3 dir = directionFromAngles(baseYaw + CANDIDATE_YAW_OFFSETS[i], CANDIDATE_PITCHES[i]);
                    Vec3 rayEnd = anchor.add(dir.scale(RAY_LENGTH));
                    BlockHitResult hit = level.clip(new ClipContext(
                            anchor, rayEnd, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cameraEntity
                    ));
                    double hitDist = hit.getType() == HitResult.Type.MISS
                            ? RAY_LENGTH
                            : hit.getLocation().distanceTo(anchor);
                    dirs[i] = dir;
                    hitDists[i] = hitDist;
                    if (hitDist > widestHitDist) {
                        widestHitDist = hitDist;
                        widestIdx = i;
                    }
                }

                // Candidate hysteresis lock: stay on current candidate unless obstructed (< 1.30),
                // an alternative is >= +0.45 wider, and switch cooldown has elapsed.
                if (lockedCandidateIdx < 0 || lockedCandidateIdx >= CANDIDATE_YAW_OFFSETS.length) {
                    lockedCandidateIdx = widestIdx;
                    candidateSwitchCooldown = CANDIDATE_SWITCH_COOLDOWN_TICKS;
                } else if (session.state() == ExecutionState.GRAPPLING && candidateSwitchCooldown <= 0) {
                    double currentDist = hitDists[lockedCandidateIdx];
                    if (currentDist < 1.30 && widestHitDist >= currentDist + 0.45) {
                        lockedCandidateIdx = widestIdx;
                        candidateSwitchCooldown = CANDIDATE_SWITCH_COOLDOWN_TICKS;
                    }
                }

                Vec3 bestDir = dirs[lockedCandidateIdx];
                double bestHitDist = hitDists[lockedCandidateIdx];

                double dist = Mth.clamp(bestHitDist - 0.35, 1.35, 2.15);
                dist = Math.max(1.0, dist - 0.25 * session.progress() + springDistOffset);

                Vec3 targetCamPos = anchor.add(bestDir.scale(dist));
                Vec3 lookVec = anchor.subtract(targetCamPos).normalize();
                float targetYRot = (float) (Mth.atan2(-lookVec.x, lookVec.z) * Mth.RAD_TO_DEG);
                float targetXRot = (float) (-Math.asin(Mth.clamp(lookVec.y, -1.0, 1.0)) * Mth.RAD_TO_DEG);

                // Frame-time smooth damping from vanillaPos on first frame or from previous damped pose
                long nowNanos = System.nanoTime();
                double dt = (hasValidLastCam && lastFrameNanos > 0L)
                        ? Mth.clamp((nowNanos - lastFrameNanos) * 1.0e-9, 0.001, 0.05)
                        : 0.016;
                lastFrameNanos = nowNanos;
                float damp = 1.0f - (float) Math.exp(-14.0 * dt);

                Vec3 prevPos = hasValidLastCam ? lastCamPos : vanillaPos;
                float prevYRot = hasValidLastCam ? lastCamYRot : vanillaYRot;
                float prevXRot = hasValidLastCam ? lastCamXRot : vanillaXRot;

                Vec3 camPos = prevPos.lerp(targetCamPos, damp);
                float camYRot = Mth.rotLerp(damp, prevYRot, targetYRot);
                float camXRot = Mth.lerp(damp, prevXRot, targetXRot);

                lastCamPos = camPos;
                lastCamYRot = camYRot;
                lastCamXRot = camXRot;
                hasValidLastCam = true;

                Vec3 finalPos = camPos;
                float shake = getCurrentShakeIntensity();
                if (shake > 0.001f) {
                    double t = shakeTime + partialTick;
                    finalPos = finalPos.add(
                            Math.sin(t * 2.1) * 0.06 * shake,
                            Math.cos(t * 2.7) * 0.05 * shake,
                            Math.sin(t * 3.3) * 0.06 * shake
                    );
                }

                consumer.apply(finalPos.x, finalPos.y, finalPos.z, camYRot, camXRot, true);
                return;
            }
        }

        lockedCandidateIdx = -1;
        candidateSwitchCooldown = 0;
        lastFrameNanos = 0L;

        if (returnTicksRemaining > 0 && hasValidLastCam) {
            float remaining = (returnTicksRemaining - partialTick) / (float) RETURN_BLEND_TICKS;
            float blend = Mth.clamp(remaining, 0.0f, 1.0f);
            Vec3 blendedPos = vanillaPos.lerp(lastCamPos, blend);
            float blendedYRot = Mth.rotLerp(blend, vanillaYRot, lastCamYRot);
            float blendedXRot = Mth.lerp(blend, vanillaXRot, lastCamXRot);
            consumer.apply(blendedPos.x, blendedPos.y, blendedPos.z, blendedYRot, blendedXRot, blend > 0.25f);
        }
    }

    private static Vec3 directionFromAngles(float yawDeg, float pitchDeg) {
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        float pitchRad = pitchDeg * Mth.DEG_TO_RAD;
        float cosPitch = Mth.cos(pitchRad);
        return new Vec3(
                -Mth.sin(yawRad) * cosPitch,
                -Mth.sin(pitchRad),
                Mth.cos(yawRad) * cosPitch
        ).normalize();
    }

    private static float getCurrentShakeIntensity() {
        float mult = ExecutionClientConfig.CAMERA_SHAKE_INTENSITY.get().floatValue();
        return trauma * trauma * mult;
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        boolean active = session != null && session.active();
        if (!active && trauma <= 0.001f && Math.abs(impulseRoll) <= 0.01f) {
            return;
        }

        double t = shakeTime + event.getPartialTick();
        float shake = getCurrentShakeIntensity();
        if (shake > 0.001f) {
            float yawNoise = (float) (Math.sin(t * 2.3) * 1.4 + Math.cos(t * 4.1) * 0.9) * shake;
            float pitchNoise = (float) (Math.cos(t * 2.9) * 1.2 + Math.sin(t * 3.7) * 0.8) * shake;
            float rollNoise = (float) (Math.sin(t * 3.1) * 1.6) * shake;
            event.setYaw(event.getYaw() + yawNoise);
            event.setPitch(event.getPitch() + pitchNoise);
            event.setRoll(event.getRoll() + rollNoise);
        }

        if (active && session.state() == ExecutionState.GRAPPLING && ExecutionClientConfig.ENABLE_CAMERA_ROLL.get()) {
            float baseRoll = session.balanceRatio() * 8.5f;
            float dutchRoll = Mth.clamp(baseRoll + impulseRoll, -11.0f, 11.0f);
            event.setRoll(event.getRoll() + dutchRoll);
        }
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!ExecutionClientConfig.ENABLE_CAMERA_FOV_EFFECTS.get()) {
            return;
        }
        if (Math.abs(fovOffset) > 0.01f) {
            event.setFOV(Math.max(30.0, event.getFOV() + fovOffset));
        }
    }
}
