package com.chokehold;

import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.sound.ExecutionSounds;
import com.chokehold.config.ExecutionClientConfig;
import com.chokehold.config.ExecutionConfig;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

@Mod(ChokeholdMod.MOD_ID)
public class ChokeholdMod {
    public static final String MOD_ID = "chokehold_execution";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ChokeholdMod(FMLJavaModLoadingContext context) {
        IEventBus modEventBus = context.getModEventBus();

        ExecutionSounds.register(modEventBus);
        context.registerConfig(ModConfig.Type.COMMON, ExecutionConfig.SPEC);
        context.registerConfig(ModConfig.Type.CLIENT, ExecutionClientConfig.SPEC);

        modEventBus.addListener(this::commonSetup);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        event.enqueueWork(NetworkHandler::register);
    }
}
