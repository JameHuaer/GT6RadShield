package gt6radshield;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * 剂量计 HUD（仅客户端）：手持剂量计时，在屏幕左下角常显最近一次服务端推送的读数。
 * 数据由 {@link MessageDose} 经 {@link ClientProxy#onDose} 写入 {@link #latest}。
 * 注意：本类引用 net.minecraft.client.*，只能被客户端加载（ClientProxy 注册）。
 */
public class DosimeterHud {

    /** 最近一次服务端推送（Netty 线程写、渲染线程读；仅引用赋值，容忍轻微竞态）。 */
    public static volatile MessageDose latest;

    private static final int WHITE = 0xFFFFFF, GREEN = 0x55FF55, RED = 0xFF5555, YELLOW = 0xFFFF55;

    @SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.TEXT) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        ItemStack held = mc.thePlayer.getCurrentEquippedItem();
        if (held == null || held.getItem() != GT6RadShield.dosimeter) return;
        MessageDose d = latest;
        if (d == null) return;

        int x = 4;
        int y = event.resolution.getScaledHeight() - 48;

        mc.fontRenderer.drawStringWithShadow("☢ 辐射剂量计", x, y, YELLOW); // ☢ 辐射剂量计
        String bodyStr = d.body < 0 ? "未知" : (d.body + "/127"); // 未知
        mc.fontRenderer.drawStringWithShadow("体内 " + bodyStr, x, y + 10, d.body >= 25 ? RED : GREEN); // 体内
        mc.fontRenderer.drawStringWithShadow(
            "入射(屏蔽后) " + d.shieldedDose + "/s", // 入射(屏蔽后)
            x,
            y + 20,
            d.shieldedDose > 0 ? YELLOW : GREEN);
        String st = d.status == 2 ? "历史锁存·需 Radaway" // 历史锁存·需 Radaway
            : (d.status == 1 ? "仍有入射" : "安全"); // 仍有入射 / 安全
        int stc = d.status == 2 ? RED : (d.status == 1 ? YELLOW : GREEN);
        mc.fontRenderer.drawStringWithShadow("状态: " + st, x, y + 30, stc); // 状态:
    }
}
