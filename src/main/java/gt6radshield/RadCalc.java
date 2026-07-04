package gt6radshield;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.World;

import gregapi.GT_API_Proxy;
import gregapi.tileentity.ITileEntityServerTickPost;
import gregapi.util.UT;
import gregtech.tileentity.energy.reactors.MultiTileEntityReactorCore;

/**
 * 核心辐射剂量计算（无 UI、无实体依赖），供 {@link RadReport}（/dose 与剂量计物品）、
 * {@link BlockContainmentDetector}（完整性检测方块）、剂量计 HUD 共用。
 *
 * 物理与 {@link RadiationCompensator} 逐字一致：源强 tCalc=divup(ΣoNeutronCounts,256)，
 * 强度=tCalc−距离（|Δx|,|Δz|≤200 盒），屏蔽后=tCalc×透射−距离；剂量=level×strength。
 * 距离参考点(dx,dy,dz)与射线目标点(ex,ey,ez)分离：玩家用脚部测距、眼位打射线（对齐 GT6），
 * 方块用中心点两者一致。仅服务端有意义。
 */
public class RadCalc {

    /** 单个反应堆对目标点的一条读数。 */
    public static class ReactorDose {

        public int x, y, z;
        public double dist, hvl, trans;
        public long tCalc;
        public int raw, shielded; // 强度（未屏蔽/屏蔽后）
        public long rawDose, shieldedDose; // level×strength
    }

    public static class Result {

        public final List<ReactorDose> reactors = new ArrayList<ReactorDose>();
        public long totalRawDose, totalShieldedDose;
        public int totalRawStrength, totalShieldedStrength;
    }

    /** 目标点两参考合一（方块检测器用）。 */
    public static Result at(World world, double x, double y, double z) {
        return at(world, x, y, z, x, y, z);
    }

    /**
     * @param dx,dy,dz 测距参考点（GT6 用实体脚部）
     * @param ex,ey,ez 射线目标点（GT6/本模组用实体眼位）
     */
    public static Result at(World world, double dx, double dy, double dz, double ex, double ey, double ez) {
        Result r = new Result();
        for (ITileEntityServerTickPost te : GT_API_Proxy.SERVER_TICK_POST) {
            if (!(te instanceof MultiTileEntityReactorCore)) continue;
            MultiTileEntityReactorCore core = (MultiTileEntityReactorCore) te;
            if (core.getWorldObj() != world) continue;
            if (Math.abs(core.xCoord - dx) > 200 || Math.abs(core.zCoord - dz) > 200) continue;
            long tCalc = UT.Code.divup(RadiationCompensator.sumNeutrons(core), 256);
            if (tCalc <= 0) continue;

            double ddx = dx - core.xCoord, ddy = dy - core.yCoord, ddz = dz - core.zCoord;
            double dist = Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
            int raw = Math.max(0, UT.Code.bindInt((long) (tCalc - dist)));

            double hvl = ShieldingRaycast
                .hvlAlong(world, core.xCoord + 0.5, core.yCoord + 0.5, core.zCoord + 0.5, ex, ey, ez);
            double trans = hvl <= 0 ? 1.0 : (hvl >= ShieldConfig.maxTraceHvl ? 0.0 : Math.pow(0.5, hvl));
            int shielded = trans >= 0.9995 ? raw : Math.max(0, UT.Code.bindInt((long) (tCalc * trans - dist)));

            ReactorDose d = new ReactorDose();
            d.x = core.xCoord;
            d.y = core.yCoord;
            d.z = core.zCoord;
            d.dist = dist;
            d.tCalc = tCalc;
            d.hvl = hvl;
            d.trans = trans;
            d.raw = raw;
            d.shielded = shielded;
            d.rawDose = (long) (int) UT.Code.divup(raw, 10) * raw;
            d.shieldedDose = shielded > 0 ? (long) (int) UT.Code.divup(shielded, 10) * shielded : 0;

            r.reactors.add(d);
            r.totalRawStrength += raw;
            r.totalShieldedStrength += shielded;
            r.totalRawDose += d.rawDose;
            r.totalShieldedDose += d.shieldedDose;
        }
        return r;
    }
}
