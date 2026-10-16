package com.warfareadditions.core.part;

import java.util.Locale;

/**
 * Which SBW transform a part follows. Values map to the keys SBW registers in
 * {@code VehicleEntity.registerTransforms()} ("Default", "Turret", "Barrel", ...), so part coordinates use the same
 * local space as the {@code OBB}, {@code Seats} and {@code ShootPos} entries of SBW vehicle JSON files.
 */
public enum Attachment {
    HULL("Default"),
    TURRET("Turret"),
    GUN("Barrel");

    private final String sbwTransform;

    Attachment(String sbwTransform) {
        this.sbwTransform = sbwTransform;
    }

    public String sbwTransform() {
        return sbwTransform;
    }

    public static Attachment parse(String raw) {
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "turret" -> TURRET;
            case "gun", "barrel" -> GUN;
            default -> HULL;
        };
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
