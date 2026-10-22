package com.componentdamage.core.definition;

import com.componentdamage.core.math.Mat3;
import com.componentdamage.core.part.Attachment;
import com.componentdamage.core.part.PartSide;
import com.componentdamage.core.part.PartType;

import java.util.List;

/**
 * One component hitbox of a vehicle.
 *
 * @param id         unique id within the vehicle, used for NBT, commands and the HUD
 * @param type       functional type
 * @param side       left/right for wheels (tracks imply their side)
 * @param axle       axle index for wheels (0 = front), informational and used for HUD ordering
 * @param center     box centre in the local space of {@link #transform()}
 * @param size       full edge lengths (x, y, z). Note: SBW's own {@code OBB.Size} are half-extents
 * @param rotation   extra local rotation in degrees (x = pitch, y = yaw, z = roll), applied Y-X-Z
 * @param attachment hull / turret / gun
 * @param transform  SBW transform key actually used (defaults to the attachment's key)
 * @param maxHealth  base max health before config multipliers
 * @param armor      flat damage reduction per hit
 * @param weapons    SBW weapon names (keys of the vehicle JSON {@code Weapons}) disabled when this part is destroyed;
 *                   only meaningful for {@link PartType#MAIN_GUN} and {@link PartType#TURRET_RING}
 * @param hideBones  model bone names hidden while the part is destroyed (e.g. {@code TrackL})
 * @param freezeBones yaw bones of Warfare Vehicles warship mounts that stop aiming and firing while the part is destroyed
 * @param effects    effect overrides
 * @param essential  whether the part's health counts toward the vehicle's health (JSON {@code counts_for_vehicle_health},
 *                   defaults to {@link PartType#essential()})
 * @param fallsOff   a destroyed {@link PartType#TURRET_RING} throws the turret off (JSON {@code falls_off}, default true);
 *                   false keeps a one-piece turret on, jammed, blackened and burning (e.g. the speedboat's)
 */
public record PartDefinition(
        String id,
        PartType type,
        PartSide side,
        int axle,
        double[] center,
        double[] size,
        double[] rotation,
        Attachment attachment,
        String transform,
        float maxHealth,
        float armor,
        List<String> weapons,
        List<String> hideBones,
        List<String> freezeBones,
        EffectOverrides effects,
        boolean essential,
        Mat3 localRotation,
        boolean fallsOff,
        boolean fatal
) {
    /** Largest engine box volume (m³) that counts as a small engine (fitted with SBW's Motor, not the Large Motor). */
    public static final double SMALL_ENGINE_VOLUME = 1.0;

    /** Whether this is an engine small enough for SBW's Motor (light helicopters, small boats, karts). */
    public boolean isSmallEngine() {
        return type() == com.componentdamage.core.part.PartType.ENGINE && size[0] * size[1] * size[2] <= SMALL_ENGINE_VOLUME;
    }

    /** Smallest propeller box volume (m³) that needs SBW's Large Propeller instead of the Propeller (the Kirov's). */
    public static final double LARGE_PROPELLER_VOLUME = 10.0;

    /** Whether this is a propeller big enough to need SBW's Large Propeller. */
    public boolean isLargePropeller() {
        return type() == com.componentdamage.core.part.PartType.PROPELLER && size[0] * size[1] * size[2] >= LARGE_PROPELLER_VOLUME;
    }

    public double halfX() {
        return size[0] * 0.5;
    }

    public double halfY() {
        return size[1] * 0.5;
    }

    public double halfZ() {
        return size[2] * 0.5;
    }

    /** The effective side: tracks imply their side. */
    public PartSide effectiveSide() {
        if (type == PartType.TRACK_LEFT) return PartSide.LEFT;
        if (type == PartType.TRACK_RIGHT) return PartSide.RIGHT;
        return side;
    }
}
