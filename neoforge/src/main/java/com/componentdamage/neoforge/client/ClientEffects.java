package com.componentdamage.neoforge.client;

import com.atsuishio.superbwarfare.client.particle.CustomCloudOption;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.componentdamage.core.WAConstants;
import com.componentdamage.core.config.WAClientConfig;
import com.componentdamage.core.damage.ModifierCalculator;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.effect.EffectKind;
import com.componentdamage.core.effect.EffectPlanner;
import com.componentdamage.core.effect.EmissionBuffer;
import com.componentdamage.core.effect.FireScale;
import com.componentdamage.core.effect.WreckFire;
import com.componentdamage.core.math.Obb;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import com.componentdamage.neoforge.part.PartGeometry;
import com.componentdamage.neoforge.part.PartManager;
import com.componentdamage.neoforge.part.PartRuntime;
import com.componentdamage.neoforge.part.SbwParticles;
import com.componentdamage.neoforge.registry.WARegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.SplittableRandom;

/**
 * Client-side, state-driven part effects: ambient smoke/fire per tick and one-shot bursts on hits and state
 * transitions. Nothing is spawned by the server; every client derives the same effects from the synced state.
 */
public final class ClientEffects {
    private static final SplittableRandom RANDOM = new SplittableRandom();
    private static final EmissionBuffer BUFFER = new EmissionBuffer(64);
    private static final double[] POINT = new double[3];
    /** A wreck's hitboxes (SBW's, or ours), reused every tick. */
    private static final Obb[] WRECK_BOXES = newBoxes(64);
    private static final BlockParticleOption DEBRIS_METAL = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
    private static final BlockParticleOption DEBRIS_DARK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COAL_BLOCK.defaultBlockState());

    private static Obb[] newBoxes(int n) {
        Obb[] boxes = new Obb[n];
        for (int i = 0; i < n; i++) boxes[i] = new Obb();
        return boxes;
    }

    private ClientEffects() {
    }

    private static ParticleOptions spark() {
        return SbwParticles.spark();
    }

    private static double particleScale(Minecraft mc) {
        return EffectPlanner.particleSettingScale(mc.options.particles().get().getId()) * WAClientConfig.get().effectIntensity();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        WAClientConfig cfg = WAClientConfig.get();
        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        double maxDist = cfg.effectRenderDistance();
        double maxDistSq = maxDist * maxDist;
        double baseScale = particleScale(mc);
        int budget = cfg.maxParticlesPerVehicleTick();
        long time = level.getGameTime();

        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof VehicleEntity vehicle)) continue;
            // At any distance, so a turret never pops off late when the player comes closer
            if (vehicle.isWreck()) wreckTurret(level, vehicle, PartManager.peek(vehicle));
            else PartManager.runtime(vehicle).seenIntact = true;
            double distSq = vehicle.distanceToSqr(camera);
            if (distSq > maxDistSq) continue;
            // Halve emission rate in the far half of the effect range
            double scale = baseScale * (distSq > maxDistSq * 0.25 ? 0.5 : 1.0);
            VehicleParts parts = PartManager.peek(vehicle);
            if (vehicle.isWreck()) {
                wreckFire(level, vehicle, parts, scale);
                continue;
            }
            if (parts == null) continue;
            if (!parts.anyDamaged() && !parts.anyBurning()) continue;

            PartManager.updateObbs(vehicle, parts, 1f);
            Vec3 motion = vehicle.getDeltaMovement();
            double groundSpeed = vehicle.onGround() ? motion.horizontalDistance() : 0;
            // Per part: a ship's hull sits in water, but its deck parts still burn
            boolean wet = vehicle.isInWater();
            VehicleParts p = parts;
            EffectPlanner.plan(parts, scale, budget, i -> wet && partUnderwater(vehicle, p.obb(i)), groundSpeed, RANDOM, BUFFER);
            for (int k = 0; k < BUFFER.size(); k++) {
                int part = BUFFER.part(k);
                Obb box = parts.obb(part);
                box.localPoint(BUFFER.localX(k), BUFFER.localY(k), BUFFER.localZ(k), POINT);
                spawn(level, BUFFER.kind(k), POINT[0], POINT[1], POINT[2], motion, FireScale.of(box, parts.part(part).type()));
            }
            sounds(level, vehicle, parts, time, distSq);
        }
    }

    /**
     * SBW burns a wreck from one point above its centre; this sets every hitbox alight too (not wheels or tracks): SBW's own boxes, else our
     * part boxes, at random points all over each box.
     */
    private static void wreckFire(ClientLevel level, VehicleEntity vehicle, VehicleParts parts, double scale) {
        if (vehicle.isInWater() || scale <= 0) return;
        int n = 0;
        List<OBB> obbs = vehicle.getOBBs();
        if (obbs != null && !obbs.isEmpty()) {
            for (OBB o : obbs) {
                if (n == WRECK_BOXES.length) break;
                // Wheels and tracks don't burn
                if (PartGeometry.isHitbox(o) && !o.part.name().startsWith("WHEEL")) PartGeometry.toObb(o, WRECK_BOXES[n++]);
            }
        } else if (parts != null) {
            PartManager.updateObbs(vehicle, parts, 1f);
            for (int i = 0; i < parts.size() && n < WRECK_BOXES.length; i++) {
                if (parts.enabled(i) && !parts.part(i).type().isLocomotion()) WRECK_BOXES[n++].copy(parts.obb(i));
            }
        }
        if (n == 0) return;
        int started = 0;
        for (int i = 0; i < n && started < WreckFire.MAX_PER_TICK; i++) {
            Obb box = WRECK_BOXES[i];
            if (RANDOM.nextDouble() >= WreckFire.rate(box) * scale) continue;
            WreckFire.point(box, RANDOM, POINT);
            spawn(level, EffectKind.WRECK_FIRE, POINT[0], POINT[1], POINT[2], vehicle.getDeltaMovement(), FireScale.of(box, PartType.BODY));
            started++;
        }
    }

    private static void spawn(ClientLevel level, EffectKind kind, double x, double y, double z, Vec3 carry, float fire) {
        double vx = carry.x * 0.6, vy = carry.y * 0.6, vz = carry.z * 0.6;
        switch (kind) {
            case SMOKE_LIGHT -> level.addParticle(SbwParticles.smoke(0.55f, 30 + RANDOM.nextInt(20), 0.8f), x, y, z, vx + jitter(0.02), vy + 0.06, vz + jitter(0.02));
            case SMOKE_HEAVY -> level.addParticle(SbwParticles.smoke(0.18f, 50 + RANDOM.nextInt(30), 1.5f), x, y, z, vx + jitter(0.03), vy + 0.08, vz + jitter(0.03));
            case SMOKE_COLUMN -> level.addAlwaysVisibleParticle(SbwParticles.smoke(0.1f, 160 + RANDOM.nextInt(80), 2.5f), true, x, y, z, jitter(0.01), 0.07, jitter(0.01));
            case SPARK -> level.addParticle(spark(), x, y, z, jitter(0.25), RANDOM.nextDouble() * 0.25, jitter(0.25));
            case WHEEL_SPARK -> level.addParticle(spark(), x, y, z, vx + jitter(0.08), 0.04 + RANDOM.nextDouble() * 0.08, vz + jitter(0.08));
            case FIRE -> sbwFire(level, x, y, z, vx, vy, vz, fire * 0.7f, false);
            case WRECK_FIRE -> sbwFire(level, x, y, z, vx, vy, vz, fire, true);
            case OIL_DRIP -> level.addParticle(ParticleTypes.SQUID_INK, x, y, z, 0, -0.12, 0);
        }
    }

    /**
     * SBW's fire: the clouds it spawns on a vehicle below 10 % health (a red core and an orange flame), sized and
     * timed by the part's fire scale ({@link FireScale}). A burning part only shows the flame.
     */
    private static void sbwFire(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, float fire, boolean core) {
        float r = (float) (RANDOM.nextDouble() * 2 - 1);
        double rise = FireScale.rise(fire);
        if (core) {
            level.addAlwaysVisibleParticle(new CustomCloudOption(1.0f, 0.1f, 0.0f, FireScale.lifetime(fire, (int) (240 + 40 * r)),
                    FireScale.size(fire, 2.5f + 0.5f * r), -0.07f, true, true), true, x, y, z, vx + jitter(0.01), vy + rise, vz + jitter(0.01));
        }
        level.addAlwaysVisibleParticle(new CustomCloudOption(1.0f, 0.35f, 0.0f, FireScale.lifetime(fire, (int) (80 + 40 * r)),
                FireScale.size(fire, 1.5f + 0.5f * r), -0.07f, false, true), true, x, y, z, vx + jitter(0.01), vy + rise, vz + jitter(0.01));
    }

    private static double jitter(double amount) {
        return (RANDOM.nextDouble() * 2 - 1) * amount;
    }

    /** Sputtering engines and crackling fires (rate limited, positional). */
    private static void sounds(ClientLevel level, VehicleEntity vehicle, VehicleParts parts, long time, double distSq) {
        if (distSq > 48 * 48) return;
        PartRuntime rt = PartManager.runtime(vehicle);
        int seed = vehicle.getUUID().hashCode();
        boolean sputterStart = Math.floorMod(time + (long) seed * 7919L, 40L) == 0 && Math.abs(vehicle.getPower()) > 0.02f;
        for (int i = 0; i < parts.size(); i++) {
            if (!parts.enabled(i)) continue;
            Obb box = parts.obb(i);
            if (parts.burning(i) && !vehicle.isInWater() && time - rt.lastFireSound >= 30) {
                rt.lastFireSound = time;
                play(level, box, WARegistry.FIRE_LOOP.get(), 0.9f, 0.9f + RANDOM.nextFloat() * 0.2f);
            }
            if (sputterStart && parts.part(i).type() == PartType.ENGINE && parts.state(i) == PartState.CRITICAL
                    && ModifierCalculator.sputterTick(time, seed)) {
                play(level, box, WARegistry.ENGINE_SPUTTER.get(), 1.0f, 0.8f + RANDOM.nextFloat() * 0.3f);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // One-shot effects (from sync packets)
    // ---------------------------------------------------------------------------------------------------------------

    /** Metal sparks, a few chips and a distinct clank at the impact point of a part hit. */
    public static void onPartHit(VehicleEntity vehicle, VehicleParts parts, int part, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || part < 0 || part >= parts.size()) return;
        if (vehicle.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) > sq(WAClientConfig.get().effectRenderDistance())) return;
        int n = count(mc, 8);
        for (int i = 0; i < n; i++) {
            level.addParticle(spark(), x, y, z, jitter(0.35), RANDOM.nextDouble() * 0.3, jitter(0.35));
        }
        for (int i = 0; i < Math.max(1, n / 3); i++) {
            level.addParticle(DEBRIS_METAL, x, y, z, jitter(0.2), RANDOM.nextDouble() * 0.2, jitter(0.2));
        }
        level.playLocalSound(x, y, z, WARegistry.PART_HIT.get(), SoundSource.NEUTRAL, 1.4f, 0.9f + RANDOM.nextFloat() * 0.25f, false);
    }

    public static void onTransition(VehicleEntity vehicle, VehicleParts parts, int index, PartState before, PartState now) {
        if (now != PartState.DESTROYED || before == PartState.DESTROYED) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        PartManager.updateObbs(vehicle, parts, 1f);
        Obb box = parts.obb(index);
        PartDefinition def = parts.part(index);
        PartType type = def.type();
        int n = count(mc, 24);

        if (type.isLocomotion()) {
            burst(level, box, DEBRIS_DARK, n, 0.35);
            burst(level, box, DEBRIS_METAL, n / 2, 0.3);
            play(level, box, WARegistry.TRACK_SNAP.get(), 2.0f, 0.9f);
        } else if (type.isRotorOrPropeller()) {
            burst(level, box, DEBRIS_METAL, n, 0.5);
            burst(level, box, spark(), n / 2, 0.4);
            play(level, box, WARegistry.ROTOR_SPIN_DOWN.get(), 2.5f, 1.0f);
        } else if (type == PartType.TURRET_RING && def.fallsOff()) {
            // The turret is blown off its ring as SBW's own turret wreck (SbwTurretWreck), unless the hull already threw it off
            PartRuntime rt = PartManager.runtime(vehicle);
            if (!rt.wreckTurretOff) turretPop(level, box, n);
        } else if (type == PartType.MAIN_GUN) {
            burst(level, box, spark(), n, 0.4);
            sbwSmoke(level, box, n / 3);
            play(level, box, WARegistry.PART_DESTROYED.get(), 1.6f, 1.3f);
        } else {
            // Engines, fuel tanks, ammo racks: they burst into SBW's flames
            float fire = FireScale.of(box, type);
            for (int i = 0; i < Math.max(1, n / 6); i++) {
                box.localPoint(RANDOM.nextDouble() * 2 - 1, 0.8, RANDOM.nextDouble() * 2 - 1, POINT);
                sbwFire(level, POINT[0], POINT[1], POINT[2], jitter(0.05), 0.02, jitter(0.05), fire, true);
            }
            sbwSmoke(level, box, n / 2);
            burst(level, box, spark(), n / 2, 0.35);
            play(level, box, WARegistry.PART_DESTROYED.get(), 2.5f, 0.85f);
        }
    }

    /** The bang of a turret thrown off: metal chunks, smoke and sparks, no fire. */
    private static void turretPop(ClientLevel level, Obb box, int n) {
        burst(level, box, DEBRIS_METAL, n, 0.5);
        burst(level, box, DEBRIS_DARK, n / 2, 0.4);
        sbwSmoke(level, box, n / 2);
        burst(level, box, spark(), n / 2, 0.4);
        play(level, box, WARegistry.PART_DESTROYED.get(), 3.0f, 0.7f);
    }

    /** A puff of SBW's dark grey cloud particles over a box (no vanilla smoke or explosion). */
    private static void sbwSmoke(ClientLevel level, Obb box, int count) {
        for (int i = 0; i < count; i++) {
            box.localPoint(RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1, POINT);
            float grey = 0.2f + 0.1f * RANDOM.nextFloat();
            level.addAlwaysVisibleParticle(SbwParticles.smoke(grey, 60 + RANDOM.nextInt(40), 2.0f + RANDOM.nextFloat()), true, POINT[0], POINT[1], POINT[2], jitter(0.08), 0.05 + RANDOM.nextDouble() * 0.08, jitter(0.08));
        }
    }

    /**
     * The hull was destroyed while the turret ring was intact: the turret pops off as well. A vehicle that was already a
     * wreck when first seen just has no turret.
     */
    private static void wreckTurret(ClientLevel level, VehicleEntity vehicle, VehicleParts parts) {
        PartRuntime rt = PartManager.runtime(vehicle);
        if (rt.wreckTurretOff) return;
        rt.wreckTurretOff = true;
        if (rt.turretRingDestroyed || !rt.seenIntact || parts == null) return;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.part(i).type() != PartType.TURRET_RING || !parts.part(i).fallsOff()) continue;
            PartManager.updateObbs(vehicle, parts, 1f);
            rt.turretLaunch = level.getGameTime();
            turretPop(level, parts.obb(i), count(Minecraft.getInstance(), 24));
            return;
        }
    }

    private static void burst(ClientLevel level, Obb box, ParticleOptions particle, int count, double speed) {
        for (int i = 0; i < count; i++) {
            box.localPoint(RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1, RANDOM.nextDouble() * 2 - 1, POINT);
            level.addParticle(particle, POINT[0], POINT[1], POINT[2], jitter(speed), RANDOM.nextDouble() * speed, jitter(speed));
        }
    }

    private static void play(ClientLevel level, Obb box, SoundEvent sound, float volume, float pitch) {
        level.playLocalSound(box.cx, box.cy, box.cz, sound, SoundSource.NEUTRAL, volume, pitch, false);
    }

    private static int count(Minecraft mc, int base) {
        return (int) Math.max(1, Math.round(base * particleScale(mc)));
    }

    private static double sq(double v) {
        return v * v;
    }

    private static boolean partUnderwater(VehicleEntity vehicle, Obb box) {
        return vehicle.level().getFluidState(net.minecraft.core.BlockPos.containing(box.cx, box.cy, box.cz))
                .is(net.minecraft.tags.FluidTags.WATER);
    }
}
