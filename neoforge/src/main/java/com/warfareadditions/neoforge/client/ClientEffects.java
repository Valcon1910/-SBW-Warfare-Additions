package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.client.particle.CustomCloudOption;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.damage.ModifierCalculator;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.EffectKind;
import com.warfareadditions.core.effect.EffectPlanner;
import com.warfareadditions.core.effect.EmissionBuffer;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartManager;
import com.warfareadditions.neoforge.part.PartRuntime;
import com.warfareadditions.neoforge.registry.WARegistry;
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

import java.util.SplittableRandom;

/**
 * Client-side, state-driven part effects: ambient smoke/fire per tick and one-shot bursts on hits and state
 * transitions. Nothing is spawned by the server; every client derives the same effects from the synced state.
 */
public final class ClientEffects {
    private static final SplittableRandom RANDOM = new SplittableRandom();
    private static final EmissionBuffer BUFFER = new EmissionBuffer(64);
    private static final double[] POINT = new double[3];
    private static final BlockParticleOption DEBRIS_METAL = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
    private static final BlockParticleOption DEBRIS_DARK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COAL_BLOCK.defaultBlockState());

    private static ParticleOptions sparkParticle;

    private ClientEffects() {
    }

    /** SBW's spark particle if present (looked up by id, version-safe), else a vanilla stand-in. */
    private static ParticleOptions spark() {
        if (sparkParticle == null) {
            var type = BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "fire_star"));
            sparkParticle = type instanceof SimpleParticleType simple ? simple : ParticleTypes.ELECTRIC_SPARK;
        }
        return sparkParticle;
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
            if (!(entity instanceof VehicleEntity vehicle) || vehicle.isWreck()) continue;
            VehicleParts parts = PartManager.peek(vehicle);
            if (parts == null) continue;
            double distSq = vehicle.distanceToSqr(camera);
            if (distSq > maxDistSq) continue;
            if (!parts.anyDamaged() && !parts.anyBurning()) continue;

            PartManager.updateObbs(vehicle, parts, 1f);
            // Halve emission rate in the far half of the effect range
            double scale = baseScale * (distSq > maxDistSq * 0.25 ? 0.5 : 1.0);
            EffectPlanner.plan(parts, scale, budget, vehicle.isInWater(), RANDOM, BUFFER);
            for (int k = 0; k < BUFFER.size(); k++) {
                Obb box = parts.obb(BUFFER.part(k));
                box.localPoint(BUFFER.localX(k), BUFFER.localY(k), BUFFER.localZ(k), POINT);
                spawn(level, BUFFER.kind(k), POINT[0], POINT[1], POINT[2], vehicle.getDeltaMovement());
            }
            sounds(level, vehicle, parts, time, distSq);
        }
    }

    private static void spawn(ClientLevel level, EffectKind kind, double x, double y, double z, Vec3 carry) {
        double vx = carry.x * 0.6, vy = carry.y * 0.6, vz = carry.z * 0.6;
        switch (kind) {
            case SMOKE_LIGHT -> level.addParticle(ParticleTypes.SMOKE, x, y, z, vx + jitter(0.02), vy + 0.06, vz + jitter(0.02));
            case SMOKE_HEAVY -> level.addParticle(ParticleTypes.LARGE_SMOKE, x, y, z, vx + jitter(0.03), vy + 0.08, vz + jitter(0.03));
            case SMOKE_COLUMN -> level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, jitter(0.01), 0.07, jitter(0.01));
            case SPARK -> level.addParticle(spark(), x, y, z, jitter(0.25), RANDOM.nextDouble() * 0.25, jitter(0.25));
            case FLAME -> level.addParticle(ParticleTypes.FLAME, x, y, z, vx + jitter(0.03), vy + 0.04, vz + jitter(0.03));
            case WRECK_FIRE -> {
                // The same two clouds SBW spawns on a vehicle below 10 % health: a red core and an orange flame
                float r = (float) (RANDOM.nextDouble() * 2 - 1);
                level.addAlwaysVisibleParticle(new CustomCloudOption(1.0f, 0.1f, 0.0f, (int) (240 + 40 * r), 2.5f + 0.5f * r, -0.07f, true, true),
                        true, x, y, z, vx + jitter(0.01), vy + 0.01, vz + jitter(0.01));
                level.addAlwaysVisibleParticle(new CustomCloudOption(1.0f, 0.35f, 0.0f, (int) (80 + 40 * r), 1.5f + 0.5f * r, -0.07f, false, true),
                        true, x, y, z, vx + jitter(0.01), vy + 0.01, vz + jitter(0.01));
            }
            case EMBER -> level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
            case OIL_DRIP -> level.addParticle(ParticleTypes.SQUID_INK, x, y, z, 0, -0.12, 0);
        }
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
        } else if (type == PartType.TURRET_RING || type == PartType.MAIN_GUN) {
            burst(level, box, spark(), n, 0.4);
            burst(level, box, ParticleTypes.LARGE_SMOKE, n / 3, 0.08);
            play(level, box, WARegistry.PART_DESTROYED.get(), 1.6f, 1.3f);
        } else {
            // Engines, fuel tanks, ammo racks: they burst into flames
            burst(level, box, ParticleTypes.FLAME, n, 0.15);
            burst(level, box, ParticleTypes.LARGE_SMOKE, n / 2, 0.1);
            burst(level, box, spark(), n / 2, 0.35);
            play(level, box, WARegistry.PART_DESTROYED.get(), 2.5f, 0.85f);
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
}
