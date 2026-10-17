package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.PlanView;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.WarfareAdditionsNeoForge;
import com.warfareadditions.neoforge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a vehicle's damage display: the vehicle's own model rendered from straight above by SBW's renderer (so it
 * matches the vehicle exactly, destroyed tracks hidden included), hull forward up, with every damaged part tinted on
 * top in its footprint (yellow, orange, red, dark when destroyed, blinking orange while burning). The zoom is fixed
 * per vehicle type ({@link PlanView.Extents}), so nothing jumps or pulses while the vehicle or turret turns.
 * Vehicles without a part definition get their SBW turret, wheel and engine boxes tinted by SBW's own health.
 */
public final class PlanRenderer {
    // Client render thread only
    private static final PlanView PLAN = new PlanView();
    private static final Map<EntityType<?>, PlanView.Extents> EXTENTS = new HashMap<>();
    private static final Obb BOX = new Obb();
    private static final Vector3d AXIS = new Vector3d();
    /** SBW 0.8.9.2+: tells its renderer the next draw is in a GUI, so it draws the full model instead of a distance LOD. */
    private static final MethodHandle MARK_GUI = findMarkGui();
    private static boolean broken;

    private PlanRenderer() {
    }

    /**
     * @param turretUp draw the turret direction as "up" (SBW's gunner view), else the hull's
     * @return false if nothing was drawn
     */
    public static boolean render(GuiGraphics g, VehicleEntity vehicle, int x, int y, int w, int h, boolean turretUp, float partialTick) {
        if (broken || w <= 0 || h <= 0) return false;
        // The yaw and position SBW's renderer is given in the world, so the model here matches the one outside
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
        growExtents(vehicle, parts, extents, ox, oz, hullYaw);

        float scale = turretUp ? extents.turnScale(w, h) : extents.hullScale(w, h);
        float cx = turretUp ? 0f : extents.centerX(), cz = turretUp ? 0f : extents.centerZ();

        PoseStack pose = g.pose();
        // The model gets a depth buffer of its own: what the HUD drew before stays as it is on screen
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        g.enableScissor(x, y, x + w, y + h);
        pose.pushPose();
        // Straight down onto the ground plane: hull frame +z (forward) up the screen, +x (left) to the left, up toward
        // us. The whole model stays below this layer's depth: above it is outside the GUI's depth range
        pose.translate(x + w / 2f, y + h / 2f, -scale * extents.radius - 1f);
        pose.scale(-scale, -scale, -scale);
        pose.mulPose(Axis.XP.rotationDegrees(-90f));
        pose.translate(-cx, 0f, -cz);
        try {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(viewYaw));
            drawModel(g, vehicle, hullYaw, partialTick);
            pose.popPose();
            pose.mulPose(Axis.YP.rotationDegrees(viewYaw - hullYaw));
            drawTints(g, vehicle, parts, ox, oz, hullYaw);
        } catch (RuntimeException | LinkageError e) {
            // Never take the HUD down with us: fall back to no display for the rest of the session
            broken = true;
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] Cannot draw the vehicle model in the damage display ({}); it is turned off",
                    WAConstants.MOD_NAME, e.toString());
        } finally {
            pose.popPose();
            g.disableScissor();
            // Our depth values must not hide HUD elements drawn after us
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
        return !broken;
    }

    /** The vehicle through SBW's own renderer, exactly like the inventory draws the player. */
    @SuppressWarnings("deprecation") // runAsFancy: still what vanilla's inventory uses, keeps Fabulous graphics from breaking the model
    private static void drawModel(GuiGraphics g, VehicleEntity vehicle, float hullYaw, float partialTick) {
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        boolean hitboxes = dispatcher.shouldRenderHitBoxes();
        Lighting.setupForEntityInInventory();
        dispatcher.setRenderShadow(false);
        dispatcher.setRenderHitBoxes(false);
        try {
            if (MARK_GUI != null) {
                try {
                    MARK_GUI.invokeExact();
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            }
            RenderSystem.runAsFancy(() -> dispatcher.render(vehicle, 0.0, 0.0, 0.0, hullYaw, partialTick, g.pose(), g.bufferSource(),
                    LightTexture.FULL_BRIGHT));
            g.flush();
        } finally {
            dispatcher.setRenderHitBoxes(hitboxes);
            dispatcher.setRenderShadow(true);
            Lighting.setupFor3DItems();
        }
    }

    private static MethodHandle findMarkGui() {
        try {
            Class<?> helper = Class.forName("com.atsuishio.superbwarfare.tools.RenderDistanceHelper", false, PlanRenderer.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(helper, "markGuiRenderTimestamp", MethodType.methodType(void.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            return null; // 0.8.9-final: no distance LOD
        }
    }

    /** Damaged parts, drawn over the model in the hull frame. */
    private static void drawTints(GuiGraphics g, VehicleEntity vehicle, VehicleParts parts, double ox, double oz, float hullYaw) {
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.guiOverlay());
        Matrix4f mat = g.pose().last().pose();
        boolean blink = vehicle.level().getGameTime() / 8 % 2 == 0;
        if (parts != null) {
            PLAN.begin(ox, oz, hullYaw);
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.enabled(i)) continue;
                PartDefinition def = parts.part(i);
                // The body is the whole hull: tinting it would hide the model
                if (def.type() == PartType.BODY) continue;
                int color = PlanView.tint(parts.fraction(i), parts.state(i), parts.burning(i), blink);
                if (color != 0 && PLAN.footprint(parts.obb(i), null) > 0) fill(vc, mat, color);
            }
        } else {
            // SBW's boxes are placed once per tick: frame them with the tick's position and yaw
            List<OBB> obbs = vehicle.getOBBs();
            if (obbs != null) {
                PLAN.begin(vehicle.getX(), vehicle.getZ(), vehicle.getYRot());
                WAConfig cfg = WAConfig.get();
                for (OBB o : obbs) {
                    float f = builtinFraction(vehicle, o.part.name());
                    if (Float.isNaN(f)) continue;
                    PartState state = PartState.of(f, cfg.damagedThreshold(), cfg.criticalThreshold());
                    int color = PlanView.tint(f, state, false, blink);
                    toObb(o, BOX);
                    if (color != 0 && PLAN.footprint(BOX, null) > 0) fill(vc, mat, color);
                }
            }
        }
        g.flush();
    }

    /** The current footprint as a filled polygon, both windings so face culling keeps exactly one. */
    private static void fill(VertexConsumer vc, Matrix4f mat, int argb) {
        int n = PLAN.count();
        for (int i = 1; i + 1 < n; i++) {
            vertex(vc, mat, 0, argb);
            vertex(vc, mat, i, argb);
            vertex(vc, mat, i + 1, argb);
            vertex(vc, mat, i + 1, argb);
            vertex(vc, mat, 0, argb);
            vertex(vc, mat, i + 1, argb);
            vertex(vc, mat, i + 1, argb);
            vertex(vc, mat, i, argb);
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, int i, int argb) {
        vc.addVertex(mat, PLAN.x(i), 0f, PLAN.z(i)).setColor(argb);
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
                toObb(o, BOX);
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

    /** SBW world-space OBB (half extents + rotation) into our box; render-thread scratch, separate from the server's. */
    private static void toObb(OBB o, Obb out) {
        Vector3d c = o.center;
        Vector3d e = o.extents();
        Quaterniond q = o.rotation();
        out.cx = c.x;
        out.cy = c.y;
        out.cz = c.z;
        out.hx = e.x;
        out.hy = e.y;
        out.hz = e.z;
        for (int k = 0; k < 3; k++) {
            AXIS.set(k == 0 ? 1 : 0, k == 1 ? 1 : 0, k == 2 ? 1 : 0);
            q.transform(AXIS);
            out.ax[k * 3] = AXIS.x;
            out.ax[k * 3 + 1] = AXIS.y;
            out.ax[k * 3 + 2] = AXIS.z;
        }
    }
}
