package gt6radshield;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumChatFormatting;

import gregapi.player.EntityFoodTracker;

/**
 * 剂量报告文本生成——{@link DoseCommand}（/dose 命令）与 {@link ItemDosimeter}（手持剂量计物品）共用。
 * 数值来自 {@link RadCalc}（与 {@link RadiationCompensator} 同一套物理，读数与补偿严格一致）。
 * 仅在服务端有意义（用到 SERVER_TICK_POST 与 EntityFoodTracker，客户端拿不到）。
 */
public class RadReport {

    private static final EnumChatFormatting Y = EnumChatFormatting.YELLOW, R = EnumChatFormatting.RED,
        G = EnumChatFormatting.GREEN, A = EnumChatFormatting.AQUA, W = EnumChatFormatting.WHITE,
        GR = EnumChatFormatting.GRAY, RS = EnumChatFormatting.RESET;

    /** 生成一份当前位置的辐射剂量报告（多行，含颜色码）。调用方负责逐行发送给玩家。 */
    public static List<String> build(EntityPlayer player) {
        List<String> out = new ArrayList<String>();

        long body = -1;
        EntityFoodTracker tracker = EntityFoodTracker.get(player);
        if (tracker != null) body = RadiationCompensator.readRadiation(tracker);

        out.add(Y + "===== GT6RadShield 剂量计 =====");
        if (body < 0) {
            out.add(W + "体内辐射值: " + GR + "未知（无 FoodTracker）");
        } else {
            out.add(
                W + "体内辐射值 mRadiation = "
                    + (body >= 25 ? R : G)
                    + body
                    + RS
                    + W
                    + " / 127"
                    + (body >= 25 ? R + "  (≥25：持续中毒)" : G + "  (安全)"));
        }

        RadCalc.Result res = RadCalc.at(
            player.worldObj,
            player.posX,
            player.posY,
            player.posZ,
            player.posX,
            player.posY + player.getEyeHeight(),
            player.posZ);

        if (res.reactors.isEmpty()) {
            out.add(G + "附近（200 格盒内）无产生辐射的反应堆。");
            return out;
        }

        for (RadCalc.ReactorDose d : res.reactors) {
            out.add(
                A + String.format("堆@(%d,%d,%d) ", d.x, d.y, d.z)
                    + RS
                    + W
                    + String.format("距%.1f格  源强tCalc=%d", d.dist, d.tCalc));
            out.add(
                W + String.format("  路径HVL %.2f → 透射 ", d.hvl)
                    + Y
                    + String.format("%.2f%%", d.trans * 100)
                    + RS
                    + W
                    + String.format("  裸剂量%d(+%d/s) → ", d.raw, d.rawDose)
                    + G
                    + String.format("屏蔽后%d(+%d/s)", d.shielded, d.shieldedDose));
        }

        out.add(
            Y + String.format("合计每秒入射 mRadiation: 裸 %d → ", res.totalRawDose)
                + G
                + String.format("屏蔽后 %d", res.totalShieldedDose));

        if (res.totalShieldedDose <= 0 && body >= 25) {
            int radaway = (int) Math.ceil((body - 24) / 50.0);
            out.add(R + "结论：屏蔽有效（屏蔽后入射为 0），但体内辐射已锁存。");
            out.add(W + "GT6 辐射永不衰减，需吃 Radaway×" + radaway + " 或在配置里开 radiationDecay=true。");
        } else if (res.totalShieldedDose <= 0) {
            out.add(G + "结论：当前位置屏蔽后无有效核辐射入射，安全。");
        } else {
            out.add(Y + "结论：仍有屏蔽后入射剂量，增厚屏蔽或拉远距离。");
        }
        return out;
    }
}
