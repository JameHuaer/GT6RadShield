package gt6radshield;

import java.util.List;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;

/**
 * 手持剂量计（实体物品，v0.2）：右键空气即输出 {@link RadReport} 的当前位置剂量报告
 * （与 /dose 命令同一套物理）。计算全在服务端，客户端右键仅转发。
 *
 * MVP：右键→聊天栏读数。后续可升级为持握时的 HUD 常显（需服务端→客户端同步包）。
 */
public class ItemDosimeter extends Item {

    public ItemDosimeter() {
        setUnlocalizedName("gt6radshield.dosimeter");
        setTextureName("gt6radshield:dosimeter");
        setMaxStackSize(1);
        setCreativeTab(CreativeTabs.tabTools);
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote) {
            for (String line : RadReport.build(player)) player.addChatMessage(new ChatComponentText(line));
        }
        return stack;
    }

    @Override
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean advanced) {
        list.add("右键读取当前位置核辐射剂量与体内辐射值");
    }
}
