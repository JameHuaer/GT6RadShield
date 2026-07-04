package gt6radshield;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EnumCreatureAttribute;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import gregapi.util.UT;

/**
 * v2 接管式屏蔽逻辑（{@link gt6radshield.mixins.MixinReactorCore} 的 @Redirect 转调此处）。
 * 放在主包（普通 mod 类，原版字段/方法访问由 RFG 正常重混淆），让 Mixin 类完全不碰原版成员，
 * 规避 Mixin @Shadow 字段拿不到 SRG 名的坑。
 *
 * 在 GT6 施加辐射的调用点直接算屏蔽：先挡掉 GT6 本就不照射的实体（省射线），透射率≥0.9995 直通；
 * 否则由未屏蔽强度反推 tCalc、算屏蔽后强度；全屏蔽（≤0）则完全不施加（连药水/tracker 都不动）。
 * 因拦在 applyRadioactivity 调用点，常规(%20==10)与熔毁(每tick/500盒/×2)两条路径通吃。
 */
public class TakeoverHook {

    /**
     * @param reactor        反应堆 TileEntity（提供 xCoord/yCoord/zCoord/getWorldObj）
     * @param entity         被照射实体（GT6 处已确保是 EntityLivingBase）
     * @param level,strength GT6 本欲施加的未屏蔽 level/strength
     * @return 是否实际施加了辐射（与 UT.Entities.applyRadioactivity 语义一致）
     */
    public static boolean shieldedApply(TileEntity reactor, Entity entity, int level, int strength) {
        if (!ShieldConfig.enabled || !ShieldConfig.takeoverRadiation) {
            return UT.Entities.applyRadioactivity(entity, level, strength);
        }
        // 提前挡掉 GT6 本就不会照射的实体（不死/节肢/全防化/死亡/level<=0）——它们即使施加也立即返回 F，
        // 在此早退可省掉一整条体素射线（性能：避免骷髅农场/熔毁时对免疫实体的无谓射线）。
        if (isImmune(entity, level)) return false;

        try {
            int rx = reactor.xCoord, ry = reactor.yCoord, rz = reactor.zCoord;
            World world = reactor.getWorldObj();
            double dist = entity.getDistance(rx, ry, rz);
            double trans = ShieldingRaycast.transmission(
                world,
                rx + 0.5,
                ry + 0.5,
                rz + 0.5,
                entity.posX,
                entity.posY + entity.getEyeHeight(),
                entity.posZ);
            if (trans >= 0.9995) return UT.Entities.applyRadioactivity(entity, level, strength);

            // GT6: strength = (int)(tCalc - dist) 是【整体截断】，故还原 tCalc 要用 ceil(dist)：
            // strength = tCalc - ceil(dist) ⇒ tCalc = strength + ceil(dist)。用 (long)dist 会少 1（偏保守但与 HUD 不一致）。
            long tCalc = strength + (long) Math.ceil(dist);
            int shielded = (int) Math.max(0, (long) (tCalc * trans - dist));
            if (shielded <= 0) return false; // 完全屏蔽：不施加任何辐射
            return UT.Entities.applyRadioactivity(entity, (shielded + 9) / 10, shielded); // (n+9)/10 = divup(n,10)
        } catch (Throwable t) {
            // 射线/方块异常绝不能中断反应堆 onServerTickPost：退回 GT6 默认（未屏蔽施加），保 tick 不崩。
            return UT.Entities.applyRadioactivity(entity, level, strength);
        }
    }

    /** 复刻 UT.Entities.applyRadioactivity 的免疫守卫（UT.java:3034），命中则 GT6 本就不施加。 */
    private static boolean isImmune(Entity entity, int level) {
        if (level <= 0) return true;
        if (!(entity instanceof EntityLivingBase)) return true;
        EntityLivingBase e = (EntityLivingBase) entity;
        if (!e.isEntityAlive()) return true;
        EnumCreatureAttribute a = e.getCreatureAttribute();
        if (a == EnumCreatureAttribute.UNDEAD || a == EnumCreatureAttribute.ARTHROPOD) return true;
        return UT.Entities.isWearingFullRadioHazmat(e);
    }
}
