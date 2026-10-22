package com.componentdamage.neoforge.part;

/**
 * A vehicle whose guns sit on separately aimed mounts (Warfare Vehicles warships, via WarshipMountMixin). Parts that
 * name a mount's yaw bone in {@code freeze_bones} turn with that mount.
 */
public interface MountPose {
    /** Mount index whose yaw bone is {@code bone}, or -1. */
    int wa$mountIndex(String bone);

    /** Mount pivot in the hull ("Default") frame: x, y, z. */
    double[] wa$mountPivot(int mount);

    /** Mount yaw away from its rest direction, degrees (positive turns toward -x). */
    float wa$mountTurn(int mount, float partialTick);
}
