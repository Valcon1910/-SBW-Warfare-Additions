package com.warfareadditions.forge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.forge.registry.WARegistry;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.damage.Modifiers;
import com.warfareadditions.core.definition.DefinitionRegistry;
import com.warfareadditions.forge.part.PartManager;
import com.warfareadditions.forge.part.TrackFittingHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.IEventBus;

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
        modBus.addListener(WAClient::registerOverlays);
        modBus.addListener(WAClient::registerKeys);
        modBus.addListener(WAClient::registerRenderers);
        MinecraftForge.EVENT_BUS.addListener(WAClient::clientTick);
        MinecraftForge.EVENT_BUS.addListener(WAClient::renderLevel);
        MinecraftForge.EVENT_BUS.addListener(WAClient::cameraAngles);
        MinecraftForge.EVENT_BUS.addListener(WAClient::loggedOut);
        MinecraftForge.EVENT_BUS.addListener(WAClient::tooltip);
    }

    private static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("part_status", PartHud::render);
    }

    private static void registerRenderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        // The vehicle draws the wreck's turret itself
        event.registerEntityRenderer(WARegistry.TURRET_WRECK.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_DEBUG);
        event.register(EXPANDED);
    }

    private static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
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
        DebugRenderer.render(event.getPoseStack(), event.getPartialTick());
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
