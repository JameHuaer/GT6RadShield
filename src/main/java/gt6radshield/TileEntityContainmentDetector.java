package gt6radshield;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/**
 * {@link BlockContainmentDetector} 的 TE：服务端每 {@link ShieldConfig#detectorScanInterval} tick
 * 用 {@link RadCalc} 测算本方块中心收到的屏蔽后泄漏强度，映射为 0–15 红石等级；变化时通知邻居。
 */
public class TileEntityContainmentDetector extends TileEntity {

    private int redstone = 0;
    private int tick = 0;

    public int getRedstone() {
        return redstone;
    }

    @Override
    public boolean canUpdate() {
        return true;
    }

    @Override
    public void updateEntity() {
        if (worldObj == null || worldObj.isRemote) return;
        if (!ShieldConfig.enabled) {
            setLevel(0);
            return;
        }
        if (++tick < ShieldConfig.detectorScanInterval) return;
        tick = 0;
        RadCalc.Result res = RadCalc.at(worldObj, xCoord + 0.5, yCoord + 0.5, zCoord + 0.5);
        int leak = res.totalShieldedStrength;
        int level = leak <= 0 ? 0 : Math.min(15, (int) Math.ceil(leak * ShieldConfig.detectorRedstoneScale));
        setLevel(level);
    }

    private void setLevel(int level) {
        if (level != redstone) {
            redstone = level;
            worldObj.notifyBlocksOfNeighborChange(xCoord, yCoord, zCoord, getBlockType());
            markDirty();
        }
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        super.writeToNBT(nbt);
        nbt.setByte("rs", (byte) redstone);
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) {
        super.readFromNBT(nbt);
        redstone = nbt.getByte("rs");
    }
}
