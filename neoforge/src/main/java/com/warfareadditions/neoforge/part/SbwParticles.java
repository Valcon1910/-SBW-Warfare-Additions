package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.client.particle.CustomCloudOption;
import com.warfareadditions.core.WAConstants;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.concurrent.ThreadLocalRandom;

/**
 * SBW's own particles for every smoke, fire and blast this mod makes: SBW's cloud particle tinted grey for smoke and
 * red/orange for fire, and SBW's fire_star sparks. No vanilla smoke, fire or explosion particles.
 */
public final class SbwParticles {
    private static ParticleOptions sparkParticle;

    private SbwParticles() {
    }

    /** SBW's spark particle if present (looked up by id, version-safe), else a vanilla stand-in. */
    public static ParticleOptions spark() {
        if (sparkParticle == null) {
            var type = BuiltInRegistries.PARTICLE_TYPE.get(ResourceLocation.fromNamespaceAndPath(WAConstants.SBW_MOD_ID, "fire_star"));
            sparkParticle = type instanceof SimpleParticleType simple ? simple : ParticleTypes.ELECTRIC_SPARK;
        }
        return sparkParticle;
    }

    /** A rising grey smoke cloud: {@code grey} 0 = black, 1 = white. */
    public static CustomCloudOption smoke(float grey, int life, float size) {
        return new CustomCloudOption(grey, grey, grey, life, size, -0.03f, false, false);
    }

    /** SBW's red fire core (the low-health vehicle fire). */
    public static CustomCloudOption fireCore(int life, float size) {
        return new CustomCloudOption(1.0f, 0.1f, 0.0f, life, size, -0.07f, true, true);
    }

    /** SBW's orange flame. */
    public static CustomCloudOption flame(int life, float size) {
        return new CustomCloudOption(1.0f, 0.35f, 0.0f, life, size, -0.07f, false, true);
    }

    /**
     * A blast built from SBW particles only: a fireball of flame clouds, dark smoke and sparks. {@code size} 1 is a
     * small part explosion; bigger values scale it up.
     */
    public static void blast(ServerLevel level, double x, double y, double z, float size, float volume, float pitch) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double spread = 0.4 * size;
        int n = Math.round(4 * size);
        for (int i = 0; i < n; i++) {
            level.sendParticles(fireCore(20 + r.nextInt(15), 2.5f * size), x, y, z, 1, spread, spread, spread, 0.05);
            level.sendParticles(flame(15 + r.nextInt(15), 2.0f * size), x, y, z, 1, spread, spread, spread, 0.08);
        }
        level.sendParticles(smoke(0.15f, 80 + r.nextInt(40), 3.0f * size), x, y, z, n * 2, spread, spread, spread, 0.05);
        level.sendParticles(spark(), x, y, z, n * 4, spread, spread, spread, 0.4);
        level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, volume, pitch);
    }
}
