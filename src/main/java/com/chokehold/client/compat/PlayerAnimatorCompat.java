package com.chokehold.client.compat;

import com.chokehold.ChokeholdMod;
import com.chokehold.client.ClientExecutionCache;
import com.chokehold.client.anim.ExecutionAnimationRegistry;
import com.chokehold.client.anim.ExecutionClip;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-dependency reflection bridge for KosmX's playerAnimator (1.20.1 Forge).
 * Automatically loads standard Blockbench / GeckoLib 1.8.0 player animations from
 * {@code assets/chokehold_execution/player_animation/<clip_id>.json} and plays them
 * on a high-priority layer (2000, above Better Combat's 1000).
 *
 * When a matching player_animation JSON exists for the active clip (or grapple stance),
 * {@link com.chokehold.client.ExecutionAnimationHandler} yields the initiator's bones
 * and held weapon to playerAnimator; otherwise it falls back seamlessly to the built-in
 * JSON + ItemInHandLayerMixin pipeline.
 */
public final class PlayerAnimatorCompat {
    private static final String PLAYER_ANIMATOR_MOD_ID = "playeranimator";
    private static final int ANIMATION_LAYER_PRIORITY = 2000;

    private static volatile boolean initialized = false;
    private static volatile boolean loaded = false;

    @Nullable
    private static Method getPlayerAnimLayerMethod;
    @Nullable
    private static Method addAnimLayerMethod;
    @Nullable
    private static Method getAnimationMethod;
    @Nullable
    private static Constructor<?> modifierLayerCtor;
    @Nullable
    private static Method replaceWithFadeMethod;
    @Nullable
    private static Method setAnimationMethod;
    @Nullable
    private static Method isActiveMethod;
    @Nullable
    private static Constructor<?> keyframePlayerCtor;
    @Nullable
    private static Method standardFadeInMethod;
    @Nullable
    private static Object easeInOutSine;

    private static final Map<AbstractClientPlayer, Object> PLAYER_LAYERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Integer, String> ACTIVE_ANIM_KEYS = new ConcurrentHashMap<>();

    private PlayerAnimatorCompat() {
    }

    public static boolean isLoaded() {
        ensureInit();
        return loaded;
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (PlayerAnimatorCompat.class) {
            if (initialized) {
                return;
            }
            try {
                if (ModList.get() != null && ModList.get().isLoaded(PLAYER_ANIMATOR_MOD_ID)) {
                    Class<?> accessClass = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess");
                    Class<?> stackClass = Class.forName("dev.kosmx.playerAnim.api.layered.AnimationStack");
                    Class<?> registryClass = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationRegistry");
                    Class<?> iAnimClass = Class.forName("dev.kosmx.playerAnim.api.layered.IAnimation");
                    Class<?> modifierLayerClass = Class.forName("dev.kosmx.playerAnim.api.layered.ModifierLayer");
                    Class<?> keyframeAnimClass = Class.forName("dev.kosmx.playerAnim.core.data.KeyframeAnimation");
                    Class<?> keyframePlayerClass = Class.forName("dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer");
                    Class<?> fadeModClass = Class.forName("dev.kosmx.playerAnim.api.layered.modifier.AbstractFadeModifier");
                    Class<?> easeClass = Class.forName("dev.kosmx.playerAnim.core.util.Ease");

                    getPlayerAnimLayerMethod = accessClass.getMethod("getPlayerAnimLayer", AbstractClientPlayer.class);
                    addAnimLayerMethod = stackClass.getMethod("addAnimLayer", int.class, iAnimClass);
                    getAnimationMethod = registryClass.getMethod("getAnimation", ResourceLocation.class);
                    modifierLayerCtor = modifierLayerClass.getConstructor();
                    replaceWithFadeMethod = modifierLayerClass.getMethod("replaceAnimationWithFade", fadeModClass, iAnimClass);
                    setAnimationMethod = modifierLayerClass.getMethod("setAnimation", iAnimClass);
                    isActiveMethod = modifierLayerClass.getMethod("isActive");
                    keyframePlayerCtor = keyframePlayerClass.getConstructor(keyframeAnimClass);
                    standardFadeInMethod = fadeModClass.getMethod("standardFadeIn", int.class, easeClass);

                    for (Object constant : easeClass.getEnumConstants()) {
                        if ("INOUTSINE".equals(constant.toString())) {
                            easeInOutSine = constant;
                            break;
                        }
                    }

                    loaded = true;
                    ChokeholdMod.LOGGER.info("playerAnimator detected: Blockbench/GeckoLib player_animation bridge enabled.");
                }
            } catch (Throwable t) {
                loaded = false;
                ChokeholdMod.LOGGER.warn("playerAnimator detected but soft bridge failed to initialize: {}", t.toString());
            }
            initialized = true;
        }
    }

    /**
     * Synchronizes all active client execution sessions with playerAnimator each client tick.
     */
    public static void tickActiveSessions() {
        if (!isLoaded()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            clear();
            return;
        }

        Set<Integer> activeInitiators = new HashSet<>();
        for (ClientExecutionCache.SessionSnapshot session : ClientExecutionCache.getActiveSessions()) {
            if (!session.active()) {
                continue;
            }
            int initiatorId = session.initiatorId();
            Entity entity = level.getEntity(initiatorId);
            if (!(entity instanceof AbstractClientPlayer player)) {
                continue;
            }

            String desiredAnimId = resolvePlayerAnimationId(session);
            if (desiredAnimId == null) {
                stopForPlayer(player);
                continue;
            }

            Object keyframeAnim = lookupAnimation(desiredAnimId);
            if (keyframeAnim == null) {
                stopForPlayer(player);
                continue;
            }

            activeInitiators.add(initiatorId);
            String stateKey = desiredAnimId + "#" + session.state().name() + "#" + session.variantSeed();
            if (!stateKey.equals(ACTIVE_ANIM_KEYS.get(initiatorId))) {
                playAnimation(player, keyframeAnim, stateKey, session.state() == ExecutionState.EXECUTING ? 2 : 4);
            }
        }

        // Fade out any player whose execution ended
        for (Integer trackedId : new HashSet<>(ACTIVE_ANIM_KEYS.keySet())) {
            if (!activeInitiators.contains(trackedId)) {
                Entity entity = level.getEntity(trackedId);
                if (entity instanceof AbstractClientPlayer player) {
                    stopForPlayer(player);
                } else {
                    ACTIVE_ANIM_KEYS.remove(trackedId);
                }
            }
        }
    }

    /**
     * Returns true when playerAnimator is currently driving the given entity's execution animation.
     */
    public static boolean isPlayingFor(@Nullable LivingEntity entity) {
        if (!isLoaded() || !(entity instanceof AbstractClientPlayer player)) {
            return false;
        }
        if (!ACTIVE_ANIM_KEYS.containsKey(player.getId())) {
            return false;
        }
        Object layer = PLAYER_LAYERS.get(player);
        if (layer == null || isActiveMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isActiveMethod.invoke(layer));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void clear() {
        ACTIVE_ANIM_KEYS.clear();
        synchronized (PLAYER_LAYERS) {
            for (Object layer : PLAYER_LAYERS.values()) {
                stopLayer(layer);
            }
        }
    }

    @Nullable
    private static String resolvePlayerAnimationId(ClientExecutionCache.SessionSnapshot session) {
        ExecutionState state = session.state();
        ExecutionStyle style = session.executionStyle() != null ? session.executionStyle() : ExecutionStyle.UNARMED;
        if (state == ExecutionState.GRAPPLING) {
            if (session.inPlaceCharge() || style == ExecutionStyle.KATANA) {
                return "katana_iai_charge";
            }
            return "grapple_" + style.name().toLowerCase(Locale.ROOT);
        }
        if (state == ExecutionState.EXECUTING) {
            ExecutionClip clip = ExecutionAnimationRegistry.getClip(style, session.variantSeed(), session.woundOnly());
            if (clip != null) {
                return clip.getId();
            }
        }
        return null;
    }

    @Nullable
    private static Object lookupAnimation(String animName) {
        if (getAnimationMethod == null) {
            return null;
        }
        try {
            return getAnimationMethod.invoke(null, new ResourceLocation(ChokeholdMod.MOD_ID, animName));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Object getOrCreateLayer(AbstractClientPlayer player) {
        Object existing = PLAYER_LAYERS.get(player);
        if (existing != null) {
            return existing;
        }
        if (getPlayerAnimLayerMethod == null || addAnimLayerMethod == null || modifierLayerCtor == null) {
            return null;
        }
        try {
            Object stack = getPlayerAnimLayerMethod.invoke(null, player);
            Object layer = modifierLayerCtor.newInstance();
            addAnimLayerMethod.invoke(stack, ANIMATION_LAYER_PRIORITY, layer);
            PLAYER_LAYERS.put(player, layer);
            return layer;
        } catch (Throwable t) {
            ChokeholdMod.LOGGER.debug("Failed to attach playerAnimator layer: {}", t.toString());
            return null;
        }
    }

    private static void playAnimation(AbstractClientPlayer player, Object keyframeAnim, String stateKey, int fadeTicks) {
        Object layer = getOrCreateLayer(player);
        if (layer == null || keyframePlayerCtor == null) {
            return;
        }
        try {
            Object animPlayer = keyframePlayerCtor.newInstance(keyframeAnim);
            if (replaceWithFadeMethod != null && standardFadeInMethod != null && easeInOutSine != null && fadeTicks > 0) {
                Object fade = standardFadeInMethod.invoke(null, fadeTicks, easeInOutSine);
                replaceWithFadeMethod.invoke(layer, fade, animPlayer);
            } else if (setAnimationMethod != null) {
                setAnimationMethod.invoke(layer, animPlayer);
            }
            ACTIVE_ANIM_KEYS.put(player.getId(), stateKey);
        } catch (Throwable t) {
            ChokeholdMod.LOGGER.debug("Failed to start playerAnimator clip {}: {}", stateKey, t.toString());
        }
    }

    private static void stopForPlayer(AbstractClientPlayer player) {
        ACTIVE_ANIM_KEYS.remove(player.getId());
        Object layer = PLAYER_LAYERS.get(player);
        if (layer != null) {
            stopLayer(layer);
        }
    }

    private static void stopLayer(Object layer) {
        try {
            if (replaceWithFadeMethod != null && standardFadeInMethod != null && easeInOutSine != null) {
                Object fade = standardFadeInMethod.invoke(null, 4, easeInOutSine);
                replaceWithFadeMethod.invoke(layer, fade, null);
            } else if (setAnimationMethod != null) {
                setAnimationMethod.invoke(layer, new Object[]{null});
            }
        } catch (Throwable ignored) {
        }
    }
}
