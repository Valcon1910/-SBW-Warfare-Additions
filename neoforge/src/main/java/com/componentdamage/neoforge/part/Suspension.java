package com.componentdamage.neoforge.part;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.componentdamage.core.definition.PartDefinition;
import com.componentdamage.core.part.PartState;
import com.componentdamage.core.part.PartType;
import com.componentdamage.core.part.VehicleParts;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

import java.util.HashMap;
import java.util.Map;

/**
 * The hull as a physics body, run every tick on both sides. It has mass, a heave (drop below SBW's own pose), a
 * pitch and a roll with their velocities, and is pulled down by gravity. What holds it up:
 * <ul>
 * <li>every intact wheel and every road wheel of an intact track: a spring and shock absorber pushing up at its
 * contact point (never pulling). A wheel's position relative to the hull is simply how far its spring is
 * compressed. Bigger wheels are softer with more travel, front axles bouncier than rear ones; along a track the end
 * road wheels are stiffer and better damped than the middle ones.</li>
 * <li>the hull's own underside (corners, edges and belly of the BODY box): a very stiff, well-damped contact, so a
 * hull that lost wheels slams onto the ground and rests there.</li>
 * </ul>
 * Destroyed wheels and tracks give no support. Forces and torques are summed about the centre of mass and integrated
 * (semi-implicit Euler, {@link #SUBSTEPS} substeps). There are no tilt limits: the hull leans until something holds
 * it; angles are only kept below {@link #SAFETY_TILT} so it never flips inside blocks.
 * <p>
 * The ground is always probed from the world under SBW's own (unposed) transform, never from the pose this produces,
 * so the pose cannot feed back into its own measurement.
 */
public final class Suspension {
    /** Gravity, blocks/tick². */
    private static final double GRAVITY = 0.08;
    /** Heave stiffness (per tick², per unit mass) of the whole suspension on 0.5-block-radius wheels; scales with 1/radius. */
    private static final double STIFFNESS = 1.0;
    /** Wheel travel up (compression before the bump stop) and down (droop), as a share of the wheel's radius. */
    private static final double TRAVEL = 0.4;
    /** Shock absorber damping ratio of the front axle and the rearmost one (in between: interpolated). */
    private static final double DAMPING_FRONT = 0.35, DAMPING_REAR = 0.6;
    /** Hull underside contact (and wheel bump stops): stiffness and damping per contact point, per unit mass. */
    private static final double HULL_K = 0.6, HULL_C = 0.5;
    /** Integration substeps per tick. */
    private static final int SUBSTEPS = 10;
    /** Numerical safety only: pitch and roll never pass this (radians), heave never this (blocks). */
    private static final double SAFETY_TILT = Math.toRadians(80), SAFETY_DROP = 4;
    /** How far above and below its rest height a contact point looks for the ground. */
    private static final double PROBE_UP = 1.0, PROBE_DOWN = 4.0;

    /** Spacing (blocks) of a track's road wheels, and their count limits. */
    private static final double ROAD_WHEEL_PITCH = 1.1;
    private static final int MIN_ROAD_WHEELS = 4, MAX_ROAD_WHEELS = 8;
    /** Road wheel radius as a share of the track's height. */
    private static final double ROAD_WHEEL_SIZE = 0.3;
    /** How far a road wheel may droop into a dip, as a share of its travel: the track holds it up over gaps. */
    private static final double TRACK_SAG = 0.35;
    /** Road wheel travel up or down from rest, as a share of the track's height. */
    private static final double TRACK_TRAVEL = 0.45;
    /** Spring stiffness factor and damping ratio of the end road wheels (with shock absorbers) and the middle ones. */
    private static final double END_STIFFNESS = 1.35, END_DAMPING = 0.7, MID_STIFFNESS = 0.85, MID_DAMPING = 0.3;

    private static final int WHEEL = 0, ROAD = 1, HULL = 2;

    private Suspension() {
    }

    /** Steps the hull body one tick; fills the wheel springs, the pose (rt.wheel*) and the hull contact. */
    public static void tick(VehicleEntity vehicle, PartRuntime rt) {
        VehicleParts parts = PartManager.peek(vehicle);
        int n = parts == null ? 0 : parts.size();
        if (rt.suspension == null || rt.suspension.length != n * 4) rt.suspension = new double[n * 4];
        double[] w = rt.suspension;
        int[] stations = new int[n];
        int stationCount = 0;
        for (int i = 0; i < n; i++) {
            if (parts.part(i).type().isTrack()) stationCount += stations[i] = roadWheels(parts.part(i));
        }
        if (rt.trackSuspension == null || rt.trackSuspension.length != stationCount * 4) rt.trackSuspension = new double[stationCount * 4];
        double[] t = rt.trackSuspension;
        if (rt.trackContact == null || rt.trackContact.length != stationCount) rt.trackContact = new boolean[stationCount];
        boolean[] touched = rt.trackContact, now = new boolean[stationCount];
        boolean wreck = vehicle.isWreck();

        PartDefinition body = null;
        int lastAxle = 0;
        for (int i = 0; i < n; i++) {
            if (parts.part(i).type() == PartType.BODY) body = parts.part(i);
            if (parts.part(i).type() == PartType.WHEEL) lastAxle = Math.max(lastAxle, parts.part(i).axle());
        }

        // ---- contact points: local position (hull frame), transform, spring constants, state slot
        int cap = n + stationCount + 9;
        double[] lx = new double[cap], ly = new double[cap], lz = new double[cap];
        double[] k = new double[cap], c = new double[cap], load = new double[cap], travel = new double[cap], sag = new double[cap];
        int[] kind = new int[cap], slot = new int[cap];
        String[] frame = new String[cap];
        boolean[] alive = new boolean[cap];
        int m = 0, designed = 0;
        double sumKp = 0, comX = 0, comZ = 0;
        int station = 0;
        for (int i = 0; i < n; i++) {
            PartDefinition def = parts.part(i);
            double[] ctr = def.center();
            if (def.type().isTrack()) {
                boolean dead = parts.state(i) == PartState.DESTROYED || wreck;
                double length = def.size()[2], radius = Math.max(0.15, def.size()[1] * ROAD_WHEEL_SIZE);
                int count = stations[i];
                for (int j = 0; j < count; j++, station++) {
                    boolean end = j == 0 || j == count - 1;
                    boolean bridged = j > 0 && j < count - 1 && touched[station - 1] && touched[station + 1];
                    lx[m] = ctr[0];
                    ly[m] = ctr[1] - def.size()[1] * 0.5;
                    lz[m] = ctr[2] - length / 2 + length * (j + 0.5) / count;
                    travel[m] = def.size()[1] * TRACK_TRAVEL;
                    k[m] = 0.5 / Math.max(radius, travel[m] / TRAVEL) * (end ? END_STIFFNESS : MID_STIFFNESS);
                    c[m] = end ? END_DAMPING : MID_DAMPING;
                    sag[m] = bridged ? TRACK_SAG : 1;
                    kind[m] = ROAD;
                    slot[m] = station;
                    frame[m] = def.transform();
                    alive[m] = !dead;
                    sumKp += k[m];
                    comX += lx[m];
                    comZ += lz[m];
                    designed++;
                    m++;
                }
                continue;
            }
            if (def.type() != PartType.WHEEL) continue;
            double radius = Math.max(0.15, def.size()[1] * 0.5);
            double rearness = lastAxle > 0 ? def.axle() / (double) lastAxle : 0;
            lx[m] = ctr[0];
            ly[m] = ctr[1] - radius;
            lz[m] = ctr[2];
            travel[m] = TRAVEL * radius;
            k[m] = 0.5 / radius;
            c[m] = DAMPING_FRONT + (DAMPING_REAR - DAMPING_FRONT) * rearness;
            sag[m] = 1;
            kind[m] = WHEEL;
            slot[m] = i;
            frame[m] = def.transform();
            alive[m] = parts.state(i) != PartState.DESTROYED && !wreck;
            sumKp += k[m];
            comX += lx[m];
            comZ += lz[m];
            designed++;
            m++;
        }
        // Every designed support shares the weight equally (preload); stiffness keeps the size differences
        double kAll = 0;
        for (int i = 0; i < m; i++) {
            k[i] = designed == 0 ? 0 : STIFFNESS * k[i] / designed;
            kAll += k[i];
            load[i] = GRAVITY / designed;
        }
        double sqrtK = Math.sqrt(Math.max(kAll, 1e-9));
        for (int i = 0; i < m; i++) c[i] = kAll > 0 ? 2 * c[i] * sqrtK * k[i] / kAll : 0;
        // Hull underside: corners, edge midpoints and centre of the body box
        double comY;
        int hullStart = m;
        if (body != null) {
            double[] bc = body.center(), bs = body.size();
            double hx = bs[0] * 0.5, hz = bs[2] * 0.5, bottom = bc[1] - bs[1] * 0.5;
            for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
                lx[m] = bc[0] + a * hx;
                ly[m] = bottom;
                lz[m] = bc[2] + b * hz;
                kind[m] = HULL;
                frame[m] = body.transform();
                alive[m] = true;
                m++;
            }
            comY = bc[1];
            if (designed == 0) {
                comX = bc[0];
                comZ = bc[2];
            } else {
                comX /= designed;
                comZ /= designed;
            }
        } else {
            // No body box: the hubs of the wheels are what touches the ground
            int supports = m;
            for (int i = 0; i < supports && m < cap; i++) {
                lx[m] = lx[i];
                ly[m] = ly[i] + travel[i] / TRAVEL * 0.5;
                lz[m] = lz[i];
                kind[m] = HULL;
                frame[m] = frame[i];
                alive[m] = true;
                m++;
            }
            comX = designed == 0 ? 0 : comX / designed;
            comZ = designed == 0 ? 0 : comZ / designed;
            comY = vehicle.getBbHeight() * 0.4;
        }

        // ---- probe the ground on SBW's own pose (never ours), at the hull's current modelled drop
        double[] rest = new double[m], ground = new double[m];
        boolean[] hasGround = new boolean[m];
        double[] wx = new double[m], wz = new double[m];
        Map<String, Matrix4d> mats = new HashMap<>(4);
        rt.suppressWheelPose = true;
        try {
            for (int i = 0; i < m; i++) {
                Matrix4d mat = mats.get(frame[i]);
                if (mat == null) {
                    mat = vehicle.getTransformFromString(frame[i], 1f);
                    mats.put(frame[i], mat);
                }
                Vector3d p = mat.transformPosition(new Vector3d(lx[i], ly[i], lz[i]));
                wx[i] = p.x;
                wz[i] = p.z;
                rest[i] = p.y + rt.floorLift;
            }
        } finally {
            rt.suppressWheelPose = false;
        }
        for (int i = 0; i < m; i++) {
            if (!alive[i]) continue;
            BlockHitResult hit = vehicle.level().clip(new ClipContext(new Vec3(wx[i], rest[i] + PROBE_UP, wz[i]),
                    new Vec3(wx[i], rest[i] - PROBE_DOWN, wz[i]), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle));
            hasGround[i] = hit.getType() != HitResult.Type.MISS;
            ground[i] = hasGround[i] ? hit.getLocation().y : rest[i] - PROBE_DOWN;
        }

        // ---- learned rest gaps: box positions are approximate, so on level, settled ground each spring slowly
        // learns where its ground sits at rest, and no slightly misplaced box leaves the hull leaning
        double s = rt.wheelSink, p = Math.toRadians(rt.wheelPitch), r = Math.toRadians(rt.wheelRoll);
        boolean settled = vehicle.onGround() && Math.abs(vehicle.getXRot()) < 2f && Math.abs(vehicle.getRoll()) < 2f
                && s < 0.05 && Math.abs(p) < 0.02 && Math.abs(r) < 0.02;
        double[] gap = new double[m];
        for (int i = 0; i < hullStart; i++) {
            if (!alive[i]) continue;
            double[] st = kind[i] == ROAD ? t : w;
            int k4 = slot[i] * 4;
            if (settled && hasGround[i] && Math.abs(ground[i] - rest[i] - st[k4 + 3]) < travel[i]) {
                st[k4 + 3] += (ground[i] - rest[i] - st[k4 + 3]) * 0.1;
            }
            gap[i] = st[k4 + 3];
        }

        // ---- integrate
        double vs = rt.hullVel[0], vp = rt.hullVel[1], vr = rt.hullVel[2];
        double ip = 0.2, ir = 0.2;
        {
            double minX = 0, maxX = 0, minZ = 0, maxZ = 0;
            for (int i = 0; i < m; i++) {
                minX = Math.min(minX, lx[i]);
                maxX = Math.max(maxX, lx[i]);
                minZ = Math.min(minZ, lz[i]);
                maxZ = Math.max(maxZ, lz[i]);
            }
            double h = vehicle.getBbHeight();
            ir = Math.max(ir, ((maxX - minX) * (maxX - minX) + h * h) / 12);
            ip = Math.max(ip, ((maxZ - minZ) * (maxZ - minZ) + h * h) / 12);
        }
        double dt = 1.0 / SUBSTEPS, hullLoad = 0, hullMoment = 0;
        boolean anyContact = false;
        for (int step = 0; step < SUBSTEPS; step++) {
            double sp = Math.sin(p), cp = Math.cos(p), sr = Math.sin(r), cr = Math.cos(r);
            // Gravity at the centre of mass
            double qs = GRAVITY;
            double qp = -GRAVITY * (-(comX * sr + comY * cr) * sp - comZ * cp);
            double qr = -GRAVITY * ((comX * cr - comY * sr) * cp);
            double stepHull = 0, stepMoment = 0;
            for (int i = 0; i < m; i++) {
                if (!alive[i] || !hasGround[i]) continue;
                double y1 = lx[i] * sr + ly[i] * cr;
                double yRot = y1 * cp - lz[i] * sp;
                double jp = -y1 * sp - lz[i] * cp;
                double jr = (lx[i] * cr - ly[i] * sr) * cp;
                double height = rest[i] + yRot - ly[i] - s;
                double rate = -(jp * vp + jr * vr - vs); // compression speed
                double f;
                if (kind[i] == HULL) {
                    double pen = ground[i] - height;
                    if (pen <= 0) continue;
                    f = Math.max(0, HULL_K * pen + HULL_C * rate);
                    stepHull += f;
                    stepMoment += f * lx[i];
                } else {
                    double x = ground[i] - height - gap[i];
                    f = load[i] + k[i] * x;
                    if (f <= 0) continue;
                    f += c[i] * rate;
                    if (x > travel[i]) f += HULL_K * (x - travel[i]) + HULL_C * rate;
                    f = Math.max(0, f);
                }
                qs -= f;
                qp += f * jp;
                qr += f * jr;
            }
            if (stepHull > 0) anyContact = true;
            hullLoad += stepHull / SUBSTEPS;
            hullMoment += stepMoment / SUBSTEPS;
            vs += qs * dt;
            vp += qp / ip * dt;
            vr += qr / ir * dt;
            s += vs * dt;
            p += vp * dt;
            r += vr * dt;
            // SBW's own collision holds the vehicle on the ground: the hull can drop below SBW's pose, never rise
            if (s < 0) {
                s = 0;
                if (vs < 0) vs = 0;
            }
        }
        // Numerical safety only (not a design limit)
        if (!Double.isFinite(s) || !Double.isFinite(p) || !Double.isFinite(r)
                || !Double.isFinite(vs) || !Double.isFinite(vp) || !Double.isFinite(vr)) {
            s = p = r = vs = vp = vr = 0;
        }
        if (Math.abs(p) > SAFETY_TILT) {
            p = Math.copySign(SAFETY_TILT, p);
            vp = 0;
        }
        if (Math.abs(r) > SAFETY_TILT) {
            r = Math.copySign(SAFETY_TILT, r);
            vr = 0;
        }
        if (s > SAFETY_DROP) {
            s = SAFETY_DROP;
            vs = Math.min(vs, 0);
        }
        // At rest: drop the last float noise so an intact vehicle stays exactly level
        if (Math.abs(vs) < 1e-5 && Math.abs(vp) < 1e-6 && Math.abs(vr) < 1e-6) {
            vs = vp = vr = 0;
            if (s < 1e-4) s = 0;
            if (Math.abs(p) < 1e-5) p = 0;
            if (Math.abs(r) < 1e-5) r = 0;
        }
        rt.hullVel[0] = vs;
        rt.hullVel[1] = vp;
        rt.hullVel[2] = vr;

        // ---- wheel positions (= spring travel), grip, and the hull's own contact
        double sp = Math.sin(p), cp = Math.cos(p), sr = Math.sin(r), cr = Math.cos(r);
        int supports = 0, grounded = 0;
        int trackStart = 0;
        for (int i = 0; i < hullStart; i++) {
            double[] st = kind[i] == ROAD ? t : w;
            int k4 = slot[i] * 4;
            st[k4 + 2] = st[k4];
            if (!alive[i]) {
                st[k4] = st[k4 + 1] = st[k4 + 2] = 0;
                if (kind[i] == WHEEL) st[k4 + 3] = 0;
                continue;
            }
            double yRot = (lx[i] * sr + ly[i] * cr) * cp - lz[i] * sp;
            double x = hasGround[i] ? ground[i] - (rest[i] + yRot - ly[i] - s) - gap[i] : -travel[i] * 4;
            boolean contact = x > -travel[i];
            st[k4] = Mth.clamp(x, -travel[i] * sag[i], travel[i]);
            st[k4 + 1] = st[k4] - st[k4 + 2];
            if (kind[i] == ROAD) now[slot[i]] = contact;
            if (kind[i] == WHEEL) {
                supports++;
                if (contact) grounded++;
            }
        }
        // Tracks: a taut track bridges small gaps, so resting on two road wheels all of it grips
        station = 0;
        for (int i = 0; i < n; i++) {
            if (!parts.part(i).type().isTrack()) continue;
            boolean dead = parts.state(i) == PartState.DESTROYED || wreck;
            int touching = 0;
            for (int j = 0; j < stations[i]; j++) if (now[station + j]) touching++;
            if (!dead) {
                supports += stations[i];
                grounded += touching >= 2 ? stations[i] : touching;
            }
            station += stations[i];
        }
        rt.trackContact = now;
        rt.suspensionGrip = supports == 0 ? 1f : grounded / (float) supports;
        rt.hullLoad = (float) hullLoad;
        rt.hullContactX = hullLoad > 0 ? (float) (hullMoment / hullLoad) : 0f;

        // A hull resting on its underside with a lower part hanging over thin air slides off toward it
        rt.slideX = rt.slideZ = 0;
        if (anyContact && hullStart < m) {
            double lowestTouch = Double.MAX_VALUE;
            double[] height = new double[m];
            for (int i = hullStart; i < m; i++) {
                double yRot = (lx[i] * sr + ly[i] * cr) * cp - lz[i] * sp;
                height[i] = rest[i] + yRot - ly[i] - s;
                if (hasGround[i] && ground[i] - height[i] > -0.05) lowestTouch = Math.min(lowestTouch, height[i]);
            }
            double dx = 0, dz = 0;
            for (int i = hullStart; i < m; i++) {
                boolean hanging = !hasGround[i] || ground[i] < height[i] - 0.5;
                if (hanging && height[i] < lowestTouch) {
                    dx += wx[i] - vehicle.getX();
                    dz += wz[i] - vehicle.getZ();
                }
            }
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len > 1e-6) {
                double tilt = Math.min(Math.sqrt(sp * sp + sr * sr), 1);
                rt.slideX = dx / len * GRAVITY * Math.max(tilt, 0.25) * 0.5;
                rt.slideZ = dz / len * GRAVITY * Math.max(tilt, 0.25) * 0.5;
            }
        }

        // ---- the pose
        rt.prevWheelSink = rt.wheelSink;
        rt.prevWheelPitch = rt.wheelPitch;
        rt.prevWheelRoll = rt.wheelRoll;
        rt.prevPoseLift = rt.poseLift;
        rt.prevFloorLift = rt.floorLift;
        rt.wheelSink = (float) s;
        rt.wheelPitch = (float) Math.toDegrees(p);
        rt.wheelRoll = (float) Math.toDegrees(r);
        // Tilting the collision box about its centre would dig its low corners into the ground: the floor of the
        // box rises by that much more (so the entity rests lower) and the pose lifts the hull back by the same.
        double hx = rt.boxHalfX, hz = rt.boxHalfZ;
        double dig = hx * Math.abs(sr) * cp + hz * Math.abs(sp);
        rt.poseLift = (float) dig;
        rt.floorLift = (float) Math.max(0, s + dig);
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
        return (float) Mth.lerp(f, va, vb);
    }

    private static double station(double[] t, int s, float partialTick) {
        return Mth.lerp(partialTick, t[s * 4 + 2], t[s * 4]);
    }

    /** Wheel {@code index}'s position relative to the hull at {@code partialTick} (blocks, + = up into the hull). */
    public static float wheelOffset(PartRuntime rt, int index, float partialTick) {
        double[] w = rt.suspension;
        if (w == null || index * 4 + 3 >= w.length) return 0f;
        return (float) Mth.lerp(partialTick, w[index * 4 + 2], w[index * 4]);
    }
}
