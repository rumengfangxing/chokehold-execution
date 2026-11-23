package com.chokehold;

import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.sound.ExecutionSounds;
import com.chokehold.config.ExecutionClientConfig;
import com.chokehold.config.ExecutionConfig;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(ChokeholdMod.MOD_ID)
public class ChokeholdMod {
    public static final String MOD_ID = "chokehold_execution";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ChokeholdMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ExecutionSounds.register(modEventBus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, ExecutionConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ExecutionClientConfig.SPEC);

        modEventBus.addListener(this::commonSetup);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(NetworkHandler::register);
    }
}
