package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.part.AnalyzerReport;
import com.warfareadditions.core.part.PartLabels;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.VehicleParts;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/**
 * SBW's Vehicle Damage Analyzer (0.8.9.2+): the player tracking a vehicle gets SBW's raw/final damage line for every
 * hit; we follow it with the parts that hit damaged ("Engine -40.00, 60.00/100.00 (Damaged)"). SBW's getter is looked
 * up reflectively because this mod compiles against 0.8.9-final, which has no analyzer; there this does nothing.
 */
public final class AnalyzerCompat {
    private static final MethodHandle RECEIVER = findReceiver();
    private static final String KEY = "analyzer." + WAConstants.MOD_ID;

    // Server thread only
    private static float[] before = new float[16];

    private AnalyzerCompat() {
    }

    /** The player tracking this vehicle with the analyzer, or null. */
    public static ServerPlayer receiver(VehicleEntity vehicle) {
        if (RECEIVER == null) return null;
        try {
            Player player = (Player) RECEIVER.invokeExact(vehicle);
            return player instanceof ServerPlayer sp && !sp.hasDisconnected() ? sp : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Remembers every part's health before a hit is routed. */
    public static void beforeHit(VehicleParts parts) {
        before = AnalyzerReport.snapshot(parts, before);
    }

    /** Sends the parts the hit damaged, if any, to the tracking player. */
    public static void afterHit(ServerPlayer player, VehicleParts parts) {
        List<AnalyzerReport.Line> lines = AnalyzerReport.diff(parts, before);
        if (lines.isEmpty()) return;
        MutableComponent message = Component.translatable(KEY + ".header").withStyle(s -> s.withColor(0xAAAAAA));
        for (AnalyzerReport.Line line : lines) {
            int color = line.state() == PartState.DESTROYED ? HudColors.DESTROYED_TEXT : HudColors.forFraction(line.health() / line.maxHealth(), line.state());
            Component name = Component.translatableWithFallback(PartLabels.key(WAConstants.MOD_ID, line.id()), PartLabels.prettify(line.id()));
            Component state = Component.translatable(KEY + ".state." + line.state().key());
            message.append(Component.literal("\n "))
                    .append(Component.translatable(KEY + ".part", name, AnalyzerReport.format(line.damage()),
                            AnalyzerReport.format(line.health()), AnalyzerReport.format(line.maxHealth()), state)
                            .withStyle(s -> s.withColor(color & 0xFFFFFF)));
        }
        player.sendSystemMessage(message);
    }

    private static MethodHandle findReceiver() {
        try {
            return MethodHandles.publicLookup().findVirtual(VehicleEntity.class, "getDamageDebugResultReceiver",
                    MethodType.methodType(Player.class)).asType(MethodType.methodType(Player.class, VehicleEntity.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            return null; // 0.8.9-final: no Vehicle Damage Analyzer
        }
    }
}
