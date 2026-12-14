package com.chokehold.common.combat;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.event.ExecutionKillEvent;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.network.S2CExecutionEffectPacket;
import com.chokehold.mixin.LivingEntityInvoker;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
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
 * Handles lethal execution settlement at the finisher hit frame:
 * 1. Fires {@link ExecutionKillEvent}
 * 2. Checks vanilla Totem of Undying and optional Curios API totems
 * 3. Fires {@link ForgeHooks#onLivingDeath} and bypasses hurt() damage caps via setHealth(0) + die()
 */
public final class ExecutionLethalHandler {

    public static final ResourceKey<DamageType> EXECUTION_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            new ResourceLocation(ChokeholdMod.MOD_ID, "execution")
    );

    public enum SettlementResult {
        KILLED,
        TOTEM_SAVED,
        CANCELLED,
        DEATH_PREVENTED
    }

    private ExecutionLethalHandler() {
    }

    public static DamageSource createExecutionDamageSource(LivingEntity initiator, LivingEntity target) {
        return new DamageSource(
                target.level().registryAccess()
                        .registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(EXECUTION_DAMAGE_TYPE),
                initiator
        );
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
        // Setting lastHurtByMob + lastHurtByPlayer (which also sets lastHurtByPlayerTime = 100) is required
        // so dropAllDeathLoot() treats this as a player kill rather than an environmental death.
        // target.die() internally fires ForgeHooks.onLivingDeath(target, executionSource) once.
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
            horizontal = horizontal.normalize().scale(0.55);
            initiator.setDeltaMovement(horizontal.x, 0.25, horizontal.z);
            initiator.hurtMarked = true;
        }
    }

    /**
     * Soft-compatibility reflection lookup for Totem of Undying in Curios API slots.
     */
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
