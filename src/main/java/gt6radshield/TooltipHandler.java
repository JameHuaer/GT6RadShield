package gt6radshield;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * 物品 tooltip 加一行"核辐射屏蔽 X%"（客户端，仿 GT6 的爆炸抗性词条）。
 * 覆盖任意方块物品（GT6/原版/他 mod）——{@link ItemTooltipEvent} 是通用路径；非方块/流体物品
 * 自然拿不到 HVL 而不显示。数值 = 单块屏蔽率 1−0.5^HVL（HVL 由 {@link HVLResolver#hvlOfItem} 算）。
 * 只在 MinecraftForge.EVENT_BUS（客户端）注册，见 {@link ClientProxy}。
 */
public class TooltipHandler {

    @SubscribeEvent
    public void onItemTooltip(ItemTooltipEvent event) {
        if (!ShieldConfig.enabled || !ShieldConfig.showShieldingTooltip) return;
        ItemStack stack = event.itemStack;
        if (stack == null) return;

        double hvl;
        try {
            hvl = HVLResolver.hvlOfItem(stack);
        } catch (Throwable t) {
            return; // tooltip 每帧触发且覆盖所有物品：绝不能抛异常污染
        }
        if (hvl <= 0) return; // 非方块 / 无屏蔽（玻璃木头等）：不加行

        double shield = (1.0 - Math.pow(0.5, hvl)) * 100.0;
        event.toolTip.add(
            EnumChatFormatting.AQUA + "核辐射屏蔽: "
                + EnumChatFormatting.WHITE
                + String.format("%.1f%%", shield)
                + EnumChatFormatting.GRAY
                + String.format(" (HVL %.2f)", hvl));
    }
}
