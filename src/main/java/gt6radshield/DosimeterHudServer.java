package gt6radshield;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregapi.data.CS;
import gregapi.player.EntityFoodTracker;

/**
 * 剂量计 HUD 的服务端推送器：每 {@link ShieldConfig#hudUpdateInterval} tick，向所有手持剂量计的
 * 在线玩家发送 {@link MessageDose}（当前位置屏蔽后入射 + 体内辐射 + 状态）。全服务端逻辑，无客户端引用。
 */
public class DosimeterHudServer {

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !ShieldConfig.enabled) return;
        if (CS.SERVER_TIME % ShieldConfig.hudUpdateInterval != 0) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null) return;

        for (Object o : server.getConfigurationManager().playerEntityList) {
            if (!(o instanceof EntityPlayerMP)) continue;
            EntityPlayerMP p = (EntityPlayerMP) o;
            ItemStack held = p.getCurrentEquippedItem();
            if (held == null || held.getItem() != GT6RadShield.dosimeter) continue;

            RadCalc.Result res = RadCalc
                .at(p.worldObj, p.posX, p.posY, p.posZ, p.posX, p.posY + p.getEyeHeight(), p.posZ);
            int body = -1;
            EntityFoodTracker t = EntityFoodTracker.get(p);
            if (t != null) body = (int) RadiationCompensator.readRadiation(t);
            int status = res.totalShieldedDose > 0 ? 1 : (body >= 25 ? 2 : 0);

            NetworkHandler.sendTo(
                new MessageDose(
                    body,
                    clamp(res.totalShieldedDose),
                    clamp(res.totalRawDose),
                    res.reactors.size(),
                    status),
                p);
        }
    }

    private static int clamp(long v) {
        return v > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) v;
    }
}
