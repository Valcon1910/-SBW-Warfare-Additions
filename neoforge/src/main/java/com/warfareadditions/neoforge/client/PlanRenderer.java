package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.google.gson.JsonParser;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.effect.ModelShape;
import com.warfareadditions.core.effect.PlanRaster;
import com.warfareadditions.core.effect.PlanView;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.WarfareAdditionsNeoForge;
import com.warfareadditions.neoforge.part.PartGeometry;
import com.warfareadditions.neoforge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Draws a vehicle's damage display in thin green lines: the outline of the vehicle's own model seen from above, with
 * the turret and barrel outlined on their own and turning with the turret (vehicles without a readable model: their
 * hitboxes, with every part outlined), damaged parts filled yellow, orange or red, destroyed parts black, burning parts blinking orange. Hull forward up, or the
 * turret direction up in the gunner view. The zoom is fixed per vehicle type ({@link PlanView.Extents}), so nothing
 * jumps or pulses while the vehicle or turret turns. Vehicles without a part definition get their SBW turret, wheel and
 * engine boxes filled by SBW's own health.
 */
public final class PlanRenderer {
    // Client render thread only
    private static final PlanView PLAN = new PlanView();
    private static final PlanRaster RASTER = new PlanRaster();
    private static final Map<EntityType<?>, PlanView.Extents> EXTENTS = new HashMap<>();
    private static final Map<EntityType<?>, Optional<ModelShape>> SHAPES = new HashMap<>();
    private static final Obb BOX = new Obb();
    private static final int MAX_PARTS = 64;
    private static final int[] ORDER = new int[MAX_PARTS];
    private static final float[] AREA = new float[MAX_PARTS];

    private PlanRenderer() {
    }

    /**
     * @param turretUp draw the turret direction as "up" (SBW's gunner view), else the hull's
     * @return false if nothing was drawn
     */
    public static boolean render(GuiGraphics g, VehicleEntity vehicle, int x, int y, int w, int h, boolean turretUp, float partialTick) {
        if (w <= 0 || h <= 0) return false;
        float hullYaw = Mth.lerp(partialTick, vehicle.yRotO, vehicle.getYRot());
        double ox = Mth.lerp(partialTick, vehicle.xOld, vehicle.getX());
        double oz = Mth.lerp(partialTick, vehicle.zOld, vehicle.getZ());
        float viewYaw = hullYaw;
        if (turretUp) {
            Vec3 barrel = vehicle.getBarrelVector(partialTick);
            if (barrel.horizontalDistanceSqr() > 1.0e-6) viewYaw = (float) Math.toDegrees(Math.atan2(-barrel.x, barrel.z));
        }
        PlanView.Extents extents = EXTENTS.computeIfAbsent(vehicle.getType(), t -> new PlanView.Extents());
        VehicleParts parts = PartManager.peek(vehicle);
        if (parts != null) PartManager.updateObbs(vehicle, parts, partialTick);
        ModelShape shape = shape(vehicle);
        // Turret direction in the hull frame, as the angle that turns the model's forward onto it
        double turn = 0;
        if (shape != null && shape.hasTurret()) {
            Vec3 barrel = vehicle.getBarrelVector(partialTick);
            double r = Math.toRadians(hullYaw), c = Math.cos(r), sn = Math.sin(r);
            double bx = barrel.x * c + barrel.z * sn, bz = -barrel.x * sn + barrel.z * c;
            if (bx * bx + bz * bz > 1.0e-6) turn = Math.atan2(bx, bz);
        }
        double turnCos = Math.cos(turn), turnSin = Math.sin(turn);
        growExtents(vehicle, parts, extents, ox, oz, hullYaw);
        if (shape != null) {
            for (ModelShape.Cube cube : shape.cubes()) {
                if (cube.turret()) PLAN.footprintLocal(cube.xs(), cube.zs(), shape.pivotX(), shape.pivotZ(), turnCos, turnSin, extents);
                else PLAN.footprintLocal(cube.xs(), cube.zs(), 0, 0, 1, 0, extents);
            }
        }

        float scale = turretUp ? extents.turnScale(w, h) : extents.hullScale(w, h);
        RASTER.begin(w, h, scale, turretUp ? 0f : extents.centerX(), turretUp ? 0f : extents.centerZ(),
                Math.toRadians(viewYaw - hullYaw));
        boolean blink = vehicle.level().getGameTime() / 8 % 2 == 0;

        // The vehicle's shape: its own model seen from above (turret and barrel outlined on their own), else every box
        // SBW has for it plus ours (guns, rotors, propellers stick out of SBW's)
        List<OBB> obbs = vehicle.getOBBs();
        if (shape != null) {
            RASTER.modelMode();
            for (ModelShape.Cube cube : shape.cubes()) {
                if (hidden(vehicle, cube)) continue;
                if (cube.turret()) {
                    if (PLAN.footprintLocal(cube.xs(), cube.zs(), shape.pivotX(), shape.pivotZ(), turnCos, turnSin, null) > 0) RASTER.addTop(PLAN);
                } else if (PLAN.footprintLocal(cube.xs(), cube.zs(), 0, 0, 1, 0, null) > 0) {
                    RASTER.addHull(PLAN);
                }
            }
        } else if (obbs != null && !obbs.isEmpty()) {
            // SBW's boxes are placed once per tick: frame them with the tick's position and yaw
            PLAN.begin(vehicle.getX(), vehicle.getZ(), vehicle.getYRot());
            for (OBB o : obbs) {
                if (!PartGeometry.isHitbox(o)) continue;
                PartGeometry.toObb(o, BOX);
                if (PLAN.footprint(BOX, null) > 0) RASTER.addHull(PLAN);
            }
        }
        if (parts != null) {
            PLAN.begin(ox, oz, hullYaw);
            int n = 0;
            for (int i = 0; i < parts.size() && n < MAX_PARTS; i++) {
                if (!parts.enabled(i) || PLAN.footprint(parts.obb(i), null) == 0) continue;
                if (shape == null) RASTER.addHull(PLAN);
                // The body is the whole hull: its outline is the vehicle's
                if (parts.part(i).type() == PartType.BODY) continue;
                ORDER[n] = i;
                AREA[n] = area();
                n++;
            }
            // Large parts first, so smaller ones on top of them (a turret ring on its gun box) stay visible
            sortByAreaDescending(n);
            for (int k = 0; k < n; k++) {
                int i = ORDER[k];
                PLAN.footprint(parts.obb(i), null);
                RASTER.addPart(PLAN, PlanRaster.fill(parts.fraction(i), parts.state(i), parts.burning(i), blink));
            }
        } else if (obbs != null) {
            PLAN.begin(vehicle.getX(), vehicle.getZ(), vehicle.getYRot());
            WAConfig cfg = WAConfig.get();
            for (OBB o : obbs) {
                float f = builtinFraction(vehicle, o.part.name());
                if (Float.isNaN(f)) continue;
                PartGeometry.toObb(o, BOX);
                if (PLAN.footprint(BOX, null) == 0) continue;
                RASTER.addPart(PLAN, PlanRaster.fill(f, PartState.of(f, cfg.damagedThreshold(), cfg.criticalThreshold()), false, blink));
            }
        }
        if (extents.isEmpty()) return false;
        RASTER.compose();
        draw(g, x, y);
        return true;
    }

    /** Parts of the model removed because their part is destroyed (tracks) are left out here too. */
    private static boolean hidden(VehicleEntity vehicle, ModelShape.Cube cube) {
        if (!BoneHider.any(vehicle)) return false;
        for (String bone : cube.bones()) {
            if (BoneHider.isHidden(vehicle, bone)) return true;
        }
        return false;
    }

    /**
     * The vehicle type's model shape, loaded once from SBW's own model file (0.8.9.2 Bedrock model, else 0.8.9-final's
     * GeckoLib one). Null when there is none or it can't be read: the display then traces the hitboxes.
     */
    private static ModelShape shape(VehicleEntity vehicle) {
        return SHAPES.computeIfAbsent(vehicle.getType(), type -> {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            for (String path : new String[]{"models/bedrock/vehicle/", "geo/"}) {
                ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path + id.getPath() + ".geo.json");
                var resource = Minecraft.getInstance().getResourceManager().getResource(file);
                if (resource.isEmpty()) continue;
                try (Reader reader = resource.get().openAsReader()) {
                    return Optional.ofNullable(ModelShape.parse(JsonParser.parseReader(reader)));
                } catch (IOException | RuntimeException e) {
                    WarfareAdditionsNeoForge.LOGGER.warn("[{}] Cannot read {} for the damage display ({})", WAConstants.MOD_NAME, file, e.toString());
                }
            }
            return Optional.<ModelShape>empty();
        }).orElse(null);
    }

    /** Forgets loaded shapes (resource reload). */
    public static void clearShapes() {
        SHAPES.clear();
    }

    /** The composed image as horizontal runs of one colour. */
    private static void draw(GuiGraphics g, int x, int y) {
        int w = RASTER.width(), h = RASTER.height();
        for (int py = 0; py < h; py++) {
            int px = 0;
            while (px < w) {
                int color = RASTER.color(px, py);
                int end = px + 1;
                while (end < w && RASTER.color(end, py) == color) end++;
                if (color != 0) g.fill(x + px, y + py, x + end, y + py + 1, color);
                px = end;
            }
        }
    }

    /** Area of the current footprint (shoelace). */
    private static float area() {
        float a = 0;
        int n = PLAN.count();
        for (int k = 0; k < n; k++) {
            int m = (k + 1) % n;
            a += PLAN.x(k) * PLAN.z(m) - PLAN.x(m) * PLAN.z(k);
        }
        return Math.abs(a) / 2f;
    }

    private static void sortByAreaDescending(int n) {
        for (int i = 1; i < n; i++) {
            int index = ORDER[i];
            float area = AREA[i];
            int j = i - 1;
            while (j >= 0 && AREA[j] < area) {
                ORDER[j + 1] = ORDER[j];
                AREA[j + 1] = AREA[j];
                j--;
            }
            ORDER[j + 1] = index;
            AREA[j + 1] = area;
        }
    }

    /**
     * Grows the vehicle type's extents with every box it has now (hull frame). SBW's boxes give the hull shape, ours
     * add guns, rotors and propellers; a vehicle with neither falls back to its bounding box width.
     */
    private static void growExtents(VehicleEntity vehicle, VehicleParts parts, PlanView.Extents extents, double ox, double oz, float hullYaw) {
        List<OBB> obbs = vehicle.getOBBs();
        if (obbs != null && !obbs.isEmpty()) {
            PLAN.begin(vehicle.getX(), vehicle.getZ(), vehicle.getYRot());
            for (OBB o : obbs) {
                if (!PartGeometry.isHitbox(o)) continue;
                PartGeometry.toObb(o, BOX);
                PLAN.footprint(BOX, extents);
            }
        }
        if (parts != null) {
            PLAN.begin(ox, oz, hullYaw);
            for (int i = 0; i < parts.size(); i++) {
                if (parts.enabled(i)) PLAN.footprint(parts.obb(i), extents);
            }
        }
        if (extents.isEmpty()) {
            float half = vehicle.getBbWidth() / 2f;
            extents.include(-half, -half);
            extents.include(half, half);
        }
    }

    /** Health fraction of one of SBW's built-in part slots by OBB part tag, NaN for boxes without one (the hull). */
    private static float builtinFraction(VehicleEntity v, String tag) {
        return switch (tag) {
            case "TURRET" -> v.getTurretHealth() / Math.max(1f, v.getTurretMaxHealth());
            case "WHEEL_LEFT" -> v.getLeftWheelHealth() / Math.max(1f, v.getWheelMaxHealth());
            case "WHEEL_RIGHT" -> v.getRightWheelHealth() / Math.max(1f, v.getWheelMaxHealth());
            case "MAIN_ENGINE" -> v.getMainEngineHealth() / Math.max(1f, v.getEngineMaxHealth());
            case "SUB_ENGINE" -> v.getSubEngineHealth() / Math.max(1f, v.getEngineMaxHealth());
            default -> Float.NaN;
        };
    }
}
