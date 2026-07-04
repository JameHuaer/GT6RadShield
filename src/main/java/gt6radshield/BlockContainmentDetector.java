package gt6radshield;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 安全壳完整性检测仪（v0.2）：放在屏蔽壳外，服务端定期用 {@link RadCalc} 测算本方块位置
 * 收到的“屏蔽后泄漏强度”，按 {@link ShieldConfig#detectorRedstoneScale} 映射为 0–15 红石弱输出。
 * 泄漏为 0（屏蔽完好）→ 无信号；泄漏越大信号越强 → 可接警报/联动 SCRAM。
 */
public class BlockContainmentDetector extends BlockContainer {

    public BlockContainmentDetector() {
        super(Material.iron);
        setBlockName("gt6radshield.containment_detector");
        setBlockTextureName("gt6radshield:containment_detector");
        setHardness(3.0F);
        setResistance(10.0F);
        setCreativeTab(CreativeTabs.tabRedstone);
        setHarvestLevel("pickaxe", 1);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return new TileEntityContainmentDetector();
    }

    @Override
    public boolean canProvidePower() {
        return true;
    }

    @Override
    public int isProvidingWeakPower(IBlockAccess world, int x, int y, int z, int side) {
        TileEntity te = world.getTileEntity(x, y, z);
        return te instanceof TileEntityContainmentDetector ? ((TileEntityContainmentDetector) te).getRedstone() : 0;
    }

    // BlockContainer 默认 getRenderType()=-1（走 TESR、不可见）；这里当普通实心方块渲染
    @Override
    public int getRenderType() {
        return 0;
    }

    @Override
    public boolean isOpaqueCube() {
        return true;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return true;
    }
}
