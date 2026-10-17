package com.warfareadditions.forge;

import com.mojang.logging.LogUtils;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.forge.client.WAClient;
import com.warfareadditions.forge.config.ClientConfig;
import com.warfareadditions.forge.config.ServerConfig;
import com.warfareadditions.forge.network.WANetwork;
import com.warfareadditions.forge.registry.WARegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(WAConstants.MOD_ID)
public class WarfareAdditionsForge {
    public static final Logger LOGGER = LogUtils.getLogger();

    public WarfareAdditionsForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        WARegistry.register(modBus);
        modBus.addListener(WarfareAdditionsForge::commonSetup);
        modBus.addListener(WarfareAdditionsForge::onConfigLoad);
        modBus.addListener(WarfareAdditionsForge::onConfigReload);
        modBus.addListener(WarfareAdditionsForge::onConfigUnload);

        CommonEvents.register(MinecraftForge.EVENT_BUS);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            WAClient.init(modBus);
        }
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(WANetwork::register);
        CompatCheck.run();
    }

    private static void onConfigLoad(ModConfigEvent.Loading event) {
        install(event.getConfig(), true);
    }

    private static void onConfigReload(ModConfigEvent.Reloading event) {
        install(event.getConfig(), true);
    }

    private static void onConfigUnload(ModConfigEvent.Unloading event) {
        install(event.getConfig(), false);
    }

    /** Config values can only be read while loaded; fall back to the built-in defaults otherwise. */
    private static void install(ModConfig config, boolean loaded) {
        if (config.getSpec() == ServerConfig.SPEC) {
            WAConfig.install(loaded ? ServerConfig.INSTANCE : WAConfig.Defaults.INSTANCE);
        } else if (config.getSpec() == ClientConfig.SPEC) {
            WAClientConfig.install(loaded ? ClientConfig.INSTANCE : WAClientConfig.Defaults.INSTANCE);
        }
    }
}
