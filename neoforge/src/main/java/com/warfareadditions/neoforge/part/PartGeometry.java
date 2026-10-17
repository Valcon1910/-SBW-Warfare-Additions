package com.warfareadditions.neoforge.part;

import com.atsuishio.superbwarfare.tools.OBB;
import com.warfareadditions.core.math.Obb;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Conversions between SBW's hitboxes and ours. Allocation free and safe on any thread. */
public final class PartGeometry {
    private PartGeometry() {
    }

    /** Whether an SBW box is part of the vehicle's body (not its separate collision or interaction box). */
    public static boolean isHitbox(OBB o) {
        String tag = o.part.name();
        return !"COLLISION".equals(tag) && !"INTERACTIVE".equals(tag);
    }

    /** Copies SBW's world-space OBB (centre, half extents, rotation) into our box. */
    public static void toObb(OBB o, Obb out) {
        Vector3d c = o.center;
        Vector3d e = o.extents();
        Quaterniond q = o.rotation();
        out.cx = c.x;
        out.cy = c.y;
        out.cz = c.z;
        out.hx = e.x;
        out.hy = e.y;
        out.hz = e.z;
        double x = q.x, y = q.y, z = q.z, w = q.w;
        // Columns of the rotation matrix = the rotated unit axes
        out.ax[0] = 1 - 2 * (y * y + z * z);
        out.ax[1] = 2 * (x * y + z * w);
        out.ax[2] = 2 * (x * z - y * w);
        out.ax[3] = 2 * (x * y - z * w);
        out.ax[4] = 1 - 2 * (x * x + z * z);
        out.ax[5] = 2 * (y * z + x * w);
        out.ax[6] = 2 * (x * z + y * w);
        out.ax[7] = 2 * (y * z - x * w);
        out.ax[8] = 1 - 2 * (x * x + y * y);
    }
}
