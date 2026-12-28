package com.chokehold.common.event;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.combat.ExecutionLethalHandler;
import com.chokehold.common.compat.BetterCombatCompat;
import com.chokehold.common.math.ExecutionFormula;
import com.chokehold.common.network.C2SGrappleInputPacket;
import com.chokehold.common.network.C2SKatanaParryPacket;
import com.chokehold.common.network.C2STryExecutePacket;
import com.chokehold.common.state.ExecutionManager;
import com.chokehold.common.state.ExecutionSession;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import com.chokehold.config.ExecutionConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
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
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Handles server-side packet wiring, trigger validation, Katana Mikiri-Issen attack interception,
 * damage reduction during dash/finisher, third-party hit interference, and safety cleanup.
 */
public final class ExecutionServerEvents {

    private static final TagKey<EntityType<?>> EXECUTION_BLACKLIST_TAG = TagKey.create(
            Registries.ENTITY_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution_blacklist")
    );

    private static final TagKey<EntityType<?>> EXECUTION_WHITELIST_TAG = TagKey.create(
            Registries.ENTITY_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution_whitelist")
    );

    private ExecutionServerEvents() {
    }

    @Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBusEvents {
        @SubscribeEvent
        public static void onCommonSetup(FMLCommonSetupEvent event) {
            event.enqueueWork(() -> {
                C2STryExecutePacket.setHandler(ExecutionServerEvents::handleTryExecute);
                C2SGrappleInputPacket.setHandler((pkt, player) ->
                        ExecutionManager.getInstance().handleGrappleInput(
                                player,
                                pkt.isLeftHeld(),
                                pkt.isRightHeld(),
                                pkt.isReleasePressed()
                        )
                );
                C2SKatanaParryPacket.setHandler(player ->
                        ExecutionManager.getInstance().startKatanaParry(player)
                );
            });
        }
    }

    @Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class ForgeBusEvents {

        @SubscribeEvent
        public static void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase == TickEvent.Phase.END) {
                ExecutionManager.getInstance().tickAll(event.getServer());
            }
        }

        @SubscribeEvent
        public static void onLivingTick(LivingEvent.LivingTickEvent event) {
            LivingEntity entity = event.getEntity();
            if (entity.level().isClientSide) {
                return;
            }
            ExecutionSession session = ExecutionManager.getInstance().getSessionByTarget(entity.getUUID());
            if (session != null && !session.isInPlaceCharge()
                    && (session.getState() == ExecutionState.GRAPPLING
                    || (session.getState() == ExecutionState.EXECUTING && !(session.isWoundOnly() && session.isLethalSettled())))) {
                if (entity instanceof Mob mob) {
                    mob.getNavigation().stop();
                }
                Vec3 vel = entity.getDeltaMovement();
                entity.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
            }
        }

        @SubscribeEvent
        public static void onLivingChangeTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event) {
            LivingEntity entity = event.getEntity();
            if (entity.level().isClientSide || event.getNewTarget() == null) {
                return;
            }
            ExecutionSession session = ExecutionManager.getInstance().getSessionByTarget(entity.getUUID());
            if (session != null && !session.isInPlaceCharge()
                    && (session.getState() == ExecutionState.GRAPPLING
                    || (session.getState() == ExecutionState.EXECUTING && !(session.isWoundOnly() && session.isLethalSettled())))) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onLivingAttack(LivingAttackEvent event) {
            LivingEntity victim = event.getEntity();
            if (victim.level().isClientSide) {
                return;
            }
            ExecutionManager manager = ExecutionManager.getInstance();

            // 0. Physically grappled or executing targets cannot counter-attack while restrained
            Entity rawAttacker = event.getSource().getEntity();
            if (rawAttacker instanceof LivingEntity restrainedAttacker) {
                ExecutionSession attackerSession = manager.getSessionByTarget(restrainedAttacker.getUUID());
                if (attackerSession != null && !attackerSession.isInPlaceCharge()
                        && (attackerSession.getState() == ExecutionState.GRAPPLING
                        || (attackerSession.getState() == ExecutionState.EXECUTING
                        && !(attackerSession.isWoundOnly() && attackerSession.isLethalSettled())))) {
                    event.setCanceled(true);
                    return;
                }
            }

            // 1. Katana Mikiri-Issen parry window: cancel incoming DIRECT melee hit & immediately launch flash strike!
            if (victim instanceof ServerPlayer sp && manager.isInKatanaParryWindow(sp.getUUID())) {
                Entity attackerEntity = event.getSource().getEntity();
                Entity directEntity = event.getSource().getDirectEntity();
                if (attackerEntity instanceof LivingEntity attacker
                        && attacker != sp
                        && directEntity == attackerEntity
                        && !event.getSource().isIndirect()
                        && manager.tryTriggerKatanaCounter(sp, attacker)) {
                    event.setCanceled(true);
                    return;
                }
            }

            // 2. Optional full invulnerability during EXECUTING (disabled by default in favor of damage reduction)
            if (manager.isInitiatorInvulnerable(victim.getUUID())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onLivingDamage(LivingDamageEvent event) {
            LivingEntity victim = event.getEntity();
            if (victim.level().isClientSide || event.getAmount() <= 0.0F) {
                return;
            }
            ExecutionSession session = ExecutionManager.getInstance().getSessionByInitiator(victim.getUUID());
            if (session == null) {
                return;
            }

            if (session.getState() == ExecutionState.DASHING) {
                double dr = ExecutionConfig.DASHING_DAMAGE_REDUCTION.get();
                event.setAmount((float) Math.max(0.0, event.getAmount() * (1.0 - dr)));
            } else if (session.getState() == ExecutionState.EXECUTING && !ExecutionConfig.EXECUTING_INVULNERABLE.get()) {
                double dr = ExecutionConfig.EXECUTING_DAMAGE_REDUCTION.get();
                event.setAmount((float) Math.max(0.0, event.getAmount() * (1.0 - dr)));
            } else if (session.getState() == ExecutionState.GRAPPLING) {
                ExecutionManager.getInstance().handleExternalHit(victim, event.getAmount());
            }
        }

        @SubscribeEvent
        public static void onLivingKnockBack(LivingKnockBackEvent event) {
            LivingEntity entity = event.getEntity();
            if (entity.level().isClientSide) {
                return;
            }
            ExecutionSession initSession = ExecutionManager.getInstance().getSessionByInitiator(entity.getUUID());
            if (initSession != null && (initSession.getState() == ExecutionState.DASHING
                    || (initSession.getState() == ExecutionState.EXECUTING && !(initSession.isWoundOnly() && initSession.isLethalSettled())))) {
                event.setCanceled(true);
                return;
            }
            ExecutionSession targetSession = ExecutionManager.getInstance().getSessionByTarget(entity.getUUID());
            if (targetSession != null && !targetSession.isInPlaceCharge()
                    && (targetSession.getState() == ExecutionState.GRAPPLING
                    || (targetSession.getState() == ExecutionState.EXECUTING && !(targetSession.isWoundOnly() && targetSession.isLethalSettled())))) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onAttackEntity(AttackEntityEvent event) {
            if (!event.getEntity().level().isClientSide && isControlLocked(event.getEntity())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
            if (!event.getEntity().level().isClientSide && isControlLocked(event.getEntity())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
            if (!event.getEntity().level().isClientSide && isControlLocked(event.getEntity())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
            if (!event.getEntity().level().isClientSide && isControlLocked(event.getEntity())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onUseItemStart(LivingEntityUseItemEvent.Start event) {
            if (!event.getEntity().level().isClientSide && ExecutionManager.getInstance().isParticipating(event.getEntity().getUUID())) {
                event.setCanceled(true);
            }
        }

        @SubscribeEvent
        public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            abortPlayerSession(event.getEntity());
            ExecutionManager.getInstance().cleanupPlayer(event.getEntity().getUUID());
        }

        @SubscribeEvent
        public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            abortPlayerSession(event.getEntity());
            ExecutionManager.getInstance().clearKatanaParryWindow(event.getEntity().getUUID());
        }

        @SubscribeEvent
        public static void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
            if (!event.getEntity().level().isClientSide && event.getEntity() instanceof ServerPlayer sp) {
                ExecutionManager.getInstance().clearKatanaParryWindow(sp.getUUID());
            }
        }

        @SubscribeEvent
        public static void onServerStopping(ServerStoppingEvent event) {
            ExecutionManager.getInstance().clearAll();
        }
    }

    private static boolean isControlLocked(Player player) {
        ExecutionSession session = ExecutionManager.getInstance().getSessionForEntity(player.getUUID());
        if (session == null || session.getState() == ExecutionState.IDLE) {
            return false;
        }
        boolean isTarget = session.getTargetUuid().equals(player.getUUID());
        if (isTarget && session.isInPlaceCharge() && session.getState() == ExecutionState.GRAPPLING) {
            return false;
        }
        if (isTarget && session.isWoundOnly() && session.isLethalSettled()) {
            return false;
        }
        return true;
    }

    private static void abortPlayerSession(Player player) {
        ExecutionManager manager = ExecutionManager.getInstance();
        ExecutionSession session = manager.getSessionForEntity(player.getUUID());
        if (session != null) {
            net.minecraft.server.MinecraftServer server = player.getServer();
            Player initiator = server != null
                    ? server.getPlayerList().getPlayer(session.getInitiatorUuid())
                    : (session.getInitiatorUuid().equals(player.getUUID()) ? player : null);
            LivingEntity target = manager.findTargetInServer(server, session);
            if (target == null && session.getTargetUuid().equals(player.getUUID())) {
                target = player;
            }
            manager.abortSession(session, initiator, target, false, false, false);
        }
    }

    private static void handleTryExecute(C2STryExecutePacket pkt, ServerPlayer player) {
        ExecutionManager manager = ExecutionManager.getInstance();

        if (manager.isParticipating(player.getUUID()) || manager.isOnCooldown(player.getUUID())) {
            return;
        }
        if (player.isPassenger() || player.isSleeping() || player.isSwimming() || player.isFallFlying()) {
            return;
        }
        boolean consumesFood = !player.isCreative() && !player.isSpectator();
        if (consumesFood && player.getFoodData().getFoodLevel() < ExecutionConfig.MIN_FOOD_LEVEL.get()) {
            return;
        }

        ExecutionStyle style = BetterCombatCompat.resolveStyle(player);
        double moveSpeed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double maxRange = ExecutionFormula.maxHorizontalRange(moveSpeed, style)
                + ExecutionConfig.SERVER_RANGE_GRACE.get();

        for (int targetEntityId : pkt.getTargetEntityIds()) {
            Entity targetEntity = player.level().getEntity(targetEntityId);
            if (!(targetEntity instanceof LivingEntity target) || target == player) {
                continue;
            }
            if (target.isRemoved() || !target.isAlive() || manager.isParticipating(target.getUUID())) {
                continue;
            }

            double dY = Math.abs(target.getY() - player.getY());
            if (dY >= ExecutionConfig.MAX_VERTICAL_DIFF.get()) {
                continue;
            }

            double horizDist = Math.hypot(target.getX() - player.getX(), target.getZ() - player.getZ());
            if (horizDist > maxRange) {
                continue;
            }

            HitResult los = player.level().clip(new ClipContext(
                    player.getEyePosition(),
                    target.getBoundingBox().getCenter(),
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    player
            ));
            if (los.getType() != HitResult.Type.MISS) {
                continue;
            }

            if (target.getType().is(EXECUTION_BLACKLIST_TAG) || ExecutionLethalHandler.isBossEntity(target)) {
                continue;
            }
            if (!target.getType().is(EXECUTION_WHITELIST_TAG) && !isDefaultHumanoidTarget(target)) {
                continue;
            }
            if (!ExecutionFormula.isValidHeightRatio(player.getBbHeight(), target.getBbHeight())) {
                continue;
            }

            if (target instanceof Player targetPlayer) {
                if (!ExecutionConfig.ENABLE_PVP_EXECUTION.get()
                        || targetPlayer.isCreative()
                        || targetPlayer.isSpectator()) {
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
            } else if (target instanceof Mob mob) {
                if (mob.getTarget() != null) {
                    continue;
                }
                if (mob.getLastHurtByMob() == player
                        && (mob.tickCount - mob.getLastHurtByMobTimestamp()) < ExecutionConfig.AGGRO_MEMORY_TICKS.get()) {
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

            if (consumesFood) {
                consumeFoodOrSaturation(player, ExecutionConfig.FOOD_COST.get());
            }

            if (style.usesInPlaceCharge()) {
                manager.startKatanaCharge(player, target);
            } else if (horizDist <= ExecutionConfig.INSTANT_SNAP_DISTANCE.get()) {
                manager.startInstantGrapple(player, target);
            } else {
                int dashTicks = ExecutionFormula.computeDashDurationTicks(horizDist);
                manager.startDash(player, target, dashTicks);
            }
            return;
        }
    }

    private static boolean isDefaultHumanoidTarget(LivingEntity target) {
        if (target instanceof Player
                || target instanceof AbstractVillager
                || target instanceof AbstractIllager
                || target instanceof Zombie
                || target instanceof AbstractSkeleton
                || target instanceof Piglin
                || target instanceof PiglinBrute
                || target instanceof EnderMan
                || target instanceof Witch) {
            return true;
        }
        return ExecutionConfig.ALLOW_ALL_QUALIFIED_MOBS.get()
                && target instanceof Mob mob
                && (mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER);
    }

    private static void consumeFoodOrSaturation(ServerPlayer player, int cost) {
        if (cost <= 0) {
            return;
        }
        FoodData food = player.getFoodData();
        float sat = food.getSaturationLevel();
        float remaining = cost;
        if (sat > 0.0F) {
            float used = Math.min(sat, remaining);
            food.setSaturation(sat - used);
            remaining -= used;
        }
        if (remaining > 0.0F) {
            int foodDrop = (int) Math.ceil(remaining);
            food.setFoodLevel(Math.max(0, food.getFoodLevel() - foodDrop));
        }
    }
}
