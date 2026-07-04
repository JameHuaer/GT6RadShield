package gt6radshield;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.ShapedOreRecipe;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import gregapi.data.CS;

/**
 * GT6RadShield — 为 GregTech 6 补完辐射射线屏蔽（源码 TODO：
 * "Raycasting through Lead, Water and similar Blocks", MultiTileEntityReactorCore2x2.java:110）。
 *
 * v0.1 补偿式：与 GT6 辐射施加同拍（SERVER_TIME%20==10），在 ServerTickEvent END
 * 阶段将"本应被屏蔽的份额"同 tick 抵消。零 ASM，纯公开 API。
 * v0.2 内容：/dose 命令 + 手持剂量计（含 HUD）+ 完整性检测方块 + 覆盖板计入屏蔽。
 */
// XVAL(R4): ModIDs.GT 的确切字符串待交叉验证，暂按 "gregtech"（gregtech/GT6_Main.java）
@Mod(
    modid = GT6RadShield.MODID,
    name = "GT6 Radiation Shielding",
    version = "0.3.2",
    dependencies = "required-after:gregtech")
public class GT6RadShield {

    public static final String MODID = "gt6radshield";

    @Mod.Instance(MODID)
    public static GT6RadShield instance;

    @cpw.mods.fml.common.SidedProxy(
        modId = "gt6radshield",
        clientSide = "gt6radshield.ClientProxy",
        serverSide = "gt6radshield.CommonProxy")
    public static CommonProxy proxy;

    /** 手持剂量计物品（右键读当前位置剂量，与 /dose 同源）。 */
    public static Item dosimeter;
    /** 安全壳完整性检测方块（红石输出泄漏等级）。 */
    public static Block containmentDetector;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        ShieldConfig.load(event.getSuggestedConfigurationFile());

        // 物品/方块注册放 preInit（1.7.10 惯例：先于配方/材质缝合）
        dosimeter = new ItemDosimeter();
        GameRegistry.registerItem(dosimeter, "dosimeter");

        containmentDetector = new BlockContainmentDetector();
        GameRegistry.registerBlock(containmentDetector, "containment_detector");
        GameRegistry.registerTileEntity(TileEntityContainmentDetector.class, "gt6radshield.containment_detector");

        NetworkHandler.init();
        proxy.preInit();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        // 验证结论 R6：GT6 的 proxy 在 gregapi 构造期就注册到 FML 总线（Phase.END + LOWEST）。
        // 同优先级按注册顺序执行——本 handler 在 init 阶段注册，必然排在 GT6 之后，
        // 从而保证补偿发生在辐射施加与 FoodTracker.tick 之后的同一 tick 内。
        // 1.7.10：TickEvent 走 FML 事件总线，不是 MinecraftForge.EVENT_BUS。
        FMLCommonHandler.instance()
            .bus()
            .register(new RadiationCompensator());
        // HUD 服务端推送器（每 hudUpdateInterval tick，向手持剂量计的玩家发读数）
        FMLCommonHandler.instance()
            .bus()
            .register(new DosimeterHudServer());

        registerRecipes();
        proxy.init();
    }

    private void registerRecipes() {
        // 全部用 OreDict 字符串（craft 时懒解析），不用 OP.*.mat()——实测 OP.wireGt01.mat 对
        // 铜/退火铜返回 null（GT6 未注册 wireGt01* 的 OreDict），会导致整条配方被跳过=无配方。
        // OreDict 名取自游戏 oredict.log：plateLead / plateAluminium / gt:circuit1|2（CS.OD_CIRCUITS）。
        // 无条件注册 → 配方必然出现在 NEI/合成台（元件齐即可合成），不再有 null 守卫。

        // 剂量计：玻璃板(显示窗) + 铅板(探测器屏蔽) + 1级电路 + 红石(电子件) + 铝板(外壳)
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                new ItemStack(dosimeter),
                " G ",
                "LCR",
                " P ",
                'G',
                Blocks.glass_pane,
                'L',
                "plateLead",
                'C',
                CS.OD_CIRCUITS[1],
                'R',
                "dustRedstone",
                'P',
                "plateAluminium"));

        // 完整性检测仪：红石×2 + 2级电路 + 铝壳×3 + 铅屏蔽
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                new ItemStack(containmentDetector),
                "RCR",
                "ALA",
                " A ",
                'R',
                "dustRedstone",
                'C',
                CS.OD_CIRCUITS[2],
                'A',
                "plateAluminium",
                'L',
                "plateLead"));
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        // 手持剂量计（命令版）：玩家用 /dose 读取当前位置入射剂量 + 体内辐射值
        event.registerServerCommand(new DoseCommand());
    }
}
