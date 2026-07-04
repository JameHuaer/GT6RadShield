package gt6radshield;

import net.minecraft.entity.player.EntityPlayerMP;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

/** 剂量计 HUD 的网络通道（服务端→客户端单向推送读数）。 */
public class NetworkHandler {

    public static SimpleNetworkWrapper CHANNEL;

    public static void init() {
        CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(GT6RadShield.MODID);
        CHANNEL.registerMessage(MessageDose.Handler.class, MessageDose.class, 0, Side.CLIENT);
    }

    public static void sendTo(MessageDose msg, EntityPlayerMP player) {
        CHANNEL.sendTo(msg, player);
    }
}
