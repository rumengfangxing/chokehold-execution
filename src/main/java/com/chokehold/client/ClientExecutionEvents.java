package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.client.anim.ExecutionAnimationRegistry;
import com.chokehold.client.compat.PlayerAnimatorCompat;
import com.chokehold.client.vfx.ExecutionVfxRenderer;
import com.chokehold.common.network.S2CExecutionEffectPacket;
import com.chokehold.common.network.S2CSyncSessionPacket;
import com.chokehold.common.sound.ExecutionSounds;
import com.chokehold.config.ExecutionConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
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
        event.register(ExecutionKeybinds.KATANA_PARRY_KEY);
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("execution_hud", new ExecutionHudOverlay());
    }

    @SubscribeEvent
    public static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> {
            ExecutionHudOverlay.reloadResourceFlags(rm);
            ExecutionAnimationRegistry.reload(rm);
        });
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
        Vec3 footPos = target != null ? target.position() : pos.subtract(0.0, 1.2, 0.0);
        float yaw = initiator != null ? initiator.getYRot() : (target != null ? target.getYRot() : 0.0f);

        boolean involvesLocal = mc.player != null
                && (mc.player.getId() == pkt.getInitiatorId() || mc.player.getId() == pkt.getTargetId());

        switch (pkt.getEffectType()) {
            case DASH_HIT -> {
                if (involvesLocal) {
                    ExecutionCameraController.onGrappleLocked();
                }
                ExecutionVfxRenderer.spawnGroundDust(level, footPos, 0.75f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 5, 0.18, 0.12);
            }
            case GRAPPLE_STRUGGLE -> {
                if (involvesLocal) {
                    ExecutionCameraController.addTrauma(0.25f * Math.max(0.5f, pkt.getIntensity()));
                }
                ExecutionVfxRenderer.spawnGroundDust(level, footPos, 0.35f * Math.max(0.5f, pkt.getIntensity()));
            }
            case GRAPPLE_DIR_SWITCH -> {
                if (involvesLocal) {
                    int dir = pkt.getIntensity() >= 0.0f ? 1 : -1;
                    ExecutionCameraController.onDirectionImpulse(dir);
                }
                ExecutionVfxRenderer.spawnGroundDust(level, footPos, 0.30f);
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
                ExecutionVfxRenderer.spawnGroundDust(level, footPos, 0.65f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 8, 0.20, 0.22);
            }
            case FINISHER_WEAPON -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerFinisherImpact();
                }
                ExecutionVfxRenderer.spawnBloodBurst(level, pos.subtract(0.0, 0.2, 0.0), yaw, 0.75f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 10, 0.25, 0.24);
            }
            case HEAVY_WOUND -> {
                if (involvesLocal) {
                    ClientExecutionCache.triggerSubImpact(0.85f);
                }
                ExecutionVfxRenderer.spawnShockRing(pos, 0xFFE6C88A, 0.95f);
                ExecutionVfxRenderer.spawnGroundDust(level, footPos, 0.80f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 14, 0.35, 0.28);
            }
            case KATANA_PARRY_START -> {
                if (involvesLocal) {
                    ClientExecutionCache.onKatanaParryStart(ExecutionConfig.KATANA_PARRY_WINDOW_TICKS.get());
                    ExecutionCameraController.addTrauma(0.12f);
                }
                spawnParticles(level, ParticleTypes.CRIT, pos, 4, 0.22, 0.14);
            }
            case KATANA_PARRY_SUCCESS -> {
                if (involvesLocal) {
                    ClientExecutionCache.onKatanaParrySuccess(ExecutionConfig.KATANA_PARRY_SUCCESS_COOLDOWN_TICKS.get());
                    ClientExecutionCache.triggerSubImpact(1.0f);
                }
                ExecutionVfxRenderer.spawnShockRing(pos, 0xFFE8F2FF, 1.15f);
                ExecutionVfxRenderer.spawnSlashArc(pos, yaw, 14.0f, 0.0f, 0xFFE8F2FF, 1.05f);
                spawnParticles(level, ParticleTypes.CRIT, pos, 12, 0.30, 0.22);
            }
            case KATANA_PARRY_FAIL -> {
                if (involvesLocal) {
                    ClientExecutionCache.onKatanaParryFail(ExecutionConfig.KATANA_PARRY_FAIL_COOLDOWN_TICKS.get());
                    ExecutionCameraController.addTrauma(0.18f);
                }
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
            PlayerAnimatorCompat.tickActiveSessions();
            ExecutionCameraController.tick();
            ExecutionVfxRenderer.tick();
            ExecutionKeybinds.onClientTick();
        }

        @SubscribeEvent
        public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientExecutionCache.clear();
        }

        @SubscribeEvent
        public static void onClientClone(ClientPlayerNetworkEvent.Clone event) {
            ClientExecutionCache.clear();
        }

        @SubscribeEvent
        public static void onLevelUnload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) {
                ClientExecutionCache.clear();
            }
        }
    }
}
