package com.chokehold.client.vfx;

import com.chokehold.ChokeholdMod;
import com.chokehold.client.ClientExecutionCache;
import com.chokehold.client.ExecutionCameraController;
import com.chokehold.client.anim.ExecutionAnimationRegistry;
import com.chokehold.client.anim.ExecutionClip;
import com.chokehold.common.sound.ExecutionSounds;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.config.ExecutionClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Restrained, realistic 3D world VFX (metallic slash glints, shockwave rings)
 * and layered physical particles (dark crimson blood mist/flick, ground debris/dust),
 * driven directly by the ExecutionClip event timeline.
 */
@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExecutionVfxRenderer {

    private static final DustParticleOptions DARK_BLOOD_MIST =
            new DustParticleOptions(new Vector3f(0.42f, 0.04f, 0.06f), 1.05f);
    private static final DustParticleOptions BRIGHT_BLOOD_SPRAY =
            new DustParticleOptions(new Vector3f(0.68f, 0.08f, 0.10f), 0.65f);
    private static final DustParticleOptions BLOOD_DROPLET =
            new DustParticleOptions(new Vector3f(0.55f, 0.05f, 0.07f), 0.45f);
    private static final BlockParticleOption BLOOD_SPLATTER_BLOCK =
            new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());

    private static final class SlashArc {
        final Vec3 origin;
        final float yawDeg;
        final float rollDeg;
        final float pitchDeg;
        final float radius;
        final int colorHex;
        final int maxAge;
        int age;

        SlashArc(Vec3 origin, float yawDeg, float rollDeg, float pitchDeg, float radius, int colorHex, int maxAge) {
            this.origin = origin;
            this.yawDeg = yawDeg;
            this.rollDeg = rollDeg;
            this.pitchDeg = pitchDeg;
            this.radius = radius;
            this.colorHex = colorHex;
            this.maxAge = maxAge;
        }
    }

    private static final class ShockRing {
        final Vec3 origin;
        final float startRadius;
        final float endRadius;
        final int colorHex;
        final int maxAge;
        int age;

        ShockRing(Vec3 origin, float startRadius, float endRadius, int colorHex, int maxAge) {
            this.origin = origin;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.colorHex = colorHex;
            this.maxAge = maxAge;
        }
    }

    private static final List<SlashArc> SLASH_ARCS = new CopyOnWriteArrayList<>();
    private static final List<ShockRing> SHOCK_RINGS = new CopyOnWriteArrayList<>();
    private static final Map<Integer, Float> LAST_DISPATCHED_CLIP_TICK = new ConcurrentHashMap<>();

    private ExecutionVfxRenderer() {
    }

    public static void clear() {
        SLASH_ARCS.clear();
        SHOCK_RINGS.clear();
        LAST_DISPATCHED_CLIP_TICK.clear();
    }

    public static void tick() {
        Iterator<SlashArc> sit = SLASH_ARCS.iterator();
        while (sit.hasNext()) {
            SlashArc arc = sit.next();
            arc.age++;
            if (arc.age >= arc.maxAge) {
                SLASH_ARCS.remove(arc);
            }
        }
        Iterator<ShockRing> rit = SHOCK_RINGS.iterator();
        while (rit.hasNext()) {
            ShockRing ring = rit.next();
            ring.age++;
            if (ring.age >= ring.maxAge) {
                SHOCK_RINGS.remove(ring);
            }
        }

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            LAST_DISPATCHED_CLIP_TICK.clear();
            return;
        }

        // Dispatch timed clip events for all active executing sessions on the client
        for (ClientExecutionCache.SessionSnapshot session : ClientExecutionCache.getActiveSessions()) {
            int key = session.initiatorId();
            if (!session.active() || session.state() != ExecutionState.EXECUTING) {
                LAST_DISPATCHED_CLIP_TICK.remove(key);
                continue;
            }
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(session.executionStyle(), session.variantSeed(), session.woundOnly());
            if (clip == null || clip.getEvents().isEmpty()) {
                continue;
            }

            float clipTick = clip.mapRuntimeTick(session.stateTicks(), session.hitTick(), session.maxStateTicks());
            float prevTick = LAST_DISPATCHED_CLIP_TICK.getOrDefault(key, -1.0f);
            if (clipTick < prevTick) {
                prevTick = -1.0f;
            }

            for (ExecutionClip.ClipEvent ev : clip.getEvents()) {
                if (ev.tick() > prevTick && ev.tick() <= clipTick) {
                    dispatchClipEvent(mc, level, session, ev);
                }
            }
            LAST_DISPATCHED_CLIP_TICK.put(key, clipTick);
        }
    }

    private static void dispatchClipEvent(
            Minecraft mc,
            ClientLevel level,
            ClientExecutionCache.SessionSnapshot session,
            ExecutionClip.ClipEvent ev
    ) {
        Entity initiator = level.getEntity(session.initiatorId());
        Entity target = level.getEntity(session.targetId());
        Vec3 targetCenter = target != null
                ? target.position().add(0.0, target.getBbHeight() * 0.68, 0.0)
                : (initiator != null ? initiator.getEyePosition() : Vec3.ZERO);
        float yaw = initiator != null ? initiator.getYRot() : (target != null ? target.getYRot() : 0.0f);
        boolean involvesLocal = mc.player != null
                && (mc.player.getId() == session.initiatorId() || mc.player.getId() == session.targetId());

        switch (ev.type()) {
            case "SUB_HIT" -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerSubImpact(ev.intensity());
                }
                level.playLocalSound(
                        targetCenter.x, targetCenter.y, targetCenter.z,
                        ExecutionSounds.GRAPPLE_STRAIN.get(),
                        SoundSource.PLAYERS,
                        0.65f * ev.intensity(),
                        1.25f,
                        false
                );
            }
            case "SLASH_ARC" -> {
                if (ExecutionClientConfig.ENABLE_WORLD_SLASH_VFX.get()) {
                    float radius = 0.85f + 0.35f * ev.intensity();
                    SLASH_ARCS.add(new SlashArc(targetCenter, yaw, ev.angleDeg(), ev.pitchDeg(), radius, ev.colorHex(), 6));
                }
            }
            case "IMPACT_RING" -> {
                if (ExecutionClientConfig.ENABLE_WORLD_SLASH_VFX.get()) {
                    SHOCK_RINGS.add(new ShockRing(targetCenter, 0.22f, 1.25f * ev.intensity(), ev.colorHex(), 6));
                }
            }
            case "BLOOD_BURST" -> spawnBloodBurst(level, targetCenter, yaw, ev.intensity());
            case "BLOOD_FLICK" -> {
                Vec3 flickOrigin = initiator != null
                        ? initiator.position().add(0.0, initiator.getBbHeight() * 0.65, 0.0)
                        : targetCenter;
                spawnBloodFlick(level, flickOrigin, yaw, ev.intensity());
            }
            case "GROUND_DUST" -> {
                if (target != null) {
                    spawnGroundDust(level, target.position(), ev.intensity());
                }
            }
            case "CAMERA_IMPULSE" -> {
                if (involvesLocal) {
                    ExecutionCameraController.addTrauma(0.55f * ev.intensity());
                }
            }
            default -> {
            }
        }
    }

    public static void spawnSlashArc(Vec3 pos, float yawDeg, float rollDeg, float pitchDeg, int colorHex, float intensity) {
        if (!ExecutionClientConfig.ENABLE_WORLD_SLASH_VFX.get()) {
            return;
        }
        float radius = 0.85f + 0.35f * Math.max(0.2f, intensity);
        SLASH_ARCS.add(new SlashArc(pos, yawDeg, rollDeg, pitchDeg, radius, colorHex & 0xFFFFFF, 6));
    }

    public static void spawnShockRing(Vec3 pos, int colorHex, float intensity) {
        if (!ExecutionClientConfig.ENABLE_WORLD_SLASH_VFX.get()) {
            return;
        }
        SHOCK_RINGS.add(new ShockRing(pos, 0.22f, 1.25f * Math.max(0.2f, intensity), colorHex & 0xFFFFFF, 6));
    }

    public static void spawnBloodBurst(ClientLevel level, Vec3 pos, float yawDeg, float intensity) {
        if (!ExecutionClientConfig.ENABLE_BLOOD_PARTICLES.get()) {
            return;
        }
        int mistCount = Math.max(4, Math.round(10 * intensity));
        int sprayCount = Math.max(3, Math.round(8 * intensity));
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin(yawRad);
        double fwdZ = Mth.cos(yawRad);

        for (int i = 0; i < mistCount; i++) {
            double ox = (level.random.nextDouble() - 0.5) * 0.45;
            double oy = (level.random.nextDouble() - 0.5) * 0.40;
            double oz = (level.random.nextDouble() - 0.5) * 0.45;
            double vx = fwdX * (0.04 + level.random.nextDouble() * 0.08) + (level.random.nextDouble() - 0.5) * 0.06;
            double vy = (level.random.nextDouble() - 0.3) * 0.08;
            double vz = fwdZ * (0.04 + level.random.nextDouble() * 0.08) + (level.random.nextDouble() - 0.5) * 0.06;
            level.addParticle(DARK_BLOOD_MIST, pos.x + ox, pos.y + oy, pos.z + oz, vx, vy, vz);
        }
        for (int i = 0; i < sprayCount; i++) {
            double ox = (level.random.nextDouble() - 0.5) * 0.30;
            double oy = (level.random.nextDouble() - 0.5) * 0.30;
            double oz = (level.random.nextDouble() - 0.5) * 0.30;
            double vx = fwdX * (0.12 + level.random.nextDouble() * 0.16) + (level.random.nextDouble() - 0.5) * 0.14;
            double vy = 0.05 + level.random.nextDouble() * 0.12;
            double vz = fwdZ * (0.12 + level.random.nextDouble() * 0.16) + (level.random.nextDouble() - 0.5) * 0.14;
            level.addParticle(BRIGHT_BLOOD_SPRAY, pos.x + ox, pos.y + oy, pos.z + oz, vx, vy, vz);
            if (i % 2 == 0) {
                level.addParticle(BLOOD_SPLATTER_BLOCK, pos.x + ox, pos.y + oy, pos.z + oz, vx * 0.9, vy, vz * 0.9);
            }
        }
    }

    public static void spawnBloodFlick(ClientLevel level, Vec3 pos, float yawDeg, float intensity) {
        if (!ExecutionClientConfig.ENABLE_BLOOD_PARTICLES.get()) {
            return;
        }
        int count = Math.max(4, Math.round(7 * intensity));
        float rightRad = (yawDeg + 75.0f) * Mth.DEG_TO_RAD;
        double dirX = -Mth.sin(rightRad);
        double dirZ = Mth.cos(rightRad);

        for (int i = 0; i < count; i++) {
            double step = 0.18 + i * 0.08;
            double px = pos.x + dirX * step;
            double py = pos.y + (level.random.nextDouble() - 0.4) * 0.14;
            double pz = pos.z + dirZ * step;
            level.addParticle(
                    BLOOD_DROPLET,
                    px, py, pz,
                    dirX * (0.14 + i * 0.02),
                    -0.02 + level.random.nextDouble() * 0.04,
                    dirZ * (0.14 + i * 0.02)
            );
        }
    }

    public static void spawnGroundDust(ClientLevel level, Vec3 footPos, float intensity) {
        BlockPos below = BlockPos.containing(footPos.x, footPos.y - 0.15, footPos.z);
        BlockState state = level.getBlockState(below);
        if (state.isAir()) {
            state = Blocks.STONE.defaultBlockState();
        }
        BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, state);
        int count = Math.max(5, Math.round(10 * intensity));
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / count + level.random.nextDouble() * 0.35;
            double r = 0.25 + level.random.nextDouble() * 0.25;
            double vx = Math.cos(angle) * (0.09 + 0.06 * intensity);
            double vz = Math.sin(angle) * (0.09 + 0.06 * intensity);
            level.addParticle(debris, footPos.x + Math.cos(angle) * r, footPos.y + 0.06, footPos.z + Math.sin(angle) * r, vx, 0.08 + level.random.nextDouble() * 0.08, vz);
            if (i % 3 == 0) {
                level.addParticle(ParticleTypes.CLOUD, footPos.x + Math.cos(angle) * r, footPos.y + 0.05, footPos.z + Math.sin(angle) * r, vx * 0.35, 0.02, vz * 0.35);
            }
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        if (SLASH_ARCS.isEmpty() && SHOCK_RINGS.isEmpty()) {
            return;
        }

        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        float partialTick = event.getPartialTick();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        for (SlashArc arc : SLASH_ARCS) {
            renderSlashArc(poseStack, camPos, arc, partialTick);
        }
        for (ShockRing ring : SHOCK_RINGS) {
            renderShockRing(poseStack, camPos, ring, partialTick);
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void renderSlashArc(PoseStack poseStack, Vec3 camPos, SlashArc arc, float partialTick) {
        float progress = Mth.clamp((arc.age + partialTick) / (float) arc.maxAge, 0.0f, 1.0f);
        float alpha = (1.0f - progress) * (1.0f - progress) * 0.82f;
        if (alpha <= 0.02f) {
            return;
        }

        float r = ((arc.colorHex >> 16) & 0xFF) / 255.0f;
        float g = ((arc.colorHex >> 8) & 0xFF) / 255.0f;
        float b = (arc.colorHex & 0xFF) / 255.0f;

        poseStack.pushPose();
        poseStack.translate(arc.origin.x - camPos.x, arc.origin.y - camPos.y, arc.origin.z - camPos.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(-arc.yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(arc.pitchDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(arc.rollDeg));

        Matrix4f mat = poseStack.last().pose();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buf = tesselator.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);

        int segments = 20;
        float startAng = -75.0f * Mth.DEG_TO_RAD;
        float endAng = 75.0f * Mth.DEG_TO_RAD;
        float outerR = arc.radius * (0.90f + 0.25f * progress);
        float maxThick = 0.14f * (1.0f - 0.65f * progress);

        for (int i = 0; i <= segments; i++) {
            float u = i / (float) segments;
            float ang = Mth.lerp(u, startAng, endAng);
            float taper = Mth.sin(u * Mth.PI);
            float innerR = outerR - maxThick * taper;
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            float segAlpha = alpha * taper;

            buf.vertex(mat, sin * outerR, 0.0f, cos * outerR).color(r, g, b, segAlpha).endVertex();
            buf.vertex(mat, sin * innerR, 0.0f, cos * innerR).color(r * 0.85f, g * 0.6f, b * 0.65f, 0.0f).endVertex();
        }
        tesselator.end();
        poseStack.popPose();
    }

    private static void renderShockRing(PoseStack poseStack, Vec3 camPos, ShockRing ring, float partialTick) {
        float progress = Mth.clamp((ring.age + partialTick) / (float) ring.maxAge, 0.0f, 1.0f);
        float eased = 1.0f - (1.0f - progress) * (1.0f - progress) * (1.0f - progress);
        float alpha = (1.0f - progress) * 0.65f;
        if (alpha <= 0.02f) {
            return;
        }

        float r = ((ring.colorHex >> 16) & 0xFF) / 255.0f;
        float g = ((ring.colorHex >> 8) & 0xFF) / 255.0f;
        float b = (ring.colorHex & 0xFF) / 255.0f;

        float outerR = Mth.lerp(eased, ring.startRadius, ring.endRadius);
        float innerR = Math.max(0.02f, outerR - 0.055f * (1.0f - 0.5f * progress));

        poseStack.pushPose();
        poseStack.translate(ring.origin.x - camPos.x, ring.origin.y - camPos.y, ring.origin.z - camPos.z);
        Matrix4f mat = poseStack.last().pose();

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buf = tesselator.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);

        int segments = 24;
        for (int i = 0; i <= segments; i++) {
            float ang = (float) (i * Math.PI * 2.0 / segments);
            float cos = Mth.cos(ang);
            float sin = Mth.sin(ang);
            buf.vertex(mat, cos * outerR, 0.0f, sin * outerR).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, cos * innerR, 0.0f, sin * innerR).color(r, g, b, 0.0f).endVertex();
        }
        tesselator.end();
        poseStack.popPose();
    }
}
