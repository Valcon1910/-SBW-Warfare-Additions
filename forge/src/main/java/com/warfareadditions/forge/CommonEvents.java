package com.warfareadditions.forge;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.definition.DefinitionRegistry;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.forge.command.WACommands;
import com.warfareadditions.forge.data.PartDefinitionLoader;
import com.warfareadditions.forge.network.WANetwork;
import com.warfareadditions.forge.part.AirshipCrashHandler;
import com.warfareadditions.forge.part.ExplosionTracker;
import com.warfareadditions.forge.part.FireHandler;
import com.warfareadditions.forge.part.PartManager;
import com.warfareadditions.forge.part.TrackFittingHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Explosion;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.lang.reflect.Field;

final class CommonEvents {
    /** {@code Explosion.radius} is private in 1.20.1 (SRG {@code f_46017_}; mapped to the dev name at runtime). */
    private static Field explosionRadius;

    private CommonEvents() {
    }

    static void register(IEventBus bus) {
        bus.addListener(CommonEvents::addReloadListeners);
        bus.addListener(CommonEvents::datapackSync);
        bus.addListener(CommonEvents::startTracking);
        bus.addListener(CommonEvents::serverTick);
        bus.addListener(CommonEvents::explosion);
        bus.addListener(CommonEvents::leaveLevel);
        bus.addListener(CommonEvents::commands);
        bus.addListener(TrackFittingHandler::onInteract);
        bus.addListener(CommonEvents::serverStopped);
    }

    private static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new PartDefinitionLoader());
    }

    /** Fires on login (one player) and after /reload (player == null: everyone). */
    private static void datapackSync(OnDatapackSyncEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player != null) {
            WANetwork.sendDefinitions(player);
        } else {
            event.getPlayerList().getPlayers().forEach(WANetwork::sendDefinitions);
        }
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof VehicleEntity vehicle && event.getEntity() instanceof ServerPlayer player) {
            VehicleParts parts = PartManager.get(vehicle);
            if (parts != null) WANetwork.sendState(vehicle, parts, player);
        }
    }

    private static void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        FireHandler.tick();
        PartManager.flush();
    }

    private static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide()) return;
        Explosion explosion = event.getExplosion();
        ExplosionTracker.record(event.getLevel(), explosion.getPosition(), radius(explosion));
    }

    private static float radius(Explosion explosion) {
        try {
            if (explosionRadius == null) {
                explosionRadius = ObfuscationReflectionHelper.findField(Explosion.class, "f_46017_");
            }
            return explosionRadius.getFloat(explosion);
        } catch (RuntimeException | IllegalAccessException e) {
            return 4f;
        }
    }

    private static void leaveLevel(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof VehicleEntity vehicle) AirshipCrashHandler.onRemoved(vehicle);
    }

    private static void commands(RegisterCommandsEvent event) {
        WACommands.register(event.getDispatcher());
    }

    private static void serverStopped(ServerStoppedEvent event) {
        PartManager.clearServerState();
        ExplosionTracker.clear();
        TrackFittingHandler.clear();
        DefinitionRegistry.server().clear();
    }
}
