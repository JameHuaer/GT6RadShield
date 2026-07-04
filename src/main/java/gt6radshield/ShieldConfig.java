package gt6radshield;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import net.minecraftforge.common.config.Configuration;

/** 所有平衡参数集中于配置文件，调参不需重编译。 */
public class ShieldConfig {

    /** 定标常数：9 单位铅（一个铅存储块）= baseHvlLead 个半值层。 */
    public static double baseHvlLead = 1.0;

    /** 重核加成（伽马低/高能端光电/电子对效应的抽象），按材料名匹配。 */
    public static final Map<String, Double> Z_BONUS = new HashMap<String, Double>();

    /** 含氢加成与中子吸收体加成（中子屏蔽物理的抽象）。 */
    public static double waterHvlPerBlock = 0.25; // 水源方块（真实比密度律高：氢慢化）
    public static final Map<String, Double> ABSORBER_BONUS = new HashMap<String, Double>();

    /**
     * 材料系数硬覆盖（优先于密度公式）。用于修正 GT6 的坏密度数据：
     * 验证结论 D3——化合物密度按"含气体组分加权"计算出非物理值，
     * 例如 Concrete 偷取 SiO2 的 0.78 g/cc（真实 ~2.4）。值 = 每单位系数。
     */
    public static final Map<String, Double> COEFF_OVERRIDE = new HashMap<String, Double>();

    /** 密度理智下限：低于此值且未被覆盖的固体材料按 genericSolidDensity 处理（D3 保护）。 */
    public static double densitySanityFloor = 1.0;
    public static double genericSolidDensity = 2.0;

    /**
     * 普通壁板数据缺口补齐（v0.2，实测 2026-07-04）：GT6 只给致密壁板注册了 OM.data（36U），
     * 普通金属壁板漏注册 → OM.anydata 返回 null → 落 0.2 兜底（铅壁板本应 ~0.51）。
     * 普通壁板配方为 4 张板 = 4U（致密为 4 张致密板 = 36U）。MTE ID 连续区间 [18002,18012]
     * 恰为 11 种普通金属壁板；18000 火砖 / 18001 木墙已被 Material 早判拦下，18022+ 致密墙有
     * OM.data 不走此路，18040+ 线圈被区间排除。命中区间时反射读壁板材料按 wallUnits 计算。
     */
    public static double wallUnits = 4.0;
    public static int wallMteIdMin = 18002, wallMteIdMax = 18012;

    /** 原版/无数据方块兜底（按 vanilla Material 分类）。 */
    public static double fallbackRockHvl = 0.25;
    public static double fallbackGroundHvl = 0.15;
    public static double fallbackOpaqueHvl = 0.20;

    /** 射线细节。 */
    public static double maxTraceHvl = 40.0; // 超过即视为完全屏蔽，提前终止
    public static double reactorBlockHvl = 0.0; // H4：堆芯类方块自身（默认不自遮挡）
    public static boolean shieldMeltdownBurst = true; // H8：熔毁辐射爆发是否可屏蔽（v0.1 未实现，预留 v2）

    /**
     * 诊断结论（2026-07-03 实测）：GT6 的 mRadiation 是无衰减棘轮——衰减代码被注释掉
     * （EntityFoodTracker:193），≥25 后每 50t 无限重发中毒药水，只有 Radaway×3 或死亡能解。
     * 此开关按 GT6 原本注释掉的速率（-1/100tick = 每 5 秒 1 点）恢复自然衰减。
     */
    public static boolean radiationDecay = false;

    /**
     * v2 接管式（Mixin）。true：MixinReactorCore 在 GT6 施加辐射的调用点直接算屏蔽（常规+熔毁通吃），
     * 旧补偿器 {@link RadiationCompensator} 停用。false：Mixin 直通不改，回退到 v0.1 补偿器。
     * 若 Mixin 在你的环境未生效/异常，把此项设 false 即可恢复 v0.1 屏蔽（补偿器接管）。
     */
    public static boolean takeoverRadiation = true;

    /** v0.2 内容项参数。 */
    public static double detectorRedstoneScale = 1.0; // 完整性检测方块：屏蔽后泄漏强度 → 红石(×后取整,封顶15)
    public static int detectorScanInterval = 20; // 检测方块重算周期（tick）
    public static int hudUpdateInterval = 10; // 剂量计 HUD 服务端推送周期（tick）
    public static boolean showShieldingTooltip = true; // 物品 tooltip 显示"辐射屏蔽 X%"词条（客户端）

    /** 兼容旋钮：若交叉验证发现时机问题，可整体停用补偿。 */
    public static boolean enabled = true;

    public static void load(File file) {
        Configuration cfg = new Configuration(file);
        try {
            cfg.load();
            enabled = cfg.getBoolean("enabled", "general", true, "Master switch");
            baseHvlLead = cfg.getFloat(
                "baseHvlLeadBlock",
                "physics",
                1.0F,
                0.01F,
                100F,
                "HVL of one lead storage block (9 units); everything scales off this");
            waterHvlPerBlock = cfg.getFloat(
                "waterHvl",
                "physics",
                0.25F,
                0F,
                10F,
                "HVL per water block (hydrogen moderation bonus included)");
            fallbackRockHvl = cfg.getFloat("fallbackRock", "physics", 0.25F, 0F, 10F, "stone/brick class");
            fallbackGroundHvl = cfg.getFloat("fallbackGround", "physics", 0.15F, 0F, 10F, "dirt/sand class");
            fallbackOpaqueHvl = cfg.getFloat("fallbackOpaque", "physics", 0.20F, 0F, 10F, "unknown opaque solids");
            maxTraceHvl = cfg.getFloat(
                "maxTraceHvl",
                "performance",
                40F,
                5F,
                500F,
                "raycast early-exit threshold (0.5^40 is already zero)");
            reactorBlockHvl = cfg
                .getFloat("reactorBlockHvl", "physics", 0F, 0F, 10F, "self-shielding of reactor core blocks (H4)");
            shieldMeltdownBurst = cfg.getBoolean(
                "shieldMeltdownBurst",
                "gameplay",
                true,
                "RESERVED for v2, not implemented in v0.1: containment also attenuates meltdown radiation bursts (H8)");
            radiationDecay = cfg.getBoolean(
                "radiationDecay",
                "gameplay",
                false,
                "restore GT6's commented-out natural radiation decay (-1 mRadiation per 100 ticks); "
                    + "GT6 default is a no-decay latch: once >= 25 the player is poisoned forever until Radaway x3 or death");

            // 重核加成：材料内部名 -> 系数
            Z_BONUS.clear();
            for (String s : cfg.getStringList(
                "zBonus",
                "physics",
                new String[] { "Pb:1.15", "W:1.2", "TungstenSteel:1.15", "U_238:1.25", "Th:1.2", "Au:1.15" },
                "high-Z photo-effect bonus, MaterialName:factor")) {
                int i = s.lastIndexOf(':');
                if (i > 0) try {
                    Z_BONUS.put(s.substring(0, i), Double.parseDouble(s.substring(i + 1)));
                } catch (NumberFormatException ignored) {}
            }
            // 中子吸收体加成（镉衬层玩法；呼应 GT6 吸收棒 Cd-In-Ag）
            ABSORBER_BONUS.clear();
            for (String s : cfg.getStringList(
                "absorberBonus",
                "physics",
                new String[] { "Cd:2.0", "B:1.8", "Cd_In_Ag_Alloy:2.0" },
                "neutron absorber bonus, MaterialName:factor")) {
                int i = s.lastIndexOf(':');
                if (i > 0) try {
                    ABSORBER_BONUS.put(s.substring(0, i), Double.parseDouble(s.substring(i + 1)));
                } catch (NumberFormatException ignored) {}
            }
            // 坏密度修正（D3）：混凝土按真实 ~2.4 g/cc 折算系数 2.4/11.34 ≈ 0.21
            COEFF_OVERRIDE.clear();
            for (String s : cfg.getStringList(
                "materialCoeffOverride",
                "physics",
                new String[] { "Concrete:0.21" },
                "per-unit coefficient override for materials with broken GT6 density, MaterialName:coeff")) {
                int i = s.lastIndexOf(':');
                if (i > 0) try {
                    COEFF_OVERRIDE.put(s.substring(0, i), Double.parseDouble(s.substring(i + 1)));
                } catch (NumberFormatException ignored) {}
            }
            densitySanityFloor = cfg.getFloat(
                "densitySanityFloor",
                "physics",
                1.0F,
                0F,
                5F,
                "materials below this g/cc (broken compound densities) are treated as genericSolidDensity");
            genericSolidDensity = cfg.getFloat("genericSolidDensity", "physics", 2.0F, 0.5F, 10F, "");
            wallUnits = cfg.getFloat(
                "normalWallUnits",
                "physics",
                4.0F,
                0F,
                36F,
                "material units for GT6 normal (non-dense) metal walls; GT6 forgot to register OM.data for them "
                    + "(recipe = 4 plates = 4U; dense walls are 36U). 0 disables the fix (falls back to opaque)");
            wallMteIdMin = cfg.getInt(
                "normalWallMteIdMin",
                "physics",
                18002,
                0,
                100000,
                "lower bound of the normal-wall MultiTileEntity ID range for the OM.data-gap fix");
            wallMteIdMax = cfg.getInt(
                "normalWallMteIdMax",
                "physics",
                18012,
                0,
                100000,
                "upper bound of the normal-wall MultiTileEntity ID range for the OM.data-gap fix");
            takeoverRadiation = cfg.getBoolean(
                "takeoverRadiation",
                "general",
                true,
                "v2 takeover via Mixin: shield radiation at GT6's apply call site (covers meltdown too) and "
                    + "disable the v0.1 compensator. Set false to fall back to the v0.1 compensator if the Mixin "
                    + "misbehaves in your environment.");
            detectorRedstoneScale = cfg.getFloat(
                "detectorRedstoneScale",
                "content",
                1.0F,
                0.01F,
                100F,
                "Containment Integrity Detector: shielded leak strength is multiplied by this, then rounded and "
                    + "capped at 15 for redstone output");
            detectorScanInterval = cfg.getInt(
                "detectorScanInterval",
                "content",
                20,
                1,
                200,
                "Containment Integrity Detector re-scan period in ticks");
            hudUpdateInterval = cfg.getInt(
                "hudUpdateInterval",
                "content",
                10,
                1,
                200,
                "Dosimeter HUD server push period in ticks (while holding the dosimeter)");
            showShieldingTooltip = cfg.getBoolean(
                "showShieldingTooltip",
                "content",
                true,
                "show a 'Radiation Shielding X%' line on block item tooltips (client-side)");
        } finally {
            if (cfg.hasChanged()) cfg.save();
        }
    }
}
