package com.warfareadditions.neoforge.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import com.warfareadditions.core.damage.DamageModel;
import com.warfareadditions.core.effect.HudColors;
import com.warfareadditions.core.effect.PlanView;
import com.warfareadditions.core.math.Obb;
import com.warfareadditions.core.definition.PartDefinition;
import com.warfareadditions.core.part.Attachment;
import com.warfareadditions.core.part.BuiltinPartMirror;
import com.warfareadditions.core.part.PartState;
import com.warfareadditions.core.part.PartType;
import com.warfareadditions.core.part.VehicleParts;
import com.warfareadditions.neoforge.part.PartManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

/**
 * Draws a vehicle's damage display: a top-down plan built from its real geometry (SBW's own hull boxes for the outline,
 * our part boxes on top), each piece coloured like SBW's HUD (its HUD colour fading to red). Works for every vehicle,
 * including ones without a part definition (then SBW's five built-in part healths colour SBW's boxes).
 */
public final class PlanRenderer {
    private static final int ALPHA_BODY = 0x66;
    private static final int ALPHA_PART = 0xD8;
    private static final int OUTLINE_PART = 0xC0000000;

    // Client render thread only
    private static final PlanView PLAN = new PlanView();
    private static final Obb BOX = new Obb();
    private static final Vector3d AXIS = new Vector3d();
    private static final boolean[] OUTLINED = new boolean[PlanView.MAX_POLYS];

    private PlanRenderer() {
    }

    /**
     * @param turretUp draw the turret direction as "up" (SBW's gunner view), else the hull's
     * @return false if the vehicle has no geometry to draw
     */
    public static boolean render(GuiGraphics g, VehicleEntity vehicle, float x, float y, float w, float h, boolean turretUp) {
        double yaw = vehicle.getYRot();
        if (turretUp) {
            Vec3 barrel = vehicle.getBarrelVector(1f);
            if (barrel.horizontalDistanceSqr() > 1.0e-6) yaw = Math.toDegrees(Math.atan2(-barrel.x, barrel.z));
        }
        PLAN.begin(vehicle.getX(), vehicle.getZ(), yaw);
        int hud = vehicle.getHudColor() & 0xFFFFFF;
        int outlineBody = 0xFF000000 | hud;
        VehicleParts parts = PartManager.peek(vehicle);
        int body = parts == null ? -1 : DamageModel.bodyIndex(parts);
        float bodyFraction = body >= 0 ? parts.fraction(body) : vehicle.getHealth() / Math.max(1f, vehicle.getMaxHealth());

        // Shape: SBW's own boxes follow the model closely (hull, turret, tracks/wheels, engines). Their colour comes from
        // SBW's five built-in healths, which mirror our parts (BuiltinPartMirror), or SBW's own system without a definition
        int slotsDrawn = 0;
        List<OBB> obbs = vehicle.getOBBs();
        if (obbs != null) {
            for (OBB o : obbs) {
                String tag = o.part.name();
                boolean isBody = "BODY".equals(tag);
                float f = isBody ? bodyFraction : builtinFraction(vehicle, tag, bodyFraction);
                slotsDrawn |= 1 << slotOfTag(tag);
                toObb(o, BOX);
                OUTLINED[PLAN.size()] = isBody;
                PLAN.addBox(BOX, PlanView.damageColor(hud, f, f <= 0f, isBody ? ALPHA_BODY : ALPHA_PART));
            }
        }

        if (parts != null) {
            PartManager.updateObbs(vehicle, parts, 1f);
            if ((slotsDrawn & 1) == 0 && body >= 0) {
                OUTLINED[PLAN.size()] = true;
                PLAN.addBox(parts.obb(body), PlanView.damageColor(hud, bodyFraction, bodyFraction <= 0f, ALPHA_BODY));
            }
            boolean blink = Minecraft.getInstance().level != null && (Minecraft.getInstance().level.getGameTime() / 8) % 2 == 0;
            // Our parts SBW has no box for (guns, rotors, propellers, ...): hull first, then turret, then gun on top
            for (Attachment layer : Attachment.values()) {
                for (int i = 0; i < parts.size(); i++) {
                    if (!parts.enabled(i)) continue;
                    PartDefinition def = parts.part(i);
                    if (def.type() == PartType.BODY || def.attachment() != layer) continue;
                    int slot = BuiltinPartMirror.slotOf(def.type(), def.effectiveSide());
                    if (slot >= 0 && (slotsDrawn & (1 << (slot + 1))) != 0 && !parts.burning(i)) continue;
                    PartState state = parts.state(i);
                    int color = parts.burning(i) && blink
                            ? (ALPHA_PART << 24) | (HudColors.ORANGE & 0xFFFFFF)
                            : PlanView.damageColor(hud, parts.fraction(i), state == PartState.DESTROYED, ALPHA_PART);
                    OUTLINED[PLAN.size()] = false;
                    PLAN.addBox(parts.obb(i), color);
                }
            }
        }
        if (PLAN.size() == 0) return false;
        PLAN.fit(x, y, w, h);
        draw(g, outlineBody);
        return true;
    }

    /** Bit index of an SBW OBB tag: 0 = body/other, 1 + BuiltinPartMirror slot for the five built-in parts. */
    private static int slotOfTag(String tag) {
        return switch (tag) {
            case "TURRET" -> 1 + BuiltinPartMirror.TURRET;
            case "WHEEL_LEFT" -> 1 + BuiltinPartMirror.LEFT_WHEEL;
            case "WHEEL_RIGHT" -> 1 + BuiltinPartMirror.RIGHT_WHEEL;
            case "MAIN_ENGINE" -> 1 + BuiltinPartMirror.MAIN_ENGINE;
            case "SUB_ENGINE" -> 1 + BuiltinPartMirror.SUB_ENGINE;
            default -> 0;
        };
    }

    /** Health fraction of one of SBW's built-in part slots, by OBB part tag. */
    private static float builtinFraction(VehicleEntity v, String tag, float fallback) {
        return switch (tag) {
            case "TURRET" -> v.getTurretHealth() / Math.max(1f, v.getTurretMaxHealth());
            case "WHEEL_LEFT" -> v.getLeftWheelHealth() / Math.max(1f, v.getWheelMaxHealth());
            case "WHEEL_RIGHT" -> v.getRightWheelHealth() / Math.max(1f, v.getWheelMaxHealth());
            case "MAIN_ENGINE" -> v.getMainEngineHealth() / Math.max(1f, v.getEngineMaxHealth());
            case "SUB_ENGINE" -> v.getSubEngineHealth() / Math.max(1f, v.getEngineMaxHealth());
            default -> fallback;
        };
    }

    /** Every piece is an upright, pixel-snapped rectangle: filled, then a 1 px outline. */
    private static void draw(GuiGraphics g, int outlineBody) {
        for (int p = 0; p < PLAN.size(); p++) {
            int x1 = (int) PLAN.x(p, 0), y1 = (int) PLAN.y(p, 0);
            int x2 = Math.max((int) PLAN.x(p, 2), x1 + 1), y2 = Math.max((int) PLAN.y(p, 2), y1 + 1);
            g.fill(x1, y1, x2, y2, PLAN.color(p));
            g.renderOutline(x1, y1, x2 - x1, y2 - y1, OUTLINED[p] ? outlineBody : OUTLINE_PART);
        }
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
