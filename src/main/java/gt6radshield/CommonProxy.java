package gt6radshield;

/**
 * 公共代理（服务端加载此类）。客户端专属逻辑（HUD 渲染）在 {@link ClientProxy} 覆写，
 * 从而任何 net.minecraft.client.* 引用都不会被专用服务端加载。
 */
public class CommonProxy {

    public void preInit() {}

    public void init() {}

    /** 收到服务端剂量包：服务端无操作；{@link ClientProxy} 覆写以刷新 HUD。 */
    public void onDose(MessageDose msg) {}
}
