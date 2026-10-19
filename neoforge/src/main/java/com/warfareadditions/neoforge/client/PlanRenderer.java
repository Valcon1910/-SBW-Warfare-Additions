package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.warfareadditions.core.WAConstants;
import com.warfareadditions.core.config.WAConfig;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.effect.PlanView;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.WarfareAdditionsNeoForge;
import com.warfareadditions.neoforge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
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
 * top in its footprint (yellow, orange, red, crossed out in red when destroyed, blinking orange while burning). The zoom is fixed
 * per vehicle type ({@link PlanView.Extents}), so nothing jumps or pulses while the vehicle or turret turns.
 * Vehicles without a part definition get their SBW turret, wheel and engine boxes tinted by SBW's own health.
 */
public final class PlanRenderer {
    /** Border of a damaged part, in screen pixels. */
    private static final float BORDER_PX = 1.5f;
    /** Height of the tints in the hull frame: under the whole model, see {@link #draw}. */
    private static final float TINT_Y = -4f;
    // Client render thread only
    private static final PlanView PLAN = new PlanView();
    private static final Map<EntityType<?>, PlanView.Extents> EXTENTS = new HashMap<>();
    private static final Obb BOX = new Obb();
    private static final Vector3d AXIS = new Vector3d();
    /** SBW 0.8.9.2+: tells its renderer the next draw is in a GUI, so it draws the full model instead of a distance LOD. */
    private static final MethodHandle MARK_GUI = findMarkGui();
    private static boolean broken;
    /** Colour the removed parts are drawn with: a strong red, like the destroyed tint's frame. */
    private static final float REMOVED_R = 1f, REMOVED_G = 0.2f, REMOVED_B = 0.2f;
    /** How far (blocks) the removed parts' pass is sunk below the model, see {@link #render}. */
    private static final float REMOVED_SINK = 0.05f;
    /** Warning marks over essential parts, in GUI coordinates: x, y, 1 if destroyed else 0 (see {@link #marks}). */
    private static final it.unimi.dsi.fastutil.floats.FloatArrayList MARKS = new it.unimi.dsi.fastutil.floats.FloatArrayList();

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
        MARKS.clear();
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
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(viewYaw - hullYaw));
            drawTints(g, vehicle, parts, ox, oz, hullYaw, BORDER_PX / scale);
            pose.popPose();
            if (anyRemoved(parts)) {
                // Removed parts (a destroyed gun or rotor that came off): the whole model again, in red, only where it
                // is nearer than what is already drawn, so exactly the removed parts' own pixels turn red, in front.
                // Sunk a little, so the rest of the model fails the depth test against itself
                pose.pushPose();
                pose.translate(0f, -REMOVED_SINK, 0f);
                pose.mulPose(Axis.YP.rotationDegrees(viewYaw));
                BoneHider.showAll = true;
                RenderSystem.setShaderColor(REMOVED_R, REMOVED_G, REMOVED_B, 1f);
                try {
                    drawModel(g, vehicle, hullYaw, partialTick);
                } finally {
                    RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                    BoneHider.showAll = false;
                }
                pose.popPose();
            }
        } catch (RuntimeException | LinkageError e) {
            // Never take the HUD down with us: fall back to no display for the rest of the session
            broken = true;
            WarfareAdditionsNeoForge.LOGGER.warn("[{}] Cannot draw the vehicle model in the damage display ({}); it is turned off",
                    WAConstants.MOD_NAME, e.toString());
        } finally {
            pose.popPose();
            // Our depth values must not hide HUD elements drawn after us
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            if (!broken) marks(g);
            g.disableScissor();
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

    /**
     * Damaged parts, drawn on the model in the hull frame: each part's box seen from above, filled with its colour and
     * framed by a solid border of the same colour, cut to the model's own pixels so it fits the vehicle.
     */
    private static void drawTints(GuiGraphics g, VehicleEntity vehicle, VehicleParts parts, double ox, double oz, float hullYaw,
                                  float border) {
        g.flush();
        tints(g, vehicle, parts, ox, oz, hullYaw, border, false);
    }

    private static boolean anyRemoved(VehicleParts parts) {
        if (parts == null) return false;
        for (int i = 0; i < parts.size(); i++) {
            if (parts.enabled(i) && removed(parts.part(i), parts.state(i))) return true;
        }
        return false;
    }

    /** A destroyed part whose model bones are hidden, except tracks and wheels, which just vanish. */
    private static boolean removed(PartDefinition def, PartState state) {
        return state == PartState.DESTROYED && !def.hideBones().isEmpty() && !def.type().isLocomotion();
    }

    /**
     * One pass of the tints. {@code removed}: only the {@link #removed} parts, cut to the pixels of the whole model drawn
     * just before (see {@link #render}). Otherwise every other tinted part.
     */
    private static void tints(GuiGraphics g, VehicleEntity vehicle, VehicleParts parts, double ox, double oz, float hullYaw,
                              float border, boolean removed) {
        BufferBuilder vc = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f mat = g.pose().last().pose();
        boolean blink = vehicle.level().getGameTime() / 8 % 2 == 0;
        if (parts != null) {
            PLAN.begin(ox, oz, hullYaw);
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.enabled(i)) continue;
                PartDefinition def = parts.part(i);
                // The body is the whole hull: tinting it would hide the model
                if (def.type() == PartType.BODY) continue;
                if (removed(def, parts.state(i)) != removed) continue;
                int color = PlanView.tint(parts.fraction(i), parts.state(i), parts.burning(i), blink);
                if (color != 0 && PLAN.footprint(parts.obb(i), null) > 0) {
                    part(vc, mat, color, border);
                    PartState state = parts.state(i);
                    if (def.essential() && (state == PartState.CRITICAL || state == PartState.DESTROYED)) {
                        mark(mat, state == PartState.DESTROYED);
                    }
                }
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
                    if (color != 0 && PLAN.footprint(BOX, null) > 0) part(vc, mat, color, border);
                }
            }
        }
        MeshData mesh = vc.build();
        if (mesh != null) draw(mesh, removed);
    }

    /**
     * Uploads the tints. They lie under the model, so "farther than what is drawn" passes exactly on its pixels.
     */
    private static void draw(MeshData mesh, boolean removed) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.depthFunc(GL11.GL_GREATER);
        try {
            BufferUploader.drawWithShader(mesh);
        } finally {
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    /** Remembers a warning mark at the centre of the current footprint, on screen. */
    private static void mark(Matrix4f mat, boolean destroyed) {
        int n = PLAN.count();
        float cx = 0, cz = 0;
        for (int i = 0; i < n; i++) {
            cx += PLAN.x(i);
            cz += PLAN.z(i);
        }
        org.joml.Vector3f p = mat.transformPosition(cx / n, TINT_Y, cz / n, new org.joml.Vector3f());
        MARKS.add(p.x);
        MARKS.add(p.y);
        MARKS.add(destroyed ? 1f : 0f);
    }

    /**
     * Red "!" over every essential part that is about to break (pulsing) or broken (solid), on top of the display.
     */
    private static void marks(GuiGraphics g) {
        if (MARKS.isEmpty()) return;
        net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
        float t = (System.currentTimeMillis() % 1000L) / 1000f;
        int pulse = 0x40 + (int) (0xBF * (0.5f + 0.5f * Mth.sin(t * Mth.TWO_PI)));
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 200f);
        for (int i = 0; i + 2 < MARKS.size(); i += 3) {
            int alpha = MARKS.getFloat(i + 2) > 0f ? 0xFF : pulse;
            int color = (alpha << 24) | (HudColors.RED & 0xFFFFFF);
            int mx = Math.round(MARKS.getFloat(i)), my = Math.round(MARKS.getFloat(i + 1));
            g.drawString(font, "!", mx - font.width("!") / 2, my - font.lineHeight / 2, color, true);
        }
        g.pose().popPose();
    }

    /** The current footprint: filled with {@code argb}, framed by a solid border {@code width} wide inside it. */
    private static void part(VertexConsumer vc, Matrix4f mat, int argb, float width) {
        int n = PLAN.count();
        float cx = 0, cz = 0;
        for (int i = 0; i < n; i++) {
            cx += PLAN.x(i);
            cz += PLAN.z(i);
        }
        cx /= n;
        cz /= n;
        for (int i = 1; i + 1 < n; i++) {
            tri(vc, mat, PLAN.x(0), PLAN.z(0), PLAN.x(i), PLAN.z(i), PLAN.x(i + 1), PLAN.z(i + 1), argb);
        }
        int edge = PlanView.edge(argb);
        if (PlanView.isDestroyed(argb)) {
            // Cross it out: a strip from each corner through the centre to the opposite side
            for (int i = 0; i < n; i++) {
                float ax = PLAN.x(i), az = PLAN.z(i);
                float bx = 2 * cx - ax, bz = 2 * cz - az;
                float len = (float) Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
                if (len < 1.0e-6f) continue;
                float dx = -(bz - az) / len * width * 0.5f, dz = (bx - ax) / len * width * 0.5f;
                tri(vc, mat, ax - dx, az - dz, bx - dx, bz - dz, bx + dx, bz + dz, edge);
                tri(vc, mat, ax - dx, az - dz, bx + dx, bz + dz, ax + dx, az + dz, edge);
            }
        }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = PLAN.x(i), az = PLAN.z(i), bx = PLAN.x(j), bz = PLAN.z(j);
            float len = (float) Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
            if (len < 1.0e-6f) continue;
            // Inward normal of this edge
            float nx = -(bz - az) / len, nz = (bx - ax) / len;
            if (nx * (cx - ax) + nz * (cz - az) < 0) {
                nx = -nx;
                nz = -nz;
            }
            float dx = nx * width, dz = nz * width;
            tri(vc, mat, ax, az, bx, bz, bx + dx, bz + dz, edge);
            tri(vc, mat, ax, az, bx + dx, bz + dz, ax + dx, az + dz, edge);
        }
    }

    /** One triangle, both windings so face culling keeps exactly one. */
    private static void tri(VertexConsumer vc, Matrix4f mat, float x0, float z0, float x1, float z1, float x2, float z2, int argb) {
        vertex(vc, mat, x0, z0, argb);
        vertex(vc, mat, x1, z1, argb);
        vertex(vc, mat, x2, z2, argb);
        vertex(vc, mat, x2, z2, argb);
        vertex(vc, mat, x1, z1, argb);
        vertex(vc, mat, x0, z0, argb);
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, float x, float z, int argb) {
        vc.addVertex(mat, x, TINT_Y, z).setColor(argb);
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
