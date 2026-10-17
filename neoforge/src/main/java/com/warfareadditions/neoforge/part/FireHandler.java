package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.damage.DamageModel;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.VehicleParts;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Iterator;

/**
 * Server tick for burning parts: periodic hull damage, igniting entities next to the fire, and extinguishing in
 * water. Only vehicles that actually burn are visited.
 */
public final class FireHandler {
    private FireHandler() {
    }

    public static void tick() {
        Iterator<VehicleEntity> it = PartManager.burningVehicles().iterator();
        while (it.hasNext()) {
            VehicleEntity vehicle = it.next();
            VehicleParts parts = PartManager.peek(vehicle);
            if (vehicle.isRemoved() || parts == null || vehicle.isWreck() || !parts.anyBurning()) {
                it.remove();
                continue;
            }
            WAConfig cfg = WAConfig.get();
            if (!cfg.fireEnabled() || vehicle.isInWater() || (cfg.rainExtinguishes() && vehicle.isInWaterOrRain())) {
                parts.extinguishAll();
                PartManager.commit(vehicle, parts);
                it.remove();
                continue;
            }
            if (++parts.fireTicker < 20) continue;
            parts.fireTicker = 0;

            int burning = 0;
            PartManager.updateObbs(vehicle, parts, 1f);
            int igniteSeconds = cfg.fireEntityIgniteSeconds();
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.burning(i)) continue;
                burning++;
                if (igniteSeconds > 0) {
                    Obb box = parts.obb(i);
                    double r = Math.max(box.hx, Math.max(box.hy, box.hz)) + 0.6;
                    AABB area = new AABB(box.cx - r, box.cy - r, box.cz - r, box.cx + r, box.cy + r, box.cz + r);
                    for (Entity e : vehicle.level().getEntities(vehicle, area, e -> e.isAlive() && !e.fireImmune() && e.getRootVehicle() != vehicle)) {
                        e.igniteForSeconds(igniteSeconds);
                    }
                }
            }
            float damage = (float) (cfg.fireHullDamagePerSecond() * burning);
            int body = DamageModel.bodyIndex(parts);
            if (damage > 0 && body >= 0) {
                // Vehicle health is made of the parts: fire eats the body
                parts.damage(body, damage);
                PartManager.commit(vehicle, parts);
            } else if (damage > 0) {
                PartRuntime rt = PartManager.runtime(vehicle);
                rt.reentrant = true;
                try {
                    vehicle.onHurt(damage, null, false);
                } finally {
                    rt.reentrant = false;
                }
            }
        }
    }
}
