package com.warfareadditions.core;

public final class WAConstants {
    public static final String MOD_ID = "sbw_warfare_additions";
    public static final String MOD_NAME = "[SBW] Warfare Additions";
    public static final String SBW_MOD_ID = "superbwarfare";

    /** Datapack folder (under any namespace, canonically {@code data/sbw_warfare_additions/vehicle_parts/}). */
    public static final String DEFINITION_FOLDER = "vehicle_parts";
    /** SBW vehicles that never get component damage, even if a definition for them exists. */
    public static final java.util.Set<String> EXCLUDED_VEHICLES = java.util.Set.of(
            "superbwarfare:wheel_chair", "superbwarfare:type_63", "superbwarfare:tow",
            "superbwarfare:laser_tower", "superbwarfare:waveforce_tower",
            "superbwarfare:tiny_speedboat", "superbwarfare:tom_6", "superbwarfare:kv_16",
            // fixed weapons
            "superbwarfare:mk_42", "superbwarfare:mle_1934", "superbwarfare:bl_132",
            "superbwarfare:annihilator", "superbwarfare:hpj_11", "superbwarfare:mortar");

    /** Key of our compound inside the entity's loader-managed persistent data. */
    public static final String NBT_KEY = MOD_ID;

    private WAConstants() {
    }
}
