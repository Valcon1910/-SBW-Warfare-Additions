package com.warfareadditions.neoforge;

import com.mojang.logging.LogUtils;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.neoforge.client.WAClient;
import com.warfareadditions.neoforge.config.ClientConfig;
import com.warfareadditions.neoforge.config.ServerConfig;
import com.warfareadditions.neoforge.network.WANetwork;
import com.warfareadditions.neoforge.registry.WARegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(WAConstants.MOD_ID)
public class WarfareAdditionsNeoForge {
    public static final Logger LOGGER = LogUtils.getLogger();

    public WarfareAdditionsNeoForge(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);

        WARegistry.register(modBus);
        modBus.addListener(WANetwork::register);
        modBus.addListener(WarfareAdditionsNeoForge::onConfigLoad);
        modBus.addListener(WarfareAdditionsNeoForge::onConfigReload);
        modBus.addListener(WarfareAdditionsNeoForge::onConfigUnload);
        modBus.addListener(WarfareAdditionsNeoForge::commonSetup);

        CommonEvents.register(NeoForge.EVENT_BUS);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            WAClient.init(modBus);
        }
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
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
