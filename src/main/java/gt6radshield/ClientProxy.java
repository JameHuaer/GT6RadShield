package gt6radshield;

import net.minecraftforge.common.MinecraftForge;

/**
 * 客户端代理（仅客户端加载）。注册 HUD 渲染监听，并把收到的剂量包交给 {@link DosimeterHud}。
 */
public class ClientProxy extends CommonProxy {

    @Override
    public void init() {
        MinecraftForge.EVENT_BUS.register(new DosimeterHud()); // RenderGameOverlayEvent 走 Forge 总线
        MinecraftForge.EVENT_BUS.register(new TooltipHandler()); // ItemTooltipEvent 也走 Forge 总线
    }

    @Override
    public void onDose(MessageDose msg) {
        DosimeterHud.latest = msg; // 引用写入原子；渲染线程读取，容忍轻微竞态
    }
}
