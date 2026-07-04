package gt6radshield.mixins;

import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import gregtech.tileentity.energy.reactors.MultiTileEntityReactorCore1x1;
import gregtech.tileentity.energy.reactors.MultiTileEntityReactorCore2x2;
import gt6radshield.TakeoverHook;

/**
 * v2 接管式：拦截 GT6 反应堆施加辐射的调用点，改为经屏蔽射线后再施加（{@link TakeoverHook}）。
 * 目标 Core2x2/Core1x1 的 onServerTickPost(boolean) 里两处 UT.Entities.applyRadioactivity——
 * 常规(%20==10) 与 熔毁(每tick/500盒/×2) 通吃。GT6 类/方法非混淆 → remap=false。
 *
 * 刻意不 @Shadow 任何原版成员：Mixin 的 shadow 字段在 RFG 重混淆下拿不到 SRG 名（refmap 为空 →
 * 运行时 NoSuchField）。改把 this 转成 TileEntity 交给普通类 {@link TakeoverHook} 读坐标/世界——
 * 普通 mod 类的原版字段访问由 RFG 正常重混淆、FML 运行时 SRG→notch，稳。
 */
@Mixin({ MultiTileEntityReactorCore2x2.class, MultiTileEntityReactorCore1x1.class })
public abstract class MixinReactorCore {

    @Redirect(
        method = "onServerTickPost(Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lgregapi/util/UT$Entities;applyRadioactivity(Lnet/minecraft/entity/Entity;II)Z"),
        remap = false)
    private boolean gt6radshield$shield(Entity aEntity, int aLevel, int aStrength) {
        return TakeoverHook.shieldedApply((TileEntity) (Object) this, aEntity, aLevel, aStrength);
    }
}
