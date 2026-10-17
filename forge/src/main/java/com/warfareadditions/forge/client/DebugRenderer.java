package com.warfareadditions.forge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.warfareadditions.core.config.WAClientConfig;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.forge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draws every part OBB in the world, coloured by state. Toggled by keybind or the client config. */
public final class DebugRenderer {
    /** Edges of the box as corner index pairs (corner index = 4*sx + 2*sy + sz). */
    private static final int[] EDGES = {0, 1, 2, 3, 4, 5, 6, 7, 0, 2, 1, 3, 4, 6, 5, 7, 0, 4, 1, 5, 2, 6, 3, 7};
    private static final double[] CORNERS = new double[24];

    static boolean toggled;

    private DebugRenderer() {
    }

    public static boolean enabled() {
        return toggled || WAClientConfig.get().debugRender();
    }

    public static void render(PoseStack poseStack, float partialTick) {
        if (!enabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();
        Matrix4f matrix = pose.pose();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof VehicleEntity vehicle) || vehicle.distanceToSqr(cam) > 128 * 128) continue;
            VehicleParts parts = PartManager.peek(vehicle);
            if (parts == null) continue;
            // Use the render partial tick so boxes stay glued to the interpolated model
            PartManager.updateObbs(vehicle, parts, partialTick);
            for (int i = 0; i < parts.size(); i++) {
                if (!parts.enabled(i)) continue;
                PartState state = parts.state(i);
                int argb = state == PartState.DESTROYED ? 0xFF000000 : HudColors.forFraction(parts.fraction(i), state);
                float r = ((argb >> 16) & 0xFF) / 255f, g = ((argb >> 8) & 0xFF) / 255f, b = (argb & 0xFF) / 255f;
                parts.obb(i).corners(CORNERS);
                for (int e = 0; e < EDGES.length; e += 2) {
                    int a = EDGES[e] * 3, c = EDGES[e + 1] * 3;
                    float x1 = (float) (CORNERS[a] - cam.x), y1 = (float) (CORNERS[a + 1] - cam.y), z1 = (float) (CORNERS[a + 2] - cam.z);
                    float x2 = (float) (CORNERS[c] - cam.x), y2 = (float) (CORNERS[c + 1] - cam.y), z2 = (float) (CORNERS[c + 2] - cam.z);
                    float nx = x2 - x1, ny = y2 - y1, nz = z2 - z1;
                    float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (len < 1.0e-6f) continue;
                    nx /= len;
                    ny /= len;
                    nz /= len;
                    lines.vertex(matrix, x1, y1, z1).color(r, g, b, 1f).normal(pose.normal(), nx, ny, nz).endVertex();
                    lines.vertex(matrix, x2, y2, z2).color(r, g, b, 1f).normal(pose.normal(), nx, ny, nz).endVertex();
                }
            }
            // Box placement for logic uses partial tick 1; force a recompute next tick
            parts.invalidateObbs();
        }
        buffers.endBatch(RenderType.lines());
    }
}
