package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.atsuishio.superbwarfare.tools.ParticleTool;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.damage.DamageModel;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.PartExplosion;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Server-side routing of vehicle damage to parts. Called from the {@code VehicleEntity.onHurt} mixin, after SBW
 * has applied its own damage modifiers.
 */
public final class PartDamageHandler {
    private static final TagKey<DamageType> SBW_PROJECTILE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "projectile"));
    private static final TagKey<DamageType> SBW_GUN = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "gun_damage"));

    // Scratch objects: the server thread is single-threaded
    private static final DamageModel.SegmentHit HIT = new DamageModel.SegmentHit();
    private static final Obb HULL = new Obb();
    private static final double[] EXPLOSION = new double[4];
    private static final double[] POINT = new double[3];

    private PartDamageHandler() {
    }

    /**
     * @param amount hull damage SBW is about to apply (after its own modifiers)
     * @return the hull damage to apply instead
     */
    public static float onVehicleHurt(VehicleEntity vehicle, float amount) {
        if (amount <= 0 || vehicle.isWreck() || !(vehicle.level() instanceof ServerLevel)) return amount;
        VehicleParts parts = PartManager.get(vehicle);
        if (parts == null) return amount;
        // SBW's Vehicle Damage Analyzer: report which parts this hit damaged, right after SBW's own line
        ServerPlayer analyzer = AnalyzerCompat.receiver(vehicle);
        if (analyzer == null) return route(vehicle, parts, amount);
        AnalyzerCompat.beforeHit(parts);
        float hull = route(vehicle, parts, amount);
        AnalyzerCompat.afterHit(analyzer, parts);
        return hull;
    }

    private static float route(VehicleEntity vehicle, VehicleParts parts, float amount) {
        DamageSource source = vehicle.getLastDamageSource();
        if (source == null) return amount;
        WAConfig cfg = WAConfig.get();

        PartManager.updateObbs(vehicle, parts, 1f);
        boolean partHit;
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            partHit = explosion(vehicle, parts, source, amount, cfg);
        } else if (source.getDirectEntity() instanceof Projectile projectile) {
            partHit = projectile(vehicle, parts, projectile, amount, cfg);
        } else if (source.getEntity() instanceof LivingEntity attacker
                && (source.is(SBW_GUN) || source.is(SBW_PROJECTILE) || cfg.meleeDamagesParts())) {
            // Hitscan weapons and (optionally) melee: trace from the attacker's eyes
            Vec3 eye = attacker.getEyePosition();
            Vec3 end = eye.add(attacker.getLookAngle().scale(Math.max(8.0, attacker.distanceTo(vehicle) + 8.0)));
            partHit = segment(vehicle, parts, eye, end, amount, cfg);
        } else {
            partHit = false;
        }

        int body = DamageModel.bodyIndex(parts);
        if (body < 0) {
            // No body part: the vehicle keeps SBW's own hull health
            PartManager.commit(vehicle, parts);
            return partHit ? (float) (amount * cfg.hullDamageMultiplierOnPartHit()) : amount;
        }
        if (!partHit) {
            // Missed every other part (or melee, fire, generic damage): the body takes it
            onChange(vehicle, parts, parts.damage(body, DamageModel.directPartDamage(parts.part(body), amount, cfg)));
        }
        PartManager.commit(vehicle, parts);
        // Vehicle health = the essential parts' health; SBW subtracts what we return
        return vehicle.getHealth() - vehicle.getMaxHealth() * DamageModel.vehicleHealthFraction(parts);
    }

    private static boolean projectile(VehicleEntity vehicle, VehicleParts parts, Projectile projectile, float amount, WAConfig cfg) {
        // At hurt() time the projectile is still at the start of the tick segment it was resolved on
        Vec3 start = projectile.position();
        Vec3 motion = projectile.getDeltaMovement();
        if (motion.lengthSqr() < 1.0e-6) {
            motion = projectile.getLookAngle().scale(0.5);
        }
        Vec3 from = start.subtract(motion.normalize().scale(0.5));
        Vec3 to = start.add(motion);
        return segment(vehicle, parts, from, to, amount, cfg);
    }

    /** Raycasts start→end (extended by the penetration depth past the hull) and damages the closest part. */
    private static boolean segment(VehicleEntity vehicle, VehicleParts parts, Vec3 from, Vec3 to, float amount, WAConfig cfg) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1.0e-6) return false;
        Vec3 unit = dir.scale(1.0 / len);

        // Where does the path enter the hull? Search for parts only up to that point + penetration depth.
        double hullT = hullEntry(vehicle, from, to);
        double maxT;
        if (hullT < 0) {
            // Missed every hull box (e.g. shot clipped a protruding part): allow the full segment
            maxT = 1.0;
        } else {
            maxT = hullT + cfg.penetrationDepth() / len;
        }
        Vec3 end = from.add(unit.scale(len * Math.max(maxT, 1.0e-3)));
        if (!DamageModel.closestPartOnSegment(parts, from.x, from.y, from.z, end.x, end.y, end.z, HIT)) return false;

        PartDefinition def = parts.part(HIT.part);
        float dmg = DamageModel.directPartDamage(def, amount, cfg);
        parts.recordHit(HIT.part, HIT.point[0], HIT.point[1], HIT.point[2]);
        if (dmg > 0) {
            onChange(vehicle, parts, parts.damage(HIT.part, dmg));
        }
        return true;
    }

    /** Entry parameter of from→to into SBW's hull OBBs (or the AABB when the vehicle has none), -1 if missed. */
    private static double hullEntry(VehicleEntity vehicle, Vec3 from, Vec3 to) {
        List<OBB> obbs = vehicle.getOBBs();
        double best = -1;
        if (obbs != null && !obbs.isEmpty()) {
            for (OBB o : obbs) {
                PartGeometry.toObb(o, HULL);
                double t = HULL.clip(from.x, from.y, from.z, to.x, to.y, to.z);
                if (t >= 0 && (best < 0 || t < best)) best = t;
            }
            return best;
        }
        AABB box = vehicle.getBoundingBox();
        if (box.contains(from)) return 0;
        Optional<Vec3> clip = box.clip(from, to);
        if (clip.isEmpty()) return -1;
        return from.distanceTo(clip.get()) / from.distanceTo(to);
    }

    private static boolean explosion(VehicleEntity vehicle, VehicleParts parts, DamageSource source, float amount, WAConfig cfg) {
        double cx, cy, cz, radius;
        double size = Math.max(vehicle.getBbWidth(), vehicle.getBbHeight());
        if (ExplosionTracker.find(vehicle.level(), vehicle.position(), size, EXPLOSION)) {
            cx = EXPLOSION[0];
            cy = EXPLOSION[1];
            cz = EXPLOSION[2];
            radius = EXPLOSION[3];
        } else {
            Vec3 pos = source.getSourcePosition();
            if (pos == null) return false;
            cx = pos.x;
            cy = pos.y;
            cz = pos.z;
            radius = DamageModel.estimateExplosionRadius(amount);
        }
        radius *= cfg.explosionRadiusFactor();
        if (radius <= 0) return false;

        boolean any = false;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i) || parts.hitboxGone(i)) continue;
            Obb box = parts.obb(i);
            double d = DamageModel.distanceTo(box, cx, cy, cz);
            if (d >= radius) continue;
            box.closestPoint(cx, cy, cz, POINT);
            boolean shielded = shielded(vehicle, cx, cy, cz, POINT);
            float dmg = DamageModel.explosionPartDamage(parts.part(i), amount, d, radius, shielded, cfg);
            if (dmg > 0) {
                onChange(vehicle, parts, parts.damage(i, dmg));
                any = true;
            }
        }
        return any;
    }

    /** True if the line from the explosion to the part passes through one of SBW's body OBBs first. */
    private static boolean shielded(VehicleEntity vehicle, double cx, double cy, double cz, double[] target) {
        List<OBB> obbs = vehicle.getOBBs();
        if (obbs == null || obbs.isEmpty()) return false;
        for (OBB o : obbs) {
            if (!"BODY".equals(o.part.name())) continue;
            PartGeometry.toObb(o, HULL);
            if (HULL.contains(cx, cy, cz)) continue;
            double t = HULL.clip(cx, cy, cz, target[0], target[1], target[2]);
            if (t >= 0 && t < 0.999) return true;
        }
        return false;
    }

    /** Side effects of a state change on the server: a small explosion, ammo rack detonation. */
    public static void onChange(VehicleEntity vehicle, VehicleParts parts, VehicleParts.Change change) {
        if (change == null || !change.becameDestroyed()) return;
        PartDefinition def = parts.part(change.index());
        WAConfig cfg = WAConfig.get();
        explode(vehicle, parts.obb(change.index()), def.type());
        if (def.type() == PartType.AMMO_RACK && cfg.ammoRackDetonationChance() > 0
                && vehicle.getRandom().nextDouble() < cfg.ammoRackDetonationChance()
                && vehicle.level() instanceof ServerLevel level) {
            Obb box = parts.obb(change.index());
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, box.cx, box.cy, box.cz, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, box.cx, box.cy, box.cz, 30, 0.6, 0.6, 0.6, 0.08);
            level.playSound(null, box.cx, box.cy, box.cz, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4f, 0.8f);
            PartRuntime rt = PartManager.runtime(vehicle);
            rt.reentrant = true;
            try {
                // send = false: no hit indicator, no part routing; just the hull damage
                vehicle.onHurt((float) (vehicle.getMaxHealth() * cfg.ammoRackDetonationHullFraction()), null, false);
            } finally {
                rt.reentrant = false;
            }
        }
    }

    /**
     * The part's own small explosion (SBW's explosion particles, sound and shake; no block or entity damage), sized by
     * {@link PartExplosion}.
     */
    private static void explode(VehicleEntity vehicle, Obb box, PartType type) {
        int tier = PartExplosion.tier(type, box);
        if (tier == PartExplosion.NONE || !(vehicle.level() instanceof ServerLevel level)) return;
        Vec3 pos = new Vec3(box.cx, box.cy + box.hy * 0.5, box.cz);
        try {
            switch (tier) {
                case PartExplosion.MINI -> ParticleTool.spawnMiniExplosionParticles(level, pos);
                case PartExplosion.SMALL -> ParticleTool.spawnSmallExplosionParticles(level, pos);
                default -> ParticleTool.spawnMediumExplosionParticles(level, pos);
            }
        } catch (LinkageError e) {
            // An SBW version without these helpers: a vanilla puff instead
            level.sendParticles(ParticleTypes.EXPLOSION, pos.x, pos.y, pos.z, tier, 0.2, 0.2, 0.2, 0);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 0.8f * tier, 1.4f);
        }
    }

    /** Used by commands: applies damage to one part as if it was hit. */
    public static void damagePart(VehicleEntity vehicle, VehicleParts parts, int index, float amount) {
        PartManager.updateObbs(vehicle, parts, 1f);
        Obb box = parts.obb(index);
        parts.recordHit(index, box.cx, box.cy, box.cz);
        onChange(vehicle, parts, parts.damage(index, amount));
        PartManager.commit(vehicle, parts);
    }
}
