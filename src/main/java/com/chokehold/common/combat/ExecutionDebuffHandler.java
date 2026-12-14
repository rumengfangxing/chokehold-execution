package com.chokehold.common.combat;

import com.chokehold.common.math.ExecutionFormula;
import com.chokehold.config.ExecutionConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages chokehold weakness/slowness attribute modifiers during grappling
 * and the residual 4-second debuff countdown after a failed or cancelled grapple.
 */
public final class ExecutionDebuffHandler {

    public static final UUID GRAPPLE_ATTACK_DEBUFF_UUID =
            UUID.fromString("a3b8c9d0-4e5f-4a1b-9c2d-7e8f9a0b1c2d");
    public static final UUID GRAPPLE_SPEED_DEBUFF_UUID =
            UUID.fromString("b4c9d0e1-5f6a-4b2c-8d3e-8f9a0b1c2d3e");
    public static final UUID WHIFF_SLOW_UUID =
            UUID.fromString("c5d0e1f2-6a7b-4c3d-9e4f-9a0b1c2d3e4f");

    private static final String ATTACK_MODIFIER_NAME = "chokehold_grapple_weakness";
    private static final String SPEED_MODIFIER_NAME = "chokehold_grapple_slowness";
    private static final String WHIFF_MODIFIER_NAME = "chokehold_whiff_stagger";

    private static final Map<UUID, ResidualEntry> RESIDUAL_DEBUFFS = new ConcurrentHashMap<>();

    private ExecutionDebuffHandler() {
    }

    public static void applyGrappleDebuffs(LivingEntity target, int stacks) {
        if (target == null) {
            return;
        }
        // Cancel any pending residual countdown while actively grappling
        RESIDUAL_DEBUFFS.remove(target.getUUID());

        if (stacks <= 0) {
            removeModifier(target, Attributes.ATTACK_DAMAGE, GRAPPLE_ATTACK_DEBUFF_UUID);
            removeModifier(target, Attributes.MOVEMENT_SPEED, GRAPPLE_SPEED_DEBUFF_UUID);
            return;
        }

        double atkReduction = ExecutionFormula.computeAttackReduction(stacks);
        double spdReduction = ExecutionFormula.computeSpeedReduction(stacks);

        setTransientModifier(
                target,
                Attributes.ATTACK_DAMAGE,
                GRAPPLE_ATTACK_DEBUFF_UUID,
                ATTACK_MODIFIER_NAME,
                atkReduction,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
        setTransientModifier(
                target,
                Attributes.MOVEMENT_SPEED,
                GRAPPLE_SPEED_DEBUFF_UUID,
                SPEED_MODIFIER_NAME,
                spdReduction,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    public static void scheduleResidualDebuff(LivingEntity target, int stacks) {
        if (target == null || !target.isAlive() || stacks <= 0) {
            clearDebuffs(target);
            return;
        }
        int residualTicks = ExecutionConfig.DEBUFF_RESIDUAL_TICKS.get();
        if (residualTicks <= 0) {
            clearDebuffs(target);
            return;
        }
        applyGrappleDebuffs(target, stacks);
        RESIDUAL_DEBUFFS.put(target.getUUID(), new ResidualEntry(target, residualTicks));
    }

    public static void clearDebuffs(LivingEntity target) {
        if (target == null) {
            return;
        }
        RESIDUAL_DEBUFFS.remove(target.getUUID());
        removeModifier(target, Attributes.ATTACK_DAMAGE, GRAPPLE_ATTACK_DEBUFF_UUID);
        removeModifier(target, Attributes.MOVEMENT_SPEED, GRAPPLE_SPEED_DEBUFF_UUID);
    }

    public static void applyWhiffSlow(LivingEntity initiator) {
        if (initiator == null) {
            return;
        }
        double slowFactor = -ExecutionConfig.WHIFFED_SLOW_FACTOR.get();
        setTransientModifier(
                initiator,
                Attributes.MOVEMENT_SPEED,
                WHIFF_SLOW_UUID,
                WHIFF_MODIFIER_NAME,
                slowFactor,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        );
    }

    public static void clearWhiffSlow(LivingEntity initiator) {
        if (initiator == null) {
            return;
        }
        removeModifier(initiator, Attributes.MOVEMENT_SPEED, WHIFF_SLOW_UUID);
    }

    public static void tickResidualDebuffs() {
        if (RESIDUAL_DEBUFFS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ResidualEntry>> it = RESIDUAL_DEBUFFS.entrySet().iterator();
        while (it.hasNext()) {
            ResidualEntry entry = it.next().getValue();
            LivingEntity entity = entry.entityRef.get();
            if (entity == null || entity.isRemoved() || !entity.isAlive()) {
                it.remove();
                continue;
            }
            entry.remainingTicks--;
            if (entry.remainingTicks <= 0) {
                removeModifier(entity, Attributes.ATTACK_DAMAGE, GRAPPLE_ATTACK_DEBUFF_UUID);
                removeModifier(entity, Attributes.MOVEMENT_SPEED, GRAPPLE_SPEED_DEBUFF_UUID);
                it.remove();
            }
        }
    }

    public static void clearAll() {
        for (ResidualEntry entry : RESIDUAL_DEBUFFS.values()) {
            LivingEntity entity = entry.entityRef.get();
            if (entity != null) {
                removeModifier(entity, Attributes.ATTACK_DAMAGE, GRAPPLE_ATTACK_DEBUFF_UUID);
                removeModifier(entity, Attributes.MOVEMENT_SPEED, GRAPPLE_SPEED_DEBUFF_UUID);
            }
        }
        RESIDUAL_DEBUFFS.clear();
    }

    private static void setTransientModifier(
            LivingEntity entity,
            Attribute attribute,
            UUID uuid,
            String name,
            double amount,
            AttributeModifier.Operation operation
    ) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(uuid);
        if (Math.abs(amount) > 1e-6) {
            instance.addTransientModifier(new AttributeModifier(uuid, name, amount, operation));
        }
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, UUID uuid) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(uuid);
        }
    }

    private static final class ResidualEntry {
        final WeakReference<LivingEntity> entityRef;
        int remainingTicks;

        ResidualEntry(LivingEntity entity, int remainingTicks) {
            this.entityRef = new WeakReference<>(entity);
            this.remainingTicks = remainingTicks;
        }
    }
}
