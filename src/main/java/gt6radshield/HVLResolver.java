package gt6radshield;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import gregapi.block.multitileentity.MultiTileEntityBlockInternal;
import gregapi.block.multitileentity.MultiTileEntityClassContainer;
import gregapi.block.multitileentity.MultiTileEntityRegistry;
import gregapi.cover.ITileEntityCoverable;
import gregapi.data.CS;
import gregapi.data.MT;
import gregapi.oredict.OreDictItemData;
import gregapi.oredict.OreDictMaterial;
import gregapi.oredict.OreDictMaterialStack;
import gregapi.util.OM;
import gregtech.tileentity.energy.reactors.MultiTileEntityReactorCore;

/**
 * 方块 → 半值层数（HVL）解析器。核心思想（材料当量制）：
 *
 * 方块HVL = baseHvlLead × Σ( 材料系数 × 单位数 ) / 9
 * 材料系数 = (密度 / 11.34) × 重核加成 × 吸收体加成
 *
 * 数据链：Block.getPickBlock → OM.anydata(ItemStack) → (材料, 单位数)。
 * GT6 自己就把材料当量注册好了（例：致密铅壁板 OM.data(…, MT.Pb, U*36)，
 * Loader_MultiTileEntities.java:1155），因此致密壁板/致密板/存储块全部自动正确。
 * 例外（v0.2 补齐）：GT6 漏给【普通（非致密）金属壁板】注册 OM.data → anydata 返回 null，
 * 由 wallHvlOf 按 MTE ID 区间 + 反射材料 + 4U 补上（否则会落 0.2 兜底，铅壁板本应 ~0.51）。
 */
public class HVLResolver {

    private static final double LEAD_DENSITY = 11.34;

    /** 有材料数据的方块按 pick 物品缓存（MTE 的 meta 不区分类型，不能按 block+meta 缓存 MTE）。 */
    private static final Map<Long, Double> ITEM_CACHE = new HashMap<Long, Double>();

    public static double hvlOf(World world, int x, int y, int z) {
        try {
            Block block = world.getBlock(x, y, z);
            if (block == null || block.isAir(world, x, y, z)) return 0;
            TileEntity te = world.getTileEntity(x, y, z);
            return baseHvlOf(world, x, y, z, block, te) + coversHvlOf(te);
        } catch (Throwable t) {
            // 某方块 getMaterial/anydata/isAir 抛异常时按不透明兜底——绝不让异常逃出射线循环、中断反应堆 tick。
            return ShieldConfig.fallbackOpaqueHvl;
        }
    }

    /** 方块本体 HVL（不含覆盖板）。 */
    private static double baseHvlOf(World world, int x, int y, int z, Block block, TileEntity te) {
        Material mat = block.getMaterial();
        if (mat == Material.water) return ShieldConfig.waterHvlPerBlock;
        if (mat == Material.glass || mat == Material.wood
            || mat == Material.plants
            || mat == Material.leaves
            || mat == Material.cloth
            || mat == Material.vine) return 0;

        // H4：堆芯类方块自遮挡策略
        if (te instanceof MultiTileEntityReactorCore) return ShieldConfig.reactorBlockHvl;

        // 材料当量路径。验证 D1：MTE 的 getPickBlock 忽略 MOP 参数（传假 MOP 安全），
        // 返回注册表物品（meta = MTE ID），TE 缺失时返回 null。
        // 注：anydata 按 item+meta 查表、忽略 NBT，【不含】覆盖板材料（实测修正 D4）——
        // 覆盖板贡献由 coversHvlOf 单独通过 ITileEntityCoverable.getCoverItem 计入。
        // 已知缺口（D2）：普通壁板（非致密）无 OM.data 注册 → 由 wallHvlOf 按 4U 补齐。
        ItemStack pick = null;
        try {
            MovingObjectPosition mop = new MovingObjectPosition(
                x,
                y,
                z,
                1,
                Vec3.createVectorHelper(x + 0.5, y + 1.0, z + 0.5));
            pick = block.getPickBlock(mop, world, x, y, z);
        } catch (Throwable ignored) {}

        if (pick != null) {
            long key = ((long) Item.getIdFromItem(pick.getItem()) << 20) | (pick.getItemDamage() & 0xFFFFF);
            Double cached = ITEM_CACHE.get(key);
            if (cached != null) {
                // 负值哨兵 = 已知无材料数据：必须落到下方兜底分类，绝不能当 HVL 返回
                // （返回 -1 会让每个无数据方块从路径上倒扣 1.0 HVL，足够多时把墙完全抵消）
                if (cached >= 0) return cached;
            } else {
                double hvl = fromItemData(OM.anydata(pick));
                if (hvl >= 0) {
                    ITEM_CACHE.put(key, hvl);
                    return hvl;
                }
                // 普通壁板补齐（v0.2）：GT6 漏给非致密壁板注册 OM.data，命中 MTE ID 区间时
                // 反射读材料按 wallUnits(4U) 计算，而非落 0.2 兜底。见 ShieldConfig.wallUnits。
                double wallHvl = wallHvlOf(pick, te);
                if (wallHvl >= 0) {
                    ITEM_CACHE.put(key, wallHvl);
                    return wallHvl;
                }
                ITEM_CACHE.put(key, -1.0); // 无数据也缓存，避免反复解析
            }
        }

        // 兜底分类
        if (mat == Material.rock) return ShieldConfig.fallbackRockHvl;
        if (mat == Material.ground || mat == Material.sand || mat == Material.clay || mat == Material.snow)
            return ShieldConfig.fallbackGroundHvl;
        if (block.isOpaqueCube()) return ShieldConfig.fallbackOpaqueHvl;
        return 0;
    }

    /** 由 OreDictItemData（材料×单位数，含副成分）计算 HVL；无数据返回 -1。 */
    private static double fromItemData(OreDictItemData data) {
        if (data == null || data.mMaterial == null) return -1;
        double unitsWeighted = stackValue(data.mMaterial);
        if (data.mByProducts != null) {
            for (OreDictMaterialStack st : data.mByProducts) unitsWeighted += stackValue(st);
        }
        if (unitsWeighted <= 0) return -1;
        return ShieldConfig.baseHvlLead * unitsWeighted / 9.0;
    }

    private static double stackValue(OreDictMaterialStack stack) {
        if (stack == null || stack.mMaterial == null) return 0;
        double units = stack.mAmount / (double) CS.U; // U = 648,648,000（1 锭当量，验证 D2）
        return materialCoeff(stack.mMaterial) * units;
    }

    /** 单位材料系数 = (密度/铅密度) × 重核加成 × 吸收体加成，硬覆盖优先。 */
    private static double materialCoeff(OreDictMaterial m) {
        // 硬覆盖优先（验证 D3：GT6 化合物密度可能是坏数据，如 Concrete=0.78 g/cc）
        Double ov = ShieldConfig.COEFF_OVERRIDE.get(m.mNameInternal);
        if (ov != null) return ov;

        double density = m.mGramPerCubicCentimeter;
        if (density < ShieldConfig.densitySanityFloor) density = ShieldConfig.genericSolidDensity;
        double coeff = density / LEAD_DENSITY;
        Double zb = ShieldConfig.Z_BONUS.get(m.mNameInternal);
        if (zb != null) coeff *= zb;
        Double ab = ShieldConfig.ABSORBER_BONUS.get(m.mNameInternal);
        if (ab != null) coeff *= ab;
        return coeff;
    }

    /**
     * 普通壁板 HVL（v0.2 补齐 GT6 的 OM.data 缺口）。命中条件：pick 物品 meta(=MTE ID) 落在
     * 配置区间 [wallMteIdMin, wallMteIdMax]（默认 18002..18012，即 11 种普通金属壁板），
     * 且能反射读到壁板材料。返回 baseHvlLead × 材料系数 × wallUnits / 9；不命中返回 -1。
     */
    private static double wallHvlOf(ItemStack pick, TileEntity te) {
        if (ShieldConfig.wallUnits <= 0) return -1;
        int id = pick.getItemDamage();
        if (id < ShieldConfig.wallMteIdMin || id > ShieldConfig.wallMteIdMax) return -1;
        OreDictMaterial m = readMaterial(te);
        if (m == null || m == MT.NULL) return -1;
        return ShieldConfig.baseHvlLead * materialCoeff(m) * ShieldConfig.wallUnits / 9.0;
    }

    private static Field fMaterial; // 壁板 MTE 的 mMaterial（TileEntityBase07Paintable，protected）反射读取

    /** 反射读取壁板 MTE 的 mMaterial 字段（沿继承链查找）；失败返回 null。 */
    private static OreDictMaterial readMaterial(TileEntity te) {
        if (te == null) return null;
        try {
            if (fMaterial == null) {
                for (Class<?> c = te.getClass(); c != null; c = c.getSuperclass()) {
                    try {
                        fMaterial = c.getDeclaredField("mMaterial");
                        break;
                    } catch (NoSuchFieldException ignored) {}
                }
                if (fMaterial == null) return null;
                fMaterial.setAccessible(true);
            }
            Object o = fMaterial.get(te);
            return o instanceof OreDictMaterial ? (OreDictMaterial) o : null;
        } catch (Throwable t) {
            return null; // 读不到就当无材料，落回兜底
        }
    }

    /**
     * 覆盖板贡献（v0.2）：GT6 的 anydata 按 item+meta 查表、忽略 NBT，【不含】覆盖板材料。
     * 这里通过 {@link ITileEntityCoverable#getCoverItem(byte)} 逐面读覆盖板，累加其材料 HVL
     * （覆盖板物品即所用的板/箔，OM.anydata 可解析；一张铅板覆盖板 ≈ 0.13 HVL）。
     * 近似：累加全部存在的覆盖板（不区分入射/出射面），覆盖板薄故略偏慷慨、可接受。
     * 用途：在穿墙电缆/管道上贴铅覆盖板即可衰减其漏束（替代已删的贯穿件方块）。
     */
    private static double coversHvlOf(TileEntity te) {
        if (!(te instanceof ITileEntityCoverable)) return 0;
        double sum = 0;
        try {
            ITileEntityCoverable cov = (ITileEntityCoverable) te;
            for (byte side = 0; side < 6; side++) {
                ItemStack cs = cov.getCoverItem(side);
                if (cs == null) continue;
                double h = fromItemData(OM.anydata(cs));
                if (h > 0) sum += h;
            }
        } catch (Throwable ignored) {}
        return sum;
    }

    // ------------------------------------------------------------------ 物品版（tooltip 用）

    /**
     * 由方块【物品】计算单块 HVL（供物品 tooltip 显示屏蔽百分比）。非方块物品/无屏蔽返回 &lt;=0。
     * 与已放置方块 {@link #hvlOf} 同套物理，但源自物品：anydata 直接吃 ItemStack（致密壁板/存储块/板等），
     * 普通壁板 anydata 为 null 时从 MTE 注册参数拿材料（无 TE 可反射）。无覆盖板/堆芯自遮挡（物品无 TE）。
     */
    public static double hvlOfItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return -1;
        Block block = Block.getBlockFromItem(stack.getItem());
        if (block == null) return -1; // 非方块物品：无屏蔽词条

        Material mat = block.getMaterial();
        if (mat == Material.water) return ShieldConfig.waterHvlPerBlock;
        if (mat == Material.glass || mat == Material.wood
            || mat == Material.plants
            || mat == Material.leaves
            || mat == Material.cloth
            || mat == Material.vine) return 0;

        double hvl = fromItemData(OM.anydata(stack));
        if (hvl >= 0) return hvl;

        double wallHvl = wallHvlOfItem(stack); // 普通壁板缺口（物品版）
        if (wallHvl >= 0) return wallHvl;

        if (mat == Material.rock) return ShieldConfig.fallbackRockHvl;
        if (mat == Material.ground || mat == Material.sand || mat == Material.clay || mat == Material.snow)
            return ShieldConfig.fallbackGroundHvl;
        if (block.isOpaqueCube()) return ShieldConfig.fallbackOpaqueHvl;
        return 0;
    }

    /** 普通壁板物品版：MTE ID 在区间 + 从注册参数拿材料 → 按 wallUnits 计算；否则 -1。 */
    private static double wallHvlOfItem(ItemStack stack) {
        if (ShieldConfig.wallUnits <= 0) return -1;
        int id = stack.getItemDamage();
        if (id < ShieldConfig.wallMteIdMin || id > ShieldConfig.wallMteIdMax) return -1;
        OreDictMaterial m = materialFromMTEItem(stack);
        if (m == null || m == MT.NULL) return -1;
        return ShieldConfig.baseHvlLead * materialCoeff(m) * ShieldConfig.wallUnits / 9.0;
    }

    /** 从 GT6 MultiTileEntity 方块物品拿主材料：读注册容器 mParameters 的 gt.material（纯公开 API）。 */
    private static OreDictMaterial materialFromMTEItem(ItemStack stack) {
        try {
            Block b = Block.getBlockFromItem(stack.getItem());
            if (!(b instanceof MultiTileEntityBlockInternal)) return null;
            MultiTileEntityRegistry reg = ((MultiTileEntityBlockInternal) b).mMultiTileEntityRegistry;
            if (reg == null) return null;
            MultiTileEntityClassContainer c = reg.getClassContainer(stack);
            if (c == null) return null;
            NBTTagCompound nbt = stack.getTagCompound();
            String name = (nbt != null && nbt.hasKey(CS.NBT_MATERIAL)) ? nbt.getString(CS.NBT_MATERIAL)
                : c.mParameters.getString(CS.NBT_MATERIAL);
            if (name == null || name.isEmpty()) return null;
            return OreDictMaterial.get(name);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void clearCache() {
        ITEM_CACHE.clear();
    }
}
