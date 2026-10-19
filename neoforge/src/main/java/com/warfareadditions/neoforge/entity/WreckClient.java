package com.warfareadditions.neoforge.entity;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.SbwParticles;
import net.minecraft.world.phys.AABB;

/** Client side of a turret wreck: tells its vehicle where the turret lies, and lets it smoulder. */
final class WreckClient {
    private WreckClient() {
    }

    static void tick(TurretWreckEntity wreck) {
        VehicleEntity vehicle = wreck.vehicle();
        if (vehicle != null) PartManager.runtime(vehicle).turretWreck = wreck;
        if (!wreck.landed() || wreck.level().random.nextInt(3) != 0) return;
        AABB box = wreck.getBoundingBox();
        double x = box.minX + wreck.level().random.nextDouble() * box.getXsize();
        double z = box.minZ + wreck.level().random.nextDouble() * box.getZsize();
        wreck.level().addParticle(SbwParticles.smoke(0.2f, 50 + wreck.level().random.nextInt(30), 1.2f), x, box.maxY, z, 0, 0.05, 0);
    }
}
