package com.chokehold.common.sound;

import com.chokehold.ChokeholdMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ExecutionSounds {
    public static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ChokeholdMod.MOD_ID);

    public static final RegistryObject<SoundEvent> DASH_WHOOSH = registerSound("dash_whoosh");
    public static final RegistryObject<SoundEvent> GRAPPLE_STRAIN = registerSound("grapple_strain");
    public static final RegistryObject<SoundEvent> GRAPPLE_BREAK = registerSound("grapple_break");
    public static final RegistryObject<SoundEvent> NECK_SNAP = registerSound("neck_snap");
    public static final RegistryObject<SoundEvent> WEAPON_EXECUTE = registerSound("weapon_execute");

    private static RegistryObject<SoundEvent> registerSound(String name) {
        ResourceLocation id = new ResourceLocation(ChokeholdMod.MOD_ID, name);
        return SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    public static void register(IEventBus eventBus) {
        SOUND_EVENTS.register(eventBus);
    }

    private ExecutionSounds() {
    }
}
