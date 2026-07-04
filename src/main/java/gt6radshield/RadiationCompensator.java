package gt6radshield;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EnumCreatureAttribute;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.World;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregapi.GT_API_Proxy;
import gregapi.data.CS;
import gregapi.player.EntityFoodTracker;
import gregapi.tileentity.ITileEntityServerTickPost;
import gregapi.util.UT;
import gregtech.tileentity.energy.reactors.MultiTileEntityReactorCore;

/**
 * v0.1 补偿器（交叉验证修订版）。
 *
 * 时序事实（验证结论 R6/F2/F5）：
 * - GT6 反应堆不走原版 TE 循环：GT_API_Proxy 在 ServerTickEvent Phase.END、priority=LOWEST
 * 的自有 handler 里遍历 SERVER_TICK 列表（列表常驻不清空，死亡 TE 才移除——实测修正，
 * 本 handler 稍后枚举同一列表没有问题）；辐射在 aFirst=false 段施加（SERVER_TIME%20==10），
 * 紧接着同一 handler 内 EntityFoodTracker.tick() 可能消费辐射值（%50==0 且 mRadiation>=25）。
 * - 同优先级按注册顺序执行；GT6 的 proxy 在 gregapi 构造期注册（早于一切 mod 事件），
 * 因此本类只要在 init 阶段注册、同为 Phase.END+LOWEST，就必然排在 GT6 之后。
 * - SERVER_TIME 在 Phase.START 自增，故 END 阶段读到的值与 GT6 判定一致。
 *
 * 玩家路径要点（验证结论 F2）：
 * - EntityFoodTracker.mRadiation 被 bind7 钳位在 [0,127] 且【永不自然衰减】；
 * 反应堆单次剂量 level*strength 极易饱和（strength>=32 即 >=128）。
 * - 因此差额补偿不可行，采用【快照-恢复】：Phase.START 快照 mRadiation，
 * Phase.END 令 mRadiation := bind7(快照 + Σ各堆屏蔽后剂量)。
 * - 副作用：同 tick 内其他辐射源（背包放射物等）在这 1/20 的 tick 上会被一并覆盖，
 * 误差 ~5% 且偏安全侧，可接受（DESIGN H9）。
 * - %100==50 的 tick 上（%20==10 与 %50==0 重合），tracker 在我们运行前已按未屏蔽值发过
 * 一轮药水（固定 100t 时长）——恢复后若正确值低于阈值 25，把这批药水剥掉。
 */
public class RadiationCompensator {

    private static final int K_MOVE_SLOW = 140, K_DIG_SLOW = 150, K_CONFUSION = 130, K_WEAKNESS = 150, K_HUNGER = 130,
        K_WITHER = 130, K_RADIATION = 180;

    /** Phase.START 时的 mRadiation 快照（entityId -> value）。 */
    private final Map<Integer, Long> radiationSnapshot = new HashMap<Integer, Long>();
    /** 本 tick 各实体的 Σ屏蔽后剂量（tracker 路径用）。 */
    private final Map<Integer, Long> shieldedDose = new HashMap<Integer, Long>();

    private static Field fRadiation; // EntityFoodTracker.mRadiation 无公开 getter，反射读取

    // ------------------------------------------------------------------ START：快照
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onTickStart(TickEvent.ServerTickEvent event) {
        if (!ShieldConfig.enabled || ShieldConfig.takeoverRadiation) return; // v2 接管时补偿器停用
        if (event.phase != TickEvent.Phase.START) return;
        if (CS.SERVER_TIME % 20 != 10) return;
        radiationSnapshot.clear();
        shieldedDose.clear();
        // 只需给"稍后会被反应堆照到"的实体快照；简单起见给所有带 tracker 的活体快照
        // （tracker 数量 = 在线玩家数量级，成本可忽略）
        for (World world : cpw.mods.fml.common.FMLCommonHandler.instance()
            .getMinecraftServerInstance().worldServers) {
            for (Object o : world.playerEntities) {
                if (!(o instanceof EntityLivingBase)) continue;
                EntityLivingBase ent = (EntityLivingBase) o;
                EntityFoodTracker t = EntityFoodTracker.get(ent);
                if (t != null) radiationSnapshot.put(ent.getEntityId(), readRadiation(t));
            }
        }
    }

    // ------------------------------------------------------------------ END：补偿
    @SubscribeEvent(priority = EventPriority.LOWEST) // 与 GT6 同相同级，注册更晚 => 必然在其后
    public void onTickEnd(TickEvent.ServerTickEvent event) {
        if (!ShieldConfig.enabled || event.phase != TickEvent.Phase.END) return;
        // 可选衰减（诊断 2026-07-03）：GT6 把自然衰减注释掉了（EntityFoodTracker:193），
        // mRadiation 是只涨不落的棘轮。此处按其原速率补回：-1/100tick。两种模式都跑（与屏蔽方式无关）。
        if (ShieldConfig.radiationDecay && CS.SERVER_TIME % 100 == 0) decayRadiation();
        if (ShieldConfig.takeoverRadiation) return; // v2 接管：屏蔽由 Mixin 在施加点完成，补偿计算跳过
        if (CS.SERVER_TIME % 20 != 10) return; // 熔毁辐射(每tick,500格盒,x2)不在 v0.1 范围, 见 DESIGN H8

        List<MultiTileEntityReactorCore> cores = new ArrayList<MultiTileEntityReactorCore>();
        for (ITileEntityServerTickPost te : GT_API_Proxy.SERVER_TICK_POST) {
            if (te instanceof MultiTileEntityReactorCore) cores.add((MultiTileEntityReactorCore) te);
        }
        if (cores.isEmpty()) return;

        for (MultiTileEntityReactorCore core : cores) {
            long tCalc = UT.Code.divup(sumNeutrons(core), 256);
            if (tCalc <= 0) continue;
            World world = core.getWorldObj();
            if (world == null) continue;

            for (Object o : world.loadedEntityList.toArray()) {
                if (!(o instanceof EntityLivingBase)) continue;
                EntityLivingBase ent = (EntityLivingBase) o;
                if (Math.abs(core.xCoord - ent.posX) > 200) continue; // 逐字复刻 GT6 过滤
                if (Math.abs(core.zCoord - ent.posZ) > 200) continue;

                double dist = ent.getDistance(core.xCoord, core.yCoord, core.zCoord);
                int applied = UT.Code.bindInt((long) (tCalc - dist));
                if (applied <= 0) continue;
                int appliedLevel = (int) UT.Code.divup(applied, 10);
                if (!wasAffectedByGT6(ent, appliedLevel)) continue;

                double trans = ShieldingRaycast
                    .transmission(world, core.xCoord + 0.5, core.yCoord + 0.5, core.zCoord + 0.5, ent);

                int shielded = trans >= 0.9995 ? applied : Math.max(0, UT.Code.bindInt((long) (tCalc * trans - dist)));
                int shieldedLevel = shielded > 0 ? (int) UT.Code.divup(shielded, 10) : 0;

                EntityFoodTracker tracker = EntityFoodTracker.get(ent);
                if (tracker != null) {
                    // 玩家路径：累计屏蔽后剂量，稍后统一快照-恢复
                    long dose = (long) shieldedLevel * shielded;
                    Long prev = shieldedDose.get(ent.getEntityId());
                    shieldedDose.put(ent.getEntityId(), prev == null ? dose : prev + dose);
                } else if (trans < 0.9995) {
                    // 生物路径：药水时长为加法叠加、无饱和，差额扣减是精确的
                    compensateMobPotions(ent, appliedLevel, applied, shieldedLevel, shielded);
                }
            }
        }

        // ---- 玩家 tracker 快照-恢复 ----
        for (World world : cpw.mods.fml.common.FMLCommonHandler.instance()
            .getMinecraftServerInstance().worldServers) {
            for (Object o : world.playerEntities) {
                if (!(o instanceof EntityLivingBase)) continue;
                EntityLivingBase ent = (EntityLivingBase) o;
                Long snap = radiationSnapshot.get(ent.getEntityId());
                if (snap == null) continue;
                EntityFoodTracker tracker = EntityFoodTracker.get(ent);
                if (tracker == null) continue;
                Long dose = shieldedDose.get(ent.getEntityId());
                long correct = Math.min(127, snap + (dose == null ? 0 : dose)); // bind7 语义
                long current = readRadiation(tracker);
                if (current != correct) tracker.changeRadiation(correct - current);
                // %100==50 的重合 tick：tracker 已按未屏蔽值发过 100t 药水，正确值低于阈值则剥除
                if (CS.SERVER_TIME % 50 == 0 && correct < 25) stripTrackerPotions(ent);
            }
        }
    }

    // ------------------------------------------------------------------ 内部工具

    static long sumNeutrons(MultiTileEntityReactorCore core) {
        long s = 0;
        for (int n : core.oNeutronCounts) s += n;
        return s;
    }

    /** 与 applyRadioactivity 相同的守卫链（UT.java:3034，已验证 F1/R3）。 */
    private static boolean wasAffectedByGT6(EntityLivingBase ent, int level) {
        return level > 0 && ent.isEntityAlive()
            && ent.getCreatureAttribute() != EnumCreatureAttribute.UNDEAD
            && ent.getCreatureAttribute() != EnumCreatureAttribute.ARTHROPOD
            && !UT.Entities.isWearingFullRadioHazmat(ent);
    }

    /** 生物：扣减本次施加与"正确施加"之间的药水时长差额（K 常数已验证 F3）。 */
    private static void compensateMobPotions(EntityLivingBase ent, int lvlA, int strA, int lvlS, int strS) {
        long dA = (long) lvlA * strA, dS = (long) lvlS * strS;
        int ampA = (int) UT.Code.bind(0, 5, (5L * lvlA) / 7); // GT6 施加时用的放大器
        int ampS = (int) UT.Code.bind(0, 5, (5L * lvlS) / 7); // 屏蔽后本应的放大器
        shortenPotion(ent, Potion.moveSlowdown, (dA - dS) * K_MOVE_SLOW, ampA, ampS);
        shortenPotion(ent, Potion.digSlowdown, (dA - dS) * K_DIG_SLOW, ampA, ampS);
        shortenPotion(ent, Potion.confusion, (dA - dS) * K_CONFUSION, ampA, ampS);
        shortenPotion(ent, Potion.weakness, (dA - dS) * K_WEAKNESS, ampA, ampS);
        shortenPotion(ent, Potion.hunger, (dA - dS) * K_HUNGER, ampA, ampS);
        // 辐射与凋灵二选一（F3）：装了 IC2 时 GT6 用其辐射药水（K=180, amp bind0..4），否则凋灵（K=130）
        int radId = gregapi.data.CS.PotionsGT.ID_RADIATION;
        if (radId >= 0) {
            Potion rad = Potion.potionTypes[radId];
            if (rad != null) shortenPotion(
                ent,
                rad,
                (dA - dS) * K_RADIATION,
                (int) UT.Code.bind(0, 4, (5L * lvlA) / 7),
                (int) UT.Code.bind(0, 4, (5L * lvlS) / 7));
        } else {
            shortenPotion(ent, Potion.wither, (dA - dS) * K_WITHER, ampA, ampS);
        }
    }

    /**
     * F3 修正：原版 PotionEffect.combine 只在"新放大器更高，或同级且更长"时采纳施加。
     * 若实体现有效果的放大器高于 GT6 本次施加的放大器（ampA），说明 GT6 的施加已被
     * 原版静默丢弃——此时绝不能扣减，否则会误伤其他来源的效果。
     */
    private static void shortenPotion(EntityLivingBase ent, Potion potion, long deltaDuration, int ampApplied,
        int correctAmp) {
        if (deltaDuration <= 0) return;
        PotionEffect cur = ent.getActivePotionEffect(potion);
        if (cur == null) return;
        if (cur.getAmplifier() > ampApplied) return; // GT6 的施加被原版丢弃，无需补偿
        int newDur = (int) Math.max(0, cur.getDuration() - deltaDuration);
        ent.removePotionEffect(potion.id);
        if (newDur > 0)
            ent.addPotionEffect(new PotionEffect(potion.id, newDur, Math.min(cur.getAmplifier(), correctAmp), false));
    }

    /**
     * 剥除 EntityFoodTracker 在本 tick 按未屏蔽值施加的固定 100t 药水。
     * 药水集已验证（EntityFoodTracker:114-137）：≥25 发 中毒/IC2辐射；≥50/75/100 档
     * 还各附发 5 种 100t 减益（缓慢/挖掘疲劳/反胃/虚弱/饥饿），一并按 100t 签名剥除。
     */
    private static void stripTrackerPotions(EntityLivingBase ent) {
        int radId = gregapi.data.CS.PotionsGT.ID_RADIATION;
        Potion[] base = radId >= 0 ? new Potion[] { Potion.potionTypes[radId] }
            : new Potion[] { Potion.wither, Potion.poison };
        Potion[] extras = { Potion.moveSlowdown, Potion.digSlowdown, Potion.confusion, Potion.weakness, Potion.hunger };
        for (Potion p : base) strip100t(ent, p);
        for (Potion p : extras) strip100t(ent, p);
    }

    private static void strip100t(EntityLivingBase ent, Potion p) {
        if (p == null) return;
        PotionEffect cur = ent.getActivePotionEffect(p);
        if (cur != null && cur.getDuration() <= 110) ent.removePotionEffect(p.id); // 100t 签名
    }

    /**
     * 可选自然衰减（radiationDecay=true 时启用）：按 GT6 注释掉的原速率 -1/100tick。
     * 根因（实测诊断 2026-07-03）：mRadiation 无衰减 + ≥25 每 50t 重发中毒 =
     * 建墙前沾到的辐射永久锁存，玩家误以为墙无效。
     */
    private static void decayRadiation() {
        for (World world : cpw.mods.fml.common.FMLCommonHandler.instance()
            .getMinecraftServerInstance().worldServers) {
            for (Object o : world.playerEntities) {
                if (!(o instanceof EntityLivingBase)) continue;
                EntityFoodTracker t = EntityFoodTracker.get((EntityLivingBase) o);
                if (t != null && readRadiation(t) > 0) t.changeRadiation(-1);
            }
        }
    }

    static long readRadiation(EntityFoodTracker tracker) {
        try {
            if (fRadiation == null) {
                fRadiation = EntityFoodTracker.class.getDeclaredField("mRadiation");
                fRadiation.setAccessible(true);
            }
            return ((Number) fRadiation.get(tracker)).longValue();
        } catch (Throwable t) {
            return 0; // 读不到就当 0：恢复会把值压到 Σ屏蔽剂量，偏安全侧
        }
    }
}
