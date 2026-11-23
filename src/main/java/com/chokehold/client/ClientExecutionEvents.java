package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.network.S2CExecutionEffectPacket;
import com.chokehold.common.network.S2CSyncSessionPacket;
import com.chokehold.common.sound.ExecutionSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientExecutionEvents {
    private ClientExecutionEvents() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            S2CSyncSessionPacket.setHandler(ClientExecutionCache::handleSyncPacket);
            S2CExecutionEffectPacket.setHandler(ClientExecutionEvents::handleEffectPacket);
        });
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(ExecutionKeybinds.EXECUTE_KEY);
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("execution_hud", new ExecutionHudOverlay());
    }

    private static void handleEffectPacket(S2CExecutionEffectPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        Entity target = level.getEntity(pkt.getTargetId());
        Entity initiator = level.getEntity(pkt.getInitiatorId());
        Vec3 pos = target != null
                ? target.getEyePosition()
                : (initiator != null ? initiator.getEyePosition() : (mc.player != null ? mc.player.getEyePosition() : Vec3.ZERO));

        boolean involvesLocal = mc.player != null
                && (mc.player.getId() == pkt.getInitiatorId() || mc.player.getId() == pkt.getTargetId());

        switch (pkt.getEffectType()) {
            case DASH_HIT -> {
                if (involvesLocal) {
                    ExecutionCameraController.onGrappleLocked();
                }
                playSound(level, pos, ExecutionSounds.GRAPPLE_STRAIN.get(), 0.9f, 1.0f);
                spawnParticles(level, ParticleTypes.CLOUD, pos, 8, 0.25, 0.05);
                spawnParticles(level, ParticleTypes.CRIT, pos, 6, 0.20, 0.15);
            }
            case GRAPPLE_STRUGGLE -> {
                if (involvesLocal) {
                    ExecutionCameraController.addTrauma(0.25f * Math.max(0.5f, pkt.getIntensity()));
                }
                playSound(level, pos, ExecutionSounds.GRAPPLE_STRAIN.get(), 0.65f, 0.95f + level.random.nextFloat() * 0.15f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 4, 0.22, 0.10);
            }
            case GRAPPLE_DIR_SWITCH -> {
                if (involvesLocal) {
                    int dir = pkt.getIntensity() >= 0.0f ? 1 : -1;
                    ExecutionCameraController.onDirectionImpulse(dir);
                }
            }
            case IMPACT_EXTERNAL_HIT -> {
                if (involvesLocal) {
                    ExecutionCameraController.addTrauma(0.65f);
                }
                playSound(level, pos, ExecutionSounds.GRAPPLE_BREAK.get(), 0.9f, 0.9f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 10, 0.30, 0.20);
            }
            case IMPACT_FINISHER -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerFinisherImpact();
                }
            }
            case FINISHER_NECK -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerFinisherImpact();
                }
                playSound(level, pos, ExecutionSounds.NECK_SNAP.get(), 1.0f, 1.0f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 14, 0.25, 0.25);
                spawnParticles(level, ParticleTypes.CLOUD, pos, 6, 0.20, 0.04);
            }
            case FINISHER_WEAPON -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerFinisherImpact();
                }
                playSound(level, pos, ExecutionSounds.WEAPON_EXECUTE.get(), 1.0f, 1.0f);
                level.addParticle(ParticleTypes.SWEEP_ATTACK, pos.x, pos.y - 0.2, pos.z, 0.0, 0.0, 0.0);
                spawnParticles(level, ParticleTypes.CRIT, pos, 16, 0.30, 0.30);
            }
            case TOTEM_SAVED -> {
                if (involvesLocal) {
                    ExecutionCameraController.addTrauma(0.45f);
                }
                playSound(level, pos, ExecutionSounds.GRAPPLE_BREAK.get(), 0.85f, 1.15f);
                spawnParticles(level, ParticleTypes.CLOUD, pos, 10, 0.35, 0.08);
            }
        }
    }

    private static void playSound(ClientLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    private static void spawnParticles(ClientLevel level, ParticleOptions type, Vec3 pos, int count, double spread, double speed) {
        for (int i = 0; i < count; i++) {
            double ox = (level.random.nextDouble() - 0.5) * spread * 2.0;
            double oy = (level.random.nextDouble() - 0.5) * spread * 2.0;
            double oz = (level.random.nextDouble() - 0.5) * spread * 2.0;
            double vx = (level.random.nextDouble() - 0.5) * speed;
            double vy = (level.random.nextDouble() - 0.5) * speed;
            double vz = (level.random.nextDouble() - 0.5) * speed;
            level.addParticle(type, pos.x + ox, pos.y + oy, pos.z + oz, vx, vy, vz);
        }
    }

    @Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeEvents {
        private ForgeEvents() {
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            ClientExecutionCache.tick();
            ExecutionCameraController.tick();
            ExecutionKeybinds.onClientTick();
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientExecutionCache.clear();
        }
    }
}
