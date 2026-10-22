package com.componentdamage.core.effect;

import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;

import java.util.random.RandomGenerator;

/**
 * Decides which ambient particles a vehicle emits this tick from its synced part states. Client side only, and it
 * spawns nothing itself.
 */
public final class EffectPlanner {
    /** Vanilla particle setting: 0 = All, 1 = Decreased, 2 = Minimal. */
    public static double particleSettingScale(int particleStatus) {
        return switch (particleStatus) {
            case 0 -> 1.0;
            case 1 -> 0.5;
            default -> 0.2;
        };
    }

    private EffectPlanner() {
    }

    /**
     * @param scale    combined multiplier (particle setting * intensity config * distance falloff)
     * @param budget   maximum particles for this vehicle this tick
     * @param inWater     fires do not emit under water
     * @param groundSpeed horizontal speed in blocks per tick while on the ground, 0 in the air
     */
    public static void plan(VehicleParts parts, double scale, int budget, boolean inWater, double groundSpeed,
                            RandomGenerator random, EmissionBuffer out) {
        plan(parts, scale, budget, i -> inWater, groundSpeed, random, out);
    }

    /** As above, with "under water" decided per part (a ship's deck parts burn while its hull floats). */
    public static void plan(VehicleParts parts, double scale, int budget, java.util.function.IntPredicate underwater,
                            double groundSpeed, RandomGenerator random, EmissionBuffer out) {
        out.clear();
        if (scale <= 0 || budget <= 0) return;
        for (int i = 0; i < parts.size() && out.particles() < budget; i++) {
            if (!parts.enabled(i)) continue;
            PartDefinition def = parts.part(i);
            PartType type = def.type();
            double s = scale * def.effects().intensity();
            PartState state = parts.state(i);
            boolean inWater = underwater.test(i);
            boolean burning = parts.burning(i) && !inWater;

            if (burning) {
                emit(out, budget, random, EffectKind.FIRE, i, 0.6 * s, 1);
                emit(out, budget, random, EffectKind.SMOKE_COLUMN, i, 0.35 * s, 1);
                continue;
            }

            boolean smokes = def.effects().smokes(type);
            switch (state) {
                case HEALTHY -> {
                }
                case DAMAGED -> {
                    if (smokes) emit(out, budget, random, EffectKind.SMOKE_LIGHT, i, 0.22 * s, 1);
                    if (type == PartType.FUEL_TANK) emit(out, budget, random, EffectKind.OIL_DRIP, i, 0.1 * s, 1);
                }
                case CRITICAL -> {
                    if (smokes) emit(out, budget, random, EffectKind.SMOKE_HEAVY, i, 0.45 * s, 2);
                    if (!type.isLocomotion()) emit(out, budget, random, EffectKind.SPARK, i, 0.06 * s, 2);
                    if (type == PartType.FUEL_TANK) emit(out, budget, random, EffectKind.OIL_DRIP, i, 0.3 * s, 1);
                }
                case DESTROYED -> {
                    // Tracks and wheels just fall off (their bones are hidden): no smoke or fire, which wouldn't be
                    // realistic. What is left grinds on the ground while the vehicle moves: tiny sparks
                    if (type.isLocomotion()) {
                        if (groundSpeed > 0.02) {
                            emit(out, budget, random, EffectKind.WHEEL_SPARK, i, Math.min(2.0, groundSpeed * 6) * s, 2);
                        }
                        break;
                    }
                    // Broken helicopter rotors (main and tail) just stop, and parts whose effects turn smoke or fire
                    // off (e.g. boat propellers) don't get them when destroyed either
                    if (type == PartType.TAIL_ROTOR || type == PartType.MAIN_ROTOR) break;
                    // Every other destroyed part (but the turret ring) burns like an SBW vehicle that is about to die: large and campfire
                    // smoke plus SBW's fire clouds (no fire under water)
                    if (!Boolean.FALSE.equals(def.effects().smoke())) {
                        emit(out, budget, random, EffectKind.SMOKE_HEAVY, i, 0.6 * s, 1);
                        emit(out, budget, random, EffectKind.SMOKE_COLUMN, i, 0.35 * s, 1);
                    }
                    // A destroyed turret ring throws its turret off (see TurretFlight): the ring smokes, it doesn't burn.
                    // A one-piece turret that stays on (falls_off false) burns where it is
                    if (!inWater && (type != PartType.TURRET_RING || !def.fallsOff()) && !Boolean.FALSE.equals(def.effects().fire())) {
                        emit(out, budget, random, EffectKind.WRECK_FIRE, i, 0.5 * s, 1);
                    }
                }
            }
        }
    }

    /** Emits up to {@code max} particles where the expected count per tick is {@code rate} (fractional = chance). */
    private static void emit(EmissionBuffer out, int budget, RandomGenerator random, EffectKind kind, int part,
                             double rate, int max) {
        int count = (int) rate;
        if (random.nextDouble() < rate - count) count++;
        count = Math.min(count, max);
        for (int k = 0; k < count && out.particles() < budget; k++) {
            float ux = (float) (random.nextDouble() * 2 - 1) * 0.8f;
            float uz = (float) (random.nextDouble() * 2 - 1) * 0.8f;
            // Smoke and fire rise from the top of the box, drips and wheel sparks come from the bottom, sparks anywhere
            float uy = switch (kind) {
                case OIL_DRIP, WHEEL_SPARK -> -1f;
                case SPARK -> (float) (random.nextDouble() * 2 - 1);
                default -> 0.9f;
            };
            out.add(kind, part, ux, uy, uz);
        }
    }
}
