package com.chokehold.common.event;

import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * Fired on {@link net.minecraftforge.common.MinecraftForge#EVENT_BUS} right before
 * lethal execution settlement at the finisher hit frame.
 * Canceling this event aborts the lethal kill.
 */
@Cancelable
public class ExecutionKillEvent extends Event {
    private final LivingEntity initiator;
    private final LivingEntity target;

    public ExecutionKillEvent(LivingEntity initiator, LivingEntity target) {
        this.initiator = initiator;
        this.target = target;
    }

    public LivingEntity getInitiator() {
        return initiator;
    }

    public LivingEntity getTarget() {
        return target;
    }
}
