package com.warfareadditions.neoforge;

import com.warfareadditions.core.WAConstants;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Logs which optional SBW hook targets exist in the installed SBW version, so a missing one is reported clearly
 * instead of silently doing nothing. Essential hooks are {@code require = 1} mixins and fail at load instead.
 */
final class CompatCheck {
    private CompatCheck() {
    }

    static void run() {
        check("com.atsuishio.superbwarfare.item.gun.special.RepairToolItem", "onRayHitEntity",
                "SBW Repair Tool will not repair parts (use the Field Repair Kit)");
        if (FMLEnvironment.dist != Dist.CLIENT) return;
        boolean geckoRenderer = present("com.atsuishio.superbwarfare.client.renderer.entity.VehicleRenderer");
        boolean bedrockRenderer = present("com.atsuishio.superbwarfare.client.renderer.entity.GeoVehicleRenderer");
        if (!geckoRenderer && !bedrockRenderer) {
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] No known SBW vehicle renderer found: destroyed tracks/wheels will not be hidden",
                    WAConstants.MOD_NAME);
        }
    }

    private static void check(String className, String method, String consequence) {
        try {
            Class<?> c = Class.forName(className, false, CompatCheck.class.getClassLoader());
            for (var m : c.getMethods()) {
                if (m.getName().equals(method)) return;
            }
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] {}.{} not found in this SBW version: {}", WAConstants.MOD_NAME, className, method, consequence);
        } catch (ClassNotFoundException e) {
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] {} not found in this SBW version: {}", WAConstants.MOD_NAME, className, consequence);
        }
    }

    private static boolean present(String className) {
        try {
            // Do not initialise: renderer classes are client-only
            Class.forName(className, false, CompatCheck.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError | RuntimeException e) {
            return false;
        }
    }
}
