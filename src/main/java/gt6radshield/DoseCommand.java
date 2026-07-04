package gt6radshield;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

/**
 * /dose 命令：读取玩家当前位置的核辐射入射剂量与体内 mRadiation。报告内容由 {@link RadReport}
 * 生成（与手持剂量计物品 {@link ItemDosimeter} 共用同一套物理，读数一致）。
 *
 * 核心用途：当场区分"墙屏蔽失效"与"历史辐射锁存"——若屏蔽后入射剂量为 0 而体内 mRadiation
 * 仍 >= 25，就证明墙有效、中毒来自建墙前累积、永不衰减的历史值（需 Radaway 或开 radiationDecay）。
 */
public class DoseCommand extends CommandBase {

    @Override
    public String getCommandName() {
        return "dose";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/dose — read current-position radiation dose and body radiation level";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0; // 所有玩家可用
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        EntityPlayerMP player;
        try {
            player = getCommandSenderAsPlayer(sender);
        } catch (Throwable t) {
            sender.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "只有玩家能使用 /dose"));
            return;
        }
        for (String line : RadReport.build(player)) sender.addChatMessage(new ChatComponentText(line));
    }
}
