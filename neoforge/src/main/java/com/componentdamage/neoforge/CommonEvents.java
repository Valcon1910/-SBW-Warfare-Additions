package com.componentdamage.neoforge;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.definition.DefinitionRegistry;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.command.WACommands;
import com.componentdamage.neoforge.data.PartDefinitionLoader;
import com.componentdamage.neoforge.network.WANetwork;
import com.componentdamage.neoforge.part.AirshipCrashHandler;
import com.componentdamage.neoforge.part.ExplosionTracker;
import com.componentdamage.neoforge.part.FireHandler;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.TrackFittingHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Explosion;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

final class CommonEvents {
    private CommonEvents() {
    }

    static void register(IEventBus bus) {
        bus.addListener(CommonEvents::addReloadListeners);
        bus.addListener(CommonEvents::datapackSync);
        bus.addListener(CommonEvents::startTracking);
        bus.addListener(CommonEvents::serverTickEnd);
        bus.addListener(CommonEvents::explosion);
        bus.addListener(CommonEvents::leaveLevel);
        bus.addListener(CommonEvents::commands);
        bus.addListener(TrackFittingHandler::onInteract);
        bus.addListener(CommonEvents::serverStopped);
    }

    private static void addReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new PartDefinitionLoader());
    }

    /** Fires on login (one player) and after /reload (all players). */
    private static void datapackSync(OnDatapackSyncEvent event) {
        var payload = WANetwork.definitionsPayload(event.getPlayerList().getServer().getGameRules()
                .getBoolean(com.componentdamage.neoforge.registry.WARegistry.SUSPENSION_BETA));
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, payload));
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof VehicleEntity vehicle && event.getEntity() instanceof ServerPlayer player) {
            VehicleParts parts = PartManager.get(vehicle);
            if (parts != null) WANetwork.sendState(vehicle, parts, player);
        }
    }

    private static void serverTickEnd(ServerTickEvent.Post event) {
        FireHandler.tick();
        PartManager.flush();
    }

    private static void explosion(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide()) return;
        Explosion explosion = event.getExplosion();
        ExplosionTracker.record(event.getLevel(), explosion.center(), explosion.radius());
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
