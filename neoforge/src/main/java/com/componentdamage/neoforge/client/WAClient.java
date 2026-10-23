package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.componentdamage.core.WAConstants;
import com.componentdamage.neoforge.registry.WARegistry;
import com.componentdamage.core.config.WAClientConfig;
import com.componentdamage.core.damage.Modifiers;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.TrackFittingHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client bootstrap. Only loaded when {@code FMLEnvironment.dist == CLIENT}. */
public final class WAClient {
    public static final KeyMapping TOGGLE_DEBUG = new KeyMapping(
            "key." + WAConstants.MOD_ID + ".toggle_debug", InputConstants.UNKNOWN.getValue(),
            "key.categories." + WAConstants.MOD_ID);
    /** Held: the expanded damage panel, with every part's health (see {@link PartHud}). */
    public static final KeyMapping EXPANDED = new KeyMapping(
            "key." + WAConstants.MOD_ID + ".expanded_display", org.lwjgl.glfw.GLFW.GLFW_KEY_TAB,
            "key.categories." + WAConstants.MOD_ID);

    private WAClient() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(WAClient::registerLayers);
        modBus.addListener(WAClient::registerKeys);
        NeoForge.EVENT_BUS.addListener(WAClient::clientTick);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e) -> {
            if (e.getName().equals(net.neoforged.neoforge.client.gui.VanillaGuiLayers.CROSSHAIR) && FittingHud.active()) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(WAClient::renderLevel);
        NeoForge.EVENT_BUS.addListener(WAClient::cameraAngles);
        NeoForge.EVENT_BUS.addListener(WAClient::loggedOut);
        NeoForge.EVENT_BUS.addListener(WAClient::tooltip);
        ModList.get().getModContainerById(WAConstants.MOD_ID).ifPresent(WAClient::registerConfigScreen);
    }

    private static void registerConfigScreen(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    private static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, "part_status"), PartHud::render);
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(WAConstants.MOD_ID, "fitting"), FittingHud::render);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_DEBUG);
        event.register(EXPANDED);
    }

    private static void clientTick(ClientTickEvent.Post event) {
        while (TOGGLE_DEBUG.consumeClick()) {
            DebugRenderer.toggled = !DebugRenderer.toggled;
            var player = Minecraft.getInstance().player;
            if (player != null) {
                player.displayClientMessage(Component.translatable("message." + WAConstants.MOD_ID
                        + (DebugRenderer.toggled ? ".debug_on" : ".debug_off")), true);
            }
        }
        ClientEffects.tick();
    }

    private static void renderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        DebugRenderer.render(event.getPoseStack(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    /** Small shake for occupants of a vehicle with a damaged main rotor or a sputtering engine. */
    private static void cameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!WAClientConfig.get().cameraShake()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getRootVehicle() instanceof VehicleEntity vehicle) || vehicle.isWreck()) return;
        Modifiers m = PartManager.modifiers(vehicle);
        if (m == null) return;
        float amount = 0f;
        if (m.hasMainRotor && m.lift < 1f) amount += (1f - m.lift) * 0.8f * Mth.clamp(vehicle.getSynchedPropellerRot() / 0.12f, 0f, 1f);
        if (m.sputter) amount += 0.6f;
        if (amount <= 0f) return;
        double t = (mc.level.getGameTime() + event.getPartialTick()) * 1.7;
        event.setPitch(event.getPitch() + (float) Math.sin(t * 2.3) * amount);
        event.setRoll(event.getRoll() + (float) Math.sin(t * 3.1) * amount);
    }

    /** SBW's Track item: how to fit it on a destroyed track. */
    private static void tooltip(ItemTooltipEvent event) {
        if (TrackFittingHandler.isTrackItem(event.getItemStack())) {
            event.getToolTip().add(Component.translatable("item." + WAConstants.MOD_ID + ".track.tooltip").withStyle(ChatFormatting.GRAY));
        } else if (TrackFittingHandler.SBW_WHEEL.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()))) {
            event.getToolTip().add(Component.translatable("item." + WAConstants.MOD_ID + ".wheel.tooltip").withStyle(ChatFormatting.GRAY));
        } else if (TrackFittingHandler.SBW_MOTOR.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()))
                || TrackFittingHandler.SBW_LARGE_MOTOR.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem()))) {
            event.getToolTip().add(Component.translatable("item." + WAConstants.MOD_ID + ".motor.tooltip").withStyle(ChatFormatting.GRAY));
        } else if (TrackFittingHandler.fits(event.getItemStack()) != null) {
            event.getToolTip().add(Component.translatable("item." + WAConstants.MOD_ID + ".propeller.tooltip").withStyle(ChatFormatting.GRAY));
        }
    }

    private static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        DefinitionRegistry.client().clear();
        DebugRenderer.toggled = false;
    }
}
