package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.combat.ExecutionLethalHandler;
import com.chokehold.common.compat.BetterCombatCompat;
import com.chokehold.common.math.ExecutionFormula;
import com.chokehold.common.network.C2SKatanaParryPacket;
import com.chokehold.common.network.C2STryExecutePacket;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import com.chokehold.config.ExecutionClientConfig;
import com.chokehold.config.ExecutionConfig;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ExecutionKeybinds {
    private static final double MIN_LOOK_DOT = 0.5;
    private static final int MAX_CANDIDATES = 3;
    private static final int[] EMPTY_IDS = new int[0];

    private static final TagKey<EntityType<?>> EXECUTION_BLACKLIST_TAG = TagKey.create(
            Registries.ENTITY_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution_blacklist")
    );
    private static final TagKey<EntityType<?>> EXECUTION_WHITELIST_TAG = TagKey.create(
            Registries.ENTITY_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution_whitelist")
    );

    public static final KeyMapping EXECUTE_KEY = new KeyMapping(
            "key.chokehold_execution.execute",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.chokehold_execution"
    );

    /** Dedicated Katana Mikiri-Issen counter key (default Right-Click, rebindable). */
    public static final KeyMapping KATANA_PARRY_KEY = new KeyMapping(
            "key.chokehold_execution.katana_parry",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_RIGHT,
            "key.categories.chokehold_execution"
    );

    private static final int EXECUTE_BUFFER_TICKS = 6;

    private static int cachedPrimaryTargetId = -1;
    private static int[] cachedCandidateIds = EMPTY_IDS;
    private static int executeBufferTicks = 0;

    private ExecutionKeybinds() {
    }

    public static int getPreviewTargetId() {
        return cachedPrimaryTargetId;
    }

    public static void reset() {
        cachedPrimaryTargetId = -1;
        cachedCandidateIds = EMPTY_IDS;
        executeBufferTicks = 0;
    }

    public static boolean isKatanaParrySharingUseKey(Minecraft mc) {
        return mc != null && KATANA_PARRY_KEY.getKey().equals(mc.options.keyUse.getKey());
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            cachedPrimaryTargetId = -1;
            cachedCandidateIds = EMPTY_IDS;
            executeBufferTicks = 0;
            while (EXECUTE_KEY.consumeClick()) {
                // Drain clicks while GUI is open
            }
            while (KATANA_PARRY_KEY.consumeClick()) {
                // Drain clicks while GUI is open
            }
            return;
        }

        boolean needsPreview = ExecutionClientConfig.ENABLE_EXECUTE_PROMPT.get()
                || ExecutionClientConfig.ENABLE_EXECUTE_TARGET_MARKER.get();
        if (needsPreview && canPlayerInitiate(player)) {
            cachedCandidateIds = findTopCandidateIds(player);
            cachedPrimaryTargetId = cachedCandidateIds.length > 0 ? cachedCandidateIds[0] : -1;
        } else {
            cachedPrimaryTargetId = -1;
            cachedCandidateIds = EMPTY_IDS;
        }

        // Handle dedicated Katana Mikiri-Issen parry key (when NOT sharing vanilla keyUse)
        while (KATANA_PARRY_KEY.consumeClick()) {
            if (!isKatanaParrySharingUseKey(mc)
                    && ClientExecutionCache.getLocalState() == ExecutionState.IDLE
                    && !player.isUsingItem()
                    && ClientExecutionCache.getKatanaParryWindowTicks() <= 0
                    && ClientExecutionCache.getKatanaParryCooldownTicks() <= 0
                    && !hasInvalidInitiatorState(player)
                    && BetterCombatCompat.isKatanaWeapon(player)) {
                NetworkHandler.sendToServer(new C2SKatanaParryPacket());
            }
        }

        while (EXECUTE_KEY.consumeClick()) {
            if (ClientExecutionCache.getLocalState() != ExecutionState.IDLE) {
                executeBufferTicks = 0;
                continue;
            }
            if (!canPlayerInitiate(player)) {
                executeBufferTicks = 0;
                sendFailHint(player, hasInvalidInitiatorState(player)
                        ? "hud.chokehold_execution.fail_state"
                        : "hud.chokehold_execution.fail_food");
                continue;
            }
            executeBufferTicks = EXECUTE_BUFFER_TICKS;
        }

        if (executeBufferTicks > 0) {
            if (ClientExecutionCache.getLocalState() != ExecutionState.IDLE || !canPlayerInitiate(player)) {
                executeBufferTicks = 0;
            } else {
                int[] candidateIds = needsPreview
                        ? cachedCandidateIds
                        : findTopCandidateIds(player);
                if (candidateIds.length > 0) {
                    NetworkHandler.sendToServer(new C2STryExecutePacket(candidateIds));
                    executeBufferTicks = 0;
                } else {
                    executeBufferTicks--;
                    if (executeBufferTicks == 0) {
                        sendFailHint(player, "hud.chokehold_execution.fail_no_target");
                    }
                }
            }
        }
    }

    public static boolean hasInvalidInitiatorState(LocalPlayer player) {
        return !player.isAlive()
                || player.isSpectator()
                || player.isPassenger()
                || player.isSleeping()
                || player.isSwimming()
                || player.isFallFlying();
    }

    private static boolean canPlayerInitiate(LocalPlayer player) {
        if (ClientExecutionCache.getLocalState() != ExecutionState.IDLE || hasInvalidInitiatorState(player)) {
            return false;
        }
        boolean consumesFood = !player.isCreative() && !player.isSpectator();
        return !consumesFood || player.getFoodData().getFoodLevel() >= ExecutionConfig.MIN_FOOD_LEVEL.get();
    }

    private static void sendFailHint(LocalPlayer player, String translationKey) {
        if (ExecutionClientConfig.ENABLE_EXECUTE_FAIL_HINT.get()) {
            player.displayClientMessage(Component.translatable(translationKey), true);
        }
    }

    private record ScoredCandidate(int entityId, double score) {
    }

    private static int[] findTopCandidateIds(LocalPlayer player) {
        ExecutionStyle style = BetterCombatCompat.resolveStyle(player);
        double maxVertical = ExecutionConfig.MAX_VERTICAL_DIFF.get();
        double maxRange = ExecutionFormula.maxHorizontalRange(player.getAttributeValue(Attributes.MOVEMENT_SPEED), style);
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle().normalize();
        AABB searchBox = player.getBoundingBox().inflate(maxRange, maxVertical, maxRange);

        List<LivingEntity> candidates = player.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                entity -> entity != player && entity.isAlive() && !entity.isSpectator()
        );

        List<ScoredCandidate> scored = new ArrayList<>();

        for (LivingEntity candidate : candidates) {
            double dY = Math.abs(candidate.getY() - player.getY());
            if (dY >= maxVertical) {
                continue;
            }

            double horizDist = Math.hypot(candidate.getX() - player.getX(), candidate.getZ() - player.getZ());
            if (horizDist > maxRange) {
                continue;
            }

            if (candidate.getType().is(EXECUTION_BLACKLIST_TAG) || ExecutionLethalHandler.isBossEntity(candidate)) {
                continue;
            }
            if (!candidate.getType().is(EXECUTION_WHITELIST_TAG) && !isDefaultHumanoidOrQualifiedTarget(candidate)) {
                continue;
            }
            if (!ExecutionFormula.isValidHeightRatio(player.getBbHeight(), candidate.getBbHeight())) {
                continue;
            }

            if (candidate instanceof Player targetPlayer) {
                if (!ExecutionConfig.ENABLE_PVP_EXECUTION.get()) {
                    continue;
                }
                if (ExecutionConfig.REQUIRE_SNEAK_FOR_PVP.get() && !player.isCrouching()) {
                    continue;
                }
                Vec3 look = targetPlayer.getLookAngle();
                Vec3 toInitiator = player.position().subtract(targetPlayer.position());
                if (!ExecutionFormula.isWithinRearBlindSpot(
                        look.x, look.z,
                        toInitiator.x, toInitiator.z,
                        ExecutionConfig.PVP_BACKSTAB_ANGLE_DEGREES.get()
                )) {
                    continue;
                }
            } else if (candidate instanceof Mob mob) {
                if (mob.getTarget() != null) {
                    continue;
                }
                if (ExecutionConfig.REQUIRE_SNEAK_OR_BACKSTAB_FOR_PVE.get() && !player.isCrouching()) {
                    Vec3 look = mob.getLookAngle();
                    Vec3 toInitiator = player.position().subtract(mob.position());
                    if (!ExecutionFormula.isWithinRearBlindSpot(
                            look.x, look.z,
                            toInitiator.x, toInitiator.z,
                            ExecutionConfig.PVE_BACKSTAB_ANGLE_DEGREES.get()
                    )) {
                        continue;
                    }
                }
            }

            Vec3 targetCenter = candidate.getBoundingBox().getCenter();
            Vec3 toTarget = targetCenter.subtract(eyePos);
            double len = toTarget.length();
            if (len < 1.0e-4) {
                continue;
            }

            double dot = lookVec.dot(toTarget.scale(1.0 / len));
            if (dot < MIN_LOOK_DOT) {
                continue;
            }

            HitResult los = player.level().clip(new ClipContext(
                    eyePos,
                    targetCenter,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    player
            ));
            if (los.getType() != HitResult.Type.MISS) {
                continue;
            }

            double humanoidBonus = isVanillaHumanoid(candidate) ? 1.0 : 0.0;
            double score = dot - (horizDist / Math.max(1.0, maxRange)) * 0.25 + humanoidBonus;
            scored.add(new ScoredCandidate(candidate.getId(), score));
        }

        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
        int count = Math.min(MAX_CANDIDATES, scored.size());
        int[] ids = new int[count];
        for (int i = 0; i < count; i++) {
            ids[i] = scored.get(i).entityId();
        }
        return ids;
    }

    private static boolean isVanillaHumanoid(LivingEntity target) {
        return target instanceof Player
                || target instanceof AbstractVillager
                || target instanceof AbstractIllager
                || target instanceof Zombie
                || target instanceof AbstractSkeleton
                || target instanceof Piglin
                || target instanceof PiglinBrute
                || target instanceof EnderMan
                || target instanceof Witch;
    }

    private static boolean isDefaultHumanoidOrQualifiedTarget(LivingEntity target) {
        if (isVanillaHumanoid(target)) {
            return true;
        }
        return ExecutionConfig.ALLOW_ALL_QUALIFIED_MOBS.get()
                && target instanceof Mob mob
                && (mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER);
    }
}
