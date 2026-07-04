package gt6radshield;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;

/**
 * Amanatides-Woo 体素 DDA：从堆芯中心到实体眼位，累计路径上所有方块的 HVL。
 * 透射率 = 0.5^ΣHVL。源方块与目标所在方块不计入（H4/浸水实体的端点处理）。
 */
public class ShieldingRaycast {

    public static double transmission(World world, double sx, double sy, double sz, EntityLivingBase ent) {
        return transmission(world, sx, sy, sz, ent.posX, ent.posY + ent.getEyeHeight(), ent.posZ);
    }

    /** 按坐标算透射率（方块检测器/HUD 用，不依赖实体）。 */
    public static double transmission(World world, double sx, double sy, double sz, double ex, double ey, double ez) {
        double hvl = hvlAlong(world, sx, sy, sz, ex, ey, ez);
        if (hvl <= 0) return 1.0;
        if (hvl >= ShieldConfig.maxTraceHvl) return 0.0;
        return Math.pow(0.5, hvl);
    }

    /** 累计 (sx,sy,sz)->(ex,ey,ez) 线段路径方块的 HVL，不含两个端点所在方块。 */
    public static double hvlAlong(World world, double sx, double sy, double sz, double ex, double ey, double ez) {
        int x = MathHelper.floor_double(sx), y = MathHelper.floor_double(sy), z = MathHelper.floor_double(sz);
        int tx = MathHelper.floor_double(ex), ty = MathHelper.floor_double(ey), tz = MathHelper.floor_double(ez);

        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return 0;

        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        // 到下一个体素边界的射线参数 t，以及跨一格所需的 Δt
        double tMaxX = intBound(sx, dx), tMaxY = intBound(sy, dy), tMaxZ = intBound(sz, dz);
        double tDeltaX = dx != 0 ? Math.abs(1.0 / dx) : Double.POSITIVE_INFINITY;
        double tDeltaY = dy != 0 ? Math.abs(1.0 / dy) : Double.POSITIVE_INFINITY;
        double tDeltaZ = dz != 0 ? Math.abs(1.0 / dz) : Double.POSITIVE_INFINITY;

        double total = 0;
        int guard = 0, guardMax = 3 * (Math.abs(tx - x) + Math.abs(ty - y) + Math.abs(tz - z)) + 8;

        while (guard++ < guardMax) {
            // 前进到下一个体素
            if (tMaxX < tMaxY) {
                if (tMaxX < tMaxZ) {
                    x += stepX;
                    if (tMaxX > 1) break;
                    tMaxX += tDeltaX;
                } else {
                    z += stepZ;
                    if (tMaxZ > 1) break;
                    tMaxZ += tDeltaZ;
                }
            } else {
                if (tMaxY < tMaxZ) {
                    y += stepY;
                    if (tMaxY > 1) break;
                    tMaxY += tDeltaY;
                } else {
                    z += stepZ;
                    if (tMaxZ > 1) break;
                    tMaxZ += tDeltaZ;
                }
            }
            if (x == tx && y == ty && z == tz) break; // 目标端点所在方块不计
            if (!world.blockExists(x, y, z)) { // H5：未加载区块按不透明处理
                total += ShieldConfig.fallbackOpaqueHvl;
                continue;
            }
            total += HVLResolver.hvlOf(world, x, y, z);
            if (total >= ShieldConfig.maxTraceHvl) return total; // 提前终止：已经黑透
        }
        return total;
    }

    /** 从 s 出发沿方向 d，抵达第一个整数边界的 t 值（归一化到线段长度）。 */
    private static double intBound(double s, double d) {
        if (d == 0) return Double.POSITIVE_INFINITY;
        double sFrac = s - Math.floor(s);
        return (d > 0 ? (1 - sFrac) : sFrac) / Math.abs(d);
    }
}
