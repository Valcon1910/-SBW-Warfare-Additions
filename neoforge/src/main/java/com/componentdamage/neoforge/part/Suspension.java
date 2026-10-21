package com.componentdamage.neoforge.part;

import com.componentdamage.neoforge.registry.WARegistry;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.damage.ModifierCalculator;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Wheel suspension, run every tick on both sides. Each intact wheel has a spring and a shock absorber: it is pushed
 * toward the ground under it, compressing over bumps and drooping into dips. The springs carry the hull: their
 * compression lifts and tilts it (heave, pitch and roll on top of SBW's terrain tilt), and wheels that hang in the air
 * give no grip. Wheels differ: bigger wheels are softer with more travel, front axles are bouncier than rear ones.
 * <p>
 * Tracks ride on a row of sprung road wheels spread along their length, one every ~{@link #ROAD_WHEEL_PITCH} blocks.
 * They differ too: taller tracks (heavier vehicles) get bigger road wheels with softer springs and more travel, and
 * along each track the first and last road wheels carry stiffer springs and shock absorbers while the middle ones
 * hang on softer, lightly damped torsion bars.
 */
public final class Suspension {
    /** Wheel travel up or down from rest, as a share of the wheel's radius. */
    private static final double TRAVEL = 0.4;
    /** Spring stiffness (per tick²) of a 0.5-block-radius wheel; scales with 1/radius. */
    private static final double STIFFNESS = 0.55;
    /** Shock absorber damping ratio of the front axle and the rearmost one (in between: interpolated). */
    private static final double DAMPING_FRONT = 0.35, DAMPING_REAR = 0.6;
    /** Share of a spring's compression that moves the hull (the rest moves the wheel up into the hull). */
    public static final double HULL_SHARE = 0.5;
    /** Largest hull tilt (degrees) the springs alone can give. */
    private static final float MAX_TILT = 10f;

    /** Spacing (blocks) of a track's road wheels, and their count limits. */
    private static final double ROAD_WHEEL_PITCH = 1.1;
    private static final int MIN_ROAD_WHEELS = 4, MAX_ROAD_WHEELS = 8;
    /** Road wheel radius as a share of the track's height. */
    private static final double ROAD_WHEEL_SIZE = 0.3;
    /** Spring stiffness factor and damping ratio of the end road wheels (with shock absorbers) and the middle ones. */
    /** How far a road wheel may droop into a dip, as a share of its travel: the track holds it up over gaps. */
    private static final double TRACK_SAG = 0.35;
    /** Road wheel travel up or down from rest, as a share of the track's height. */
    private static final double TRACK_TRAVEL = 0.45;
    private static final double END_STIFFNESS = 1.35, END_DAMPING = 0.7, MID_STIFFNESS = 0.85, MID_DAMPING = 0.3;

    /** The server's {@code betaVehicleSuspension} game rule as last synced to this client. */
    public static boolean clientEnabled;

    private Suspension() {
    }

    /** Whether the beta wheel and track suspension runs (game rule {@code betaVehicleSuspension}, off by default). */
    public static boolean enabled(net.minecraft.world.level.Level level) {
        return level.isClientSide() ? clientEnabled : level.getGameRules().getBoolean(WARegistry.SUSPENSION_BETA);
    }

    /** Steps every wheel's spring; fills {@code rt.suspension} and the hull's heave, pitch and roll. */
    public static void tick(VehicleEntity vehicle, PartRuntime rt) {
        if (!enabled(vehicle.level())) {
            rt.suspension = null;
            rt.trackSuspension = null;
            rt.trackContact = null;
            rt.suspensionSink = rt.suspensionPitch = rt.suspensionRoll = 0f;
            rt.suspensionGrip = 1f;
            return;
        }
        VehicleParts parts = PartManager.peek(vehicle);
        int n = parts == null ? 0 : parts.size();
        if (rt.suspension == null || rt.suspension.length != n * 4) rt.suspension = new double[n * 4];
        double[] w = rt.suspension;
        int maxPoints = n;
        for (int i = 0; i < n; i++) if (parts.part(i).type().isTrack()) maxPoints += MAX_ROAD_WHEELS;
        double[] x = new double[maxPoints], z = new double[maxPoints], drop = new double[maxPoints];
        int[] stations = new int[n];
        int stationCount = 0;
        for (int i = 0; i < n; i++) {
            if (parts.part(i).type().isTrack()) stationCount += stations[i] = roadWheels(parts.part(i));
        }
        if (rt.trackSuspension == null || rt.trackSuspension.length != stationCount * 4) rt.trackSuspension = new double[stationCount * 4];
        double[] t = rt.trackSuspension;
        if (rt.trackContact == null || rt.trackContact.length != stationCount) rt.trackContact = new boolean[stationCount];
        boolean[] touched = rt.trackContact, now = new boolean[stationCount];
        int station = 0;
        int wheels = 0, grounded = 0, lastAxle = 0;
        for (int i = 0; i < n; i++) {
            if (parts.part(i).type() == PartType.WHEEL) lastAxle = Math.max(lastAxle, parts.part(i).axle());
        }
        for (int i = 0; i < n; i++) {
            PartDefinition def = parts.part(i);
            int k3 = i * 4;
            w[k3 + 2] = w[k3];
            if (def.type().isTrack()) {
                // Road wheels along the track, front (-z) to rear
                boolean dead = parts.state(i) == PartState.DESTROYED || vehicle.isWreck();
                double[] c = def.center();
                double length = def.size()[2], radius = Math.max(0.15, def.size()[1] * ROAD_WHEEL_SIZE);
                int count = stations[i], touching = 0;
                for (int j = 0; j < count; j++, station++) {
                    int s4 = station * 4;
                    t[s4 + 2] = t[s4];
                    if (dead) {
                        t[s4] = t[s4 + 1] = t[s4 + 2] = t[s4 + 3] = 0;
                        continue;
                    }
                    boolean end = j == 0 || j == count - 1;
                    double sz = c[2] - length / 2 + length * (j + 0.5) / count;
                    // Road wheel bottom sits at the track's bottom
                    double bottomY = c[1] - def.size()[1] * 0.5 + radius;
                    // The track only holds a road wheel up over a gap with ground on both sides; at the ends it hangs
                    boolean bridged = j > 0 && j < count - 1 && touched[station - 1] && touched[station + 1];
                    boolean contact = spring(vehicle, def, c[0], bottomY, sz, radius, def.size()[1] * TRACK_TRAVEL, t, s4,
                            end ? END_STIFFNESS : MID_STIFFNESS, end ? END_DAMPING : MID_DAMPING, bridged ? TRACK_SAG : 1);
                    now[station] = contact;
                    x[wheels] = c[0];
                    z[wheels] = sz;
                    drop[wheels++] = -t[s4] * HULL_SHARE;
                    if (contact) touching++;
                }
                // A taut track bridges small gaps: resting on two road wheels, all of it grips
                if (!dead) grounded += touching >= 2 ? count : touching;
                continue;
            }
            if (def.type() != PartType.WHEEL) continue;
            if (parts.state(i) == PartState.DESTROYED || vehicle.isWreck()) {
                w[k3] = w[k3 + 1] = w[k3 + 2] = w[k3 + 3] = 0;
                continue;
            }
            double radius = Math.max(0.15, def.size()[1] * 0.5);
            double[] c = def.center();
            double rearness = lastAxle > 0 ? def.axle() / (double) lastAxle : 0;
            double zeta = DAMPING_FRONT + (DAMPING_REAR - DAMPING_FRONT) * rearness;
            boolean contact = spring(vehicle, def, c[0], c[1], c[2], radius, TRAVEL * radius, w, k3, 1, zeta, 1);
            x[wheels] = c[0];
            z[wheels] = c[2];
            // Compressed springs (w > 0) push the hull up there: a negative drop
            drop[wheels++] = -w[k3] * HULL_SHARE;
            if (contact) grounded++;
        }
        rt.trackContact = now;
        rt.suspensionGrip = wheels == 0 ? 1f : grounded / (float) wheels;
        float[] pose = ModifierCalculator.fitPlane(x, z, drop, wheels);
        // SBW's collision already holds the hull up on the ground: springs may tilt it and let it settle into dips,
        // but never lift it as a whole (that left vehicles floating)
        rt.suspensionSink = Math.max(0f, pose[0]);
        rt.suspensionPitch = Mth.clamp(pose[1], -MAX_TILT, MAX_TILT);
        rt.suspensionRoll = Mth.clamp(pose[2], -MAX_TILT, MAX_TILT);
    }

    /**
     * Steps one spring and shock absorber: the wheel of {@code radius} centred at ({@code cx}, {@code cy}, {@code cz})
     * in the part's frame, moving up to {@code travel} either way, state {position, velocity, last position, rest gap} at {@code w[k]}. Returns whether it
     * touches the ground. {@code sag} limits how far below rest (share of the travel) it may droop.
     */
    private static boolean spring(VehicleEntity vehicle, PartDefinition def, double cx, double cy, double cz,
                                  double radius, double travel, double[] w, int k3, double stiffness, double zeta, double sag) {
        // Ground under the wheel's rest point, measured on SBW's own hull pose (without the pose the springs give
        // it): the hull carries HULL_SHARE of the compression and the wheel the rest, so contact means w = gap.
        // Measuring on the sprung pose instead fed the hull's motion back into the springs and made it shake.
        PartRuntime rt = PartManager.runtime(vehicle);
        rt.suppressWheelPose = true;
        Vector3d bottom;
        try {
            bottom = vehicle.getTransformFromString(def.transform(), 1f).transformPosition(new Vector3d(cx, cy - radius, cz));
        } finally {
            rt.suppressWheelPose = false;
        }
        // Probe a little further than the travel: a wheel only loses grip when the ground is truly out of reach
        double reach = travel * 2 + 0.25;
        BlockHitResult hit = vehicle.level().clip(new ClipContext(new Vec3(bottom.x, bottom.y + reach, bottom.z),
                new Vec3(bottom.x, bottom.y - reach, bottom.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
        boolean contact = hit.getType() != HitResult.Type.MISS;
        double gap = contact ? hit.getLocation().y - bottom.y : -reach;
        // Box positions are approximate: on level, settled ground, slowly learn each wheel's rest gap and
        // measure from it, so a slightly misplaced box never leaves a wheel sagging or a hull leaning
        if (contact && vehicle.onGround() && Math.abs(vehicle.getXRot()) < 2f && Math.abs(vehicle.getRoll()) < 2f
                && Math.abs(gap - w[k3 + 3]) < travel) {
            w[k3 + 3] += (gap - w[k3 + 3]) * 0.1;
        }
        double target = Mth.clamp(gap - w[k3 + 3], -travel * sag, travel);
        // Softer for longer travel; capped so one tick never overshoots
        double k = Math.min(0.5, STIFFNESS * stiffness * 0.5 / Math.max(radius, travel / TRAVEL));
        // Shock absorber applied implicitly: stable at any damping, so the wheel never chatters tick to tick
        w[k3 + 1] = (w[k3 + 1] + k * (target - w[k3])) / (1 + 2 * zeta * Math.sqrt(k));
        w[k3] += w[k3 + 1];
        // Settled: stop the last millimetres of motion from trembling the hull on flat ground
        if (Math.abs(target - w[k3]) < 0.01 && Math.abs(w[k3 + 1]) < 0.003) {
            w[k3] += (target - w[k3]) * 0.5;
            w[k3 + 1] = 0;
        }
        if (w[k3] > travel || w[k3] < -travel) {
            // Bump stop
            w[k3] = Mth.clamp(w[k3], -travel, travel);
            w[k3 + 1] = 0;
        }
        return contact && gap - w[k3 + 3] > -reach * 0.9;
    }

    /** Number of road wheels a track part rides on. */
    public static int roadWheels(PartDefinition def) {
        return Mth.clamp((int) Math.round(def.size()[2] / ROAD_WHEEL_PITCH), MIN_ROAD_WHEELS, MAX_ROAD_WHEELS);
    }

    /**
     * How far track {@code part}'s road wheels are pushed up into the hull at {@code u} along it (0 = front end,
     * 1 = rear end) at {@code partialTick} (blocks), interpolated between road wheels and easing to 0 at both ends,
     * where the sprocket and idler sit.
     */
    public static float trackOffset(PartRuntime rt, VehicleParts parts, int part, float u, float partialTick) {
        double[] t = rt.trackSuspension;
        int start = 0;
        for (int i = 0; i < part; i++) if (parts.part(i).type().isTrack()) start += roadWheels(parts.part(i));
        int count = roadWheels(parts.part(part));
        if (t == null || (start + count) * 4 > t.length) return 0f;
        double pos = Mth.clamp(u, 0f, 1f) * count - 0.5;
        int a = Mth.floor(pos);
        double f = pos - a;
        double va = a < 0 ? 0 : station(t, start + a, partialTick);
        double vb = a + 1 >= count ? 0 : station(t, start + a + 1, partialTick);
        return (float) (Mth.lerp(f, va, vb) * (1 - HULL_SHARE));
    }

    private static double station(double[] t, int s, float partialTick) {
        return Mth.lerp(partialTick, t[s * 4 + 2], t[s * 4]);
    }

    /** Wheel {@code index}'s position relative to the hull at {@code partialTick} (blocks, + = up into the hull). */
    public static float wheelOffset(PartRuntime rt, int index, float partialTick) {
        double[] w = rt.suspension;
        if (w == null || index * 4 + 3 >= w.length) return 0f;
        return (float) (Mth.lerp(partialTick, w[index * 4 + 2], w[index * 4]) * (1 - HULL_SHARE));
    }
}
