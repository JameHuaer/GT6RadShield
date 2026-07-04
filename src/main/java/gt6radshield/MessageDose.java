package gt6radshield;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** 服务端→客户端的剂量读数包（供剂量计 HUD 显示）。 */
public class MessageDose implements IMessage {

    public int body; // 体内 mRadiation，-1=未知
    public int shieldedDose; // 每秒屏蔽后入射 mRadiation
    public int rawDose; // 每秒未屏蔽入射
    public int reactorCount; // 200 格盒内的产辐射反应堆数
    public int status; // 0=安全, 1=仍有入射, 2=历史锁存(屏蔽后0但体内≥25)

    public MessageDose() {}

    public MessageDose(int body, int shieldedDose, int rawDose, int reactorCount, int status) {
        this.body = body;
        this.shieldedDose = shieldedDose;
        this.rawDose = rawDose;
        this.reactorCount = reactorCount;
        this.status = status;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        body = buf.readInt();
        shieldedDose = buf.readInt();
        rawDose = buf.readInt();
        reactorCount = buf.readInt();
        status = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(body);
        buf.writeInt(shieldedDose);
        buf.writeInt(rawDose);
        buf.writeInt(reactorCount);
        buf.writeInt(status);
    }

    /** 客户端接收处理：转交代理（不直接引用客户端类，保证专用服务端可安全加载本类）。 */
    public static class Handler implements IMessageHandler<MessageDose, IMessage> {

        @Override
        public IMessage onMessage(MessageDose message, MessageContext ctx) {
            GT6RadShield.proxy.onDose(message);
            return null;
        }
    }
}
