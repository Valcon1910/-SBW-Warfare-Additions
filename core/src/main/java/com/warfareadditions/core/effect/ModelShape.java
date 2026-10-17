package com.warfareadditions.core.effect;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A vehicle's shape for the damage display, read from SBW's own Bedrock model ({@code *.geo.json}): every cube as a
 * box in the hull frame (blocks, +x = vehicle left, +z = forward), split into the hull and the turret (turret and
 * barrel bones, which turn with the turret around the turret bone's pivot). Markers that are not part of the
 * vehicle's body (dog tags, muzzle flares, lasers, water masks) are left out.
 */
public final class ModelShape {
    /**
     * One cube or mesh polygon, as points seen from above in the hull frame (blocks), with the bones it hangs from
     * (its own first) so hidden bones can be left out.
     */
    public record Cube(double[] xs, double[] zs, String[] bones, boolean turret) {
    }

    private final List<Cube> cubes;
    private final double pivotX, pivotZ;
    private final boolean hasTurret;

    private ModelShape(List<Cube> cubes, double pivotX, double pivotZ, boolean hasTurret) {
        this.cubes = cubes;
        this.pivotX = pivotX;
        this.pivotZ = pivotZ;
        this.hasTurret = hasTurret;
    }

    public List<Cube> cubes() {
        return cubes;
    }

    public double pivotX() {
        return pivotX;
    }

    public double pivotZ() {
        return pivotZ;
    }

    public boolean hasTurret() {
        return hasTurret;
    }

    private static boolean skipped(String bone) {
        String b = bone.toLowerCase(Locale.ROOT);
        return b.contains("dogtag") || b.contains("flare") || b.contains("watermask") || b.contains("laser") || b.contains("shell");
    }

    private static final class Bone {
        String name, parent;
        double[] pivot = new double[3], rotation = new double[3];
        JsonArray cubes;
        JsonObject mesh;
    }

    /** Parses a Bedrock geometry file; null if it has no cubes. */
    public static ModelShape parse(JsonElement root) {
        JsonObject geo = root.getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        Map<String, Bone> bones = new HashMap<>();
        List<Bone> order = new ArrayList<>();
        for (JsonElement e : geo.getAsJsonArray("bones")) {
            JsonObject o = e.getAsJsonObject();
            Bone b = new Bone();
            b.name = o.get("name").getAsString();
            b.parent = o.has("parent") ? o.get("parent").getAsString() : null;
            if (o.has("pivot")) b.pivot = vec(o.getAsJsonArray("pivot"));
            if (o.has("rotation")) b.rotation = vec(o.getAsJsonArray("rotation"));
            b.cubes = o.has("cubes") ? o.getAsJsonArray("cubes") : null;
            b.mesh = o.has("poly_mesh") ? o.getAsJsonObject("poly_mesh") : null;
            bones.putIfAbsent(b.name, b);
            order.add(b);
        }
        List<Cube> cubes = new ArrayList<>();
        double pivotX = 0, pivotZ = 0;
        boolean hasTurret = false;
        Bone turretBone = bones.get("turret");
        if (turretBone != null) {
            hasTurret = true;
            pivotX = turretBone.pivot[0] / 16.0;
            pivotZ = -turretBone.pivot[2] / 16.0;
        }
        double[] corner = new double[3];
        for (Bone b : order) {
            if (b.cubes == null && b.mesh == null) continue;
            List<String> chain = new ArrayList<>();
            boolean skip = false, turret = false;
            for (Bone c = b; c != null; c = c.parent == null ? null : bones.get(c.parent)) {
                chain.add(c.name);
                if (skipped(c.name)) skip = true;
                String lower = c.name.toLowerCase(Locale.ROOT);
                if (lower.equals("turret") || lower.equals("barrel")) turret = true;
                if (chain.size() > 64) break;
            }
            if (skip) continue;
            String[] names = chain.toArray(new String[0]);
            if (b.mesh != null) addMesh(b, bones, names, turret, cubes);
            if (b.cubes == null) continue;
            for (JsonElement ce : b.cubes) {
                JsonObject c = ce.getAsJsonObject();
                if (!c.has("origin") || !c.has("size")) continue;
                double[] origin = vec(c.getAsJsonArray("origin")), size = vec(c.getAsJsonArray("size"));
                double inflate = c.has("inflate") ? c.get("inflate").getAsDouble() : 0;
                double[] cubePivot = c.has("pivot") ? vec(c.getAsJsonArray("pivot")) : null;
                double[] cubeRot = c.has("rotation") ? vec(c.getAsJsonArray("rotation")) : null;
                // Centre and the three edge vectors, rotated by the cube and then every bone up the chain
                double[][] pts = {
                        {origin[0] + size[0] / 2, origin[1] + size[1] / 2, origin[2] + size[2] / 2},
                        {1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
                if (cubeRot != null) rotate(pts, cubePivot == null ? b.pivot : cubePivot, cubeRot);
                for (Bone r = b; r != null; r = r.parent == null ? null : bones.get(r.parent)) {
                    if (r.rotation[0] != 0 || r.rotation[1] != 0 || r.rotation[2] != 0) rotate(pts, r.pivot, r.rotation);
                }
                double hx = size[0] / 2 + inflate, hy = size[1] / 2 + inflate, hz = size[2] / 2 + inflate;
                double[] xs = new double[8], zs = new double[8];
                for (int i = 0; i < 8; i++) {
                    double sx = (i & 1) == 0 ? -hx : hx, sy = (i & 2) == 0 ? -hy : hy, sz = (i & 4) == 0 ? -hz : hz;
                    // Model pixels → blocks; the model's z points backwards
                    xs[i] = (pts[0][0] + sx * pts[1][0] + sy * pts[2][0] + sz * pts[3][0]) / 16.0;
                    zs[i] = -(pts[0][2] + sx * pts[1][2] + sy * pts[2][2] + sz * pts[3][2]) / 16.0;
                }
                cubes.add(new Cube(xs, zs, names, turret));
            }
        }
        if (cubes.isEmpty()) return null;
        return new ModelShape(cubes, pivotX, pivotZ, hasTurret);
    }

    /** Every polygon of a bone's mesh (positions in model pixels), turned by the bone chain. */
    private static void addMesh(Bone b, Map<String, Bone> bones, String[] names, boolean turret, List<Cube> out) {
        if (!b.mesh.has("positions") || !b.mesh.has("polys") || !b.mesh.get("polys").isJsonArray()) return;
        JsonArray positions = b.mesh.getAsJsonArray("positions");
        double[][] world = new double[positions.size()][];
        for (int i = 0; i < world.length; i++) {
            double[][] pt = {vec(positions.get(i).getAsJsonArray())};
            for (Bone r = b; r != null; r = r.parent == null ? null : bones.get(r.parent)) {
                if (r.rotation[0] != 0 || r.rotation[1] != 0 || r.rotation[2] != 0) rotate(pt, r.pivot, r.rotation);
            }
            world[i] = pt[0];
        }
        for (JsonElement pe : b.mesh.getAsJsonArray("polys")) {
            JsonArray poly = pe.getAsJsonArray();
            int n = Math.min(poly.size(), PlanView.MAX_POINTS);
            double[] xs = new double[n], zs = new double[n];
            for (int k = 0; k < n; k++) {
                double[] p = world[poly.get(k).getAsJsonArray().get(0).getAsInt()];
                xs[k] = p[0] / 16.0;
                zs[k] = -p[2] / 16.0;
            }
            out.add(new Cube(xs, zs, names, turret));
        }
    }

    /**
     * Bedrock rotation in degrees around a pivot (pixels), as GeckoLib applies it: z, then y, then x, with x and z
     * reversed because Bedrock models are drawn mirrored. pts[0] is a point, pts[1..3] directions.
     */
    private static void rotate(double[][] pts, double[] pivot, double[] deg) {
        double ax = Math.toRadians(-deg[0]), ay = Math.toRadians(deg[1]), az = Math.toRadians(-deg[2]);
        for (int i = 0; i < pts.length; i++) {
            double[] p = pts[i];
            double x = p[0], y = p[1], z = p[2];
            if (i == 0) {
                x -= pivot[0];
                y -= pivot[1];
                z -= pivot[2];
            }
            // Rz · Ry · Rx applied to the vector: x first
            double y1 = y * Math.cos(ax) - z * Math.sin(ax), z1 = y * Math.sin(ax) + z * Math.cos(ax);
            double x2 = x * Math.cos(ay) + z1 * Math.sin(ay), z2 = -x * Math.sin(ay) + z1 * Math.cos(ay);
            double x3 = x2 * Math.cos(az) - y1 * Math.sin(az), y3 = x2 * Math.sin(az) + y1 * Math.cos(az);
            if (i == 0) {
                x3 += pivot[0];
                y3 += pivot[1];
                z2 += pivot[2];
            }
            p[0] = x3;
            p[1] = y3;
            p[2] = z2;
        }
    }

    private static double[] vec(JsonArray a) {
        return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }
}
