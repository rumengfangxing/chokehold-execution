package com.chokehold.common.combat;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.event.ExecutionKillEvent;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.network.S2CExecutionEffectPacket;
import com.chokehold.mixin.LivingEntityInvoker;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Handles lethal execution settlement and non-lethal heavy-wound direct-damage settlement:
 * - Lethal settlement: fires ExecutionKillEvent, checks vanilla/Curios totems, bypasses damage caps for trash-clear targets.
 * - Heavy-wound settlement: deals armor-piercing direct damage via normal hurt() (no % max-HP scaling),
 *   applies brief stagger debuffs, and separates initiator/target into combat.
 */
public final class ExecutionLethalHandler {

    public static final ResourceKey<DamageType> EXECUTION_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution")
    );

    private static final TagKey<EntityType<?>> FORGE_BOSSES_TAG = TagKey.create(
            Registries.ENTITY_TYPE,
            new ResourceLocation("forge", "bosses")
    );

    public enum SettlementResult {
        KILLED,
        WOUNDED,
        TOTEM_SAVED,
        CANCELLED,
        DEATH_PREVENTED
    }

    private ExecutionLethalHandler() {
    }

    public static boolean isBossEntity(LivingEntity target) {
        if (target == null) {
            return false;
        }
        return target.getType().is(FORGE_BOSSES_TAG)
                || target instanceof WitherBoss
                || target instanceof EnderDragon
                || target instanceof Warden;
    }

    public static DamageSource createExecutionDamageSource(LivingEntity initiator, LivingEntity target) {
        return new DamageSource(
                target.level().registryAccess()
                        .registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(EXECUTION_DAMAGE_TYPE),
                initiator
        );
    }

    /**
     * Non-lethal heavy wound settlement for targets above the instant-lethal threshold (or bosses).
     * Applies pre-computed armor-piercing direct damage through normal hurt() + stagger + knockback separation.
     */
    public static SettlementResult settleHeavyWound(
            LivingEntity initiator,
            LivingEntity target,
            float directDamage,
            int debuffTicks
    ) {
        if (initiator == null || target == null || target.level().isClientSide || !target.isAlive()) {
            return SettlementResult.CANCELLED;
        }

        DamageSource executionSource = createExecutionDamageSource(initiator, target);
        target.invulnerableTime = 0;
        boolean damaged = target.hurt(executionSource, Math.max(1.0F, directDamage));
        if (!damaged && target.isAlive() && !target.isDeadOrDying()) {
            return SettlementResult.CANCELLED;
        }

        if (!target.isAlive() || target.isDeadOrDying()) {
            return SettlementResult.KILLED;
        }

        if (debuffTicks > 0) {
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.max(20, debuffTicks / 2), 1, false, true, true));
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, debuffTicks, 0, false, true, true));
        }

        if (target instanceof Mob mob && initiator.isAlive()) {
            mob.setTarget(initiator);
            mob.setLastHurtByMob(initiator);
        }

        // Separate initiator and target slightly into combat stance
        knockbackInitiator(initiator, target);
        Vec3 pushTarget = target.position().subtract(initiator.position());
        Vec3 horiz = new Vec3(pushTarget.x, 0.0, pushTarget.z);
        if (horiz.lengthSqr() > 1e-4) {
            horiz = horiz.normalize().scale(0.35);
            target.setDeltaMovement(horiz.x, 0.14, horiz.z);
            target.hurtMarked = true;
        }

        return SettlementResult.WOUNDED;
    }

    public static SettlementResult settleFinisher(LivingEntity initiator, LivingEntity target) {
        if (initiator == null || target == null || target.level().isClientSide) {
            return SettlementResult.CANCELLED;
        }

        ExecutionKillEvent killEvent = new ExecutionKillEvent(initiator, target);
        if (MinecraftForge.EVENT_BUS.post(killEvent)) {
            return SettlementResult.CANCELLED;
        }

        DamageSource executionSource = createExecutionDamageSource(initiator, target);

        // 1. Check vanilla Totem of Undying, then optional Curios API totem slot
        boolean totemSaved = ((LivingEntityInvoker) target).invokeCheckTotemDeathProtection(executionSource);
        if (!totemSaved) {
            totemSaved = tryTriggerCuriosTotem(target);
        }

        if (totemSaved) {
            NetworkHandler.sendToTrackingAndSelf(target, new S2CExecutionEffectPacket(
                    S2CExecutionEffectPacket.EffectType.TOTEM_SAVED,
                    initiator.getId(),
                    target.getId(),
                    1.0f
            ));
            knockbackInitiator(initiator, target);
            return SettlementResult.TOTEM_SAVED;
        }

        // 2. Bypass hurt() damage-cap chains while preserving player kill credit, Looting, XP, and killed_by_player loot.
        float prevHealth = target.getHealth();
        target.setLastHurtByMob(initiator);
        if (initiator instanceof Player player) {
            target.setLastHurtByPlayer(player);
        }
        target.getCombatTracker().recordDamage(executionSource, target.getMaxHealth());
        target.setHealth(0.0F);
        target.die(executionSource);

        if (!target.isDeadOrDying()) {
            target.setHealth(DeathPrevention.resolveHealth(prevHealth, target.getHealth()));
            return SettlementResult.DEATH_PREVENTED;
        }

        return SettlementResult.KILLED;
    }

    static final class DeathPrevention {
        private DeathPrevention() {
        }

        static float resolveHealth(float prevHealth, float currentHealth) {
            return Math.max(1.0F, currentHealth <= 0.0F ? prevHealth : currentHealth);
        }
    }

    private static void knockbackInitiator(LivingEntity initiator, LivingEntity target) {
        Vec3 away = initiator.position().subtract(target.position());
        Vec3 horizontal = new Vec3(away.x, 0.0, away.z);
        if (horizontal.lengthSqr() < 1e-4) {
            horizontal = target.getLookAngle().multiply(-1.0, 0.0, -1.0);
        }
        if (horizontal.lengthSqr() > 1e-4) {
            horizontal = horizontal.normalize().scale(0.50);
            initiator.setDeltaMovement(horizontal.x, 0.22, horizontal.z);
            initiator.hurtMarked = true;
        }
    }

    private static boolean tryTriggerCuriosTotem(LivingEntity target) {
        if (!ModList.get().isLoaded("curios")) {
            return false;
        }
        try {
            Class<?> curiosApiClass = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Method getCuriosInventory = curiosApiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Object lazyObj = getCuriosInventory.invoke(null, target);
            if (!(lazyObj instanceof LazyOptional<?> lazy)) {
                return false;
            }
            Optional<?> handlerOpt = lazy.resolve();
            if (handlerOpt.isEmpty()) {
                return false;
            }
            Object handler = handlerOpt.get();
            Method findFirstCurio = handler.getClass().getMethod("findFirstCurio", Item.class);
            Object resultObj = findFirstCurio.invoke(handler, Items.TOTEM_OF_UNDYING);
            if (!(resultObj instanceof Optional<?> slotOpt) || slotOpt.isEmpty()) {
                return false;
            }
            Object slotResult = slotOpt.get();
            Method stackMethod = slotResult.getClass().getMethod("stack");
            Object stackObj = stackMethod.invoke(slotResult);
            if (!(stackObj instanceof ItemStack stack) || stack.isEmpty()) {
                return false;
            }

            stack.shrink(1);
            target.setHealth(1.0F);
            target.removeAllEffects();
            target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 900, 1));
            target.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 1));
            target.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 800, 0));
            target.level().broadcastEntityEvent(target, (byte) 35);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
