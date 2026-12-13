package com.fufusuperba.xuanqingfix.mixin;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 备选方案 B：直接跳过 XuanqingModBlocks 的静态初始化。
 * 
 * 如果方案 A（拦截 DeferredRegister.register）因 Forge 版本差异不生效，
 * 使用此方案。在 mixins.xuanqingfix.json 中替换 XuanqingModBlocksMixin 为本类。
 * 
 * 后果：服务端将完全没有玄青模组的方块。玩家放置的玄青方块会变成空气，但服务器不会崩溃。
 */
// @Mixin(targets = "net.mcreator.xuanqing.init.XuanqingModBlocks", remap = false)
// 注释掉是因为方案 A 优先。如需启用，取消注释本行并更新 mixins.xuanqingfix.json
public class XuanqingModBlocksClinitMixin {

    // @Inject(method = "<clinit>", at = @At("HEAD"), cancellable = true, require = 0)
    private static void skipStaticInitOnServer(CallbackInfo ci) {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            System.out.println("[XuanqingFix] Skipping XuanqingModBlocks <clinit> on dedicated server");
            ci.cancel();
        }
    }
}
