package com.fufusuperba.xuanqingfix.mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.RegisterEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Supplier;

/**
 * 拦截 RegisterEvent.register() 中真正执行的 Supplier.get() 调用。
 *
 * === 崩溃机理（由服务端日志与字节码反编译确认）===
 *
 * 玄青模组的 net.mcreator.xuanqing.block.PlaqueBlock 在其 use 方法（SRG 名 m_6227_）
 * 中直接引用了客户端专属类 PlaqueEditScreen / Minecraft / Screen，
 * 但整个类没有 @OnlyIn(Dist.CLIENT) 保护。
 *
 * 服务端注册方块时执行 XuanqingModBlocks.lambda$static$88 -> new PlaqueBlock()，
 * JVM 在校验 PlaqueBlock 字节码、检查 PlaqueEditScreen 是否可赋给 Screen 参数时，
 * 必须加载 net/minecraft/client/gui/screens/Screen。
 * Forge 的 RuntimeDistCleaner 检测到该类标注了 @OnlyIn(CLIENT)，
 * 直接抛出 RuntimeException: "Attempted to load class ... for invalid dist DEDICATED_SERVER"。
 *
 * === 为什么之前注入 DeferredRegister.addEntries 无效 ===
 *
 * addEntries 第 386 行的源码是：
 *     event.register(this.registryKey, e.getKey().getId(), () -> e.getValue().get());
 * 其中 () -> e.getValue().get() 被编译进合成方法 lambda$addEntries$1，
 * addEntries 方法体内并不存在 Supplier.get() 的 INVOKE 指令，
 * 因此原注入点永远匹配不到，配合 require = 0 静默跳过，表现为"毫无效果"。
 *
 * 真正的调用链是：
 *     addEntries -> RegisterEvent.register(第 59/61 行 valueSupplier.get())
 *                -> DeferredRegister.lambda$addEntries$1
 *                -> XuanqingModBlocks.lambda$static$88 -> new PlaqueBlock()  [崩溃]
 *
 * 本 Mixin 注入到 RegisterEvent.register，即 Supplier.get() 唯一真实的执行位置。
 *
 * === 副作用说明 ===
 *
 * 服务端上无法安全构造的方块/物品会被替换为占位对象，注册名保持不变，
 * 因此客户端与服务端的注册表名称仍然一致，不会引发注册表同步失败。
 * 代价是这些方块在服务端失去原有行为（例如匾额不再保存文字数据）。
 * 客户端加载的是未经修改的玄青模组，功能完全正常。
 */
@Mixin(value = RegisterEvent.class, remap = false)
public class XuanqingModBlocksMixin {

    /**
     * 兜底逻辑仅作用于该命名空间，即玄青模组的 modId。
     */
    private static final String TARGET_NAMESPACE = "xuanqing";

    /**
     * 重定向 RegisterEvent.register(ResourceKey, ResourceLocation, Supplier) 内的两处
     * Supplier.get() 调用（第 59 行 ForgeRegistry 分支与第 61 行 vanillaRegistry 分支）。
     *
     * 注意：RegisterEvent 还有另一个重载 register(ResourceKey, Consumer)，
     * 其中不含 Supplier.get()，故此处必须用完整描述符精确锁定目标重载，
     * 避免注入点匹配失败。
     *
     * 处理器除被重定向调用的参数外，额外接收宿主方法的全部参数，
     * 用于判断当前注册表类型、构造类型正确的占位对象。
     *
     * target context 的组成规则（Mixin @Redirect 语义）：
     * 被重定向调用的参数在前，宿主方法的参数在后。
     *
     * 重要：处理器必须是【实例方法】而非静态方法。
     * RegisterEvent.register 是实例方法，Mixin 的 Injector.checkTargetModifiers
     * 会拒绝"静态处理器注入实例目标"，抛出
     *   InvalidInjectionException: 'static' modifier of handler method does not match target
     * 且该异常发生在 BuiltInRegistries.<clinit> 引导阶段，会直接导致整个服务端启动失败。
     *
     * 作为实例方法，宿主 RegisterEvent 实例即 this，无需再作为参数列出；
     * 宿主方法的参数作为尾部 context 追加，此处只取前两个（registryKey、name），
     * 省略尾部的 valueSupplier 是允许的。
     *
     * require = 0：本 Redirect 只是兜底，主修复是 PlaqueBlockServerMixin。
     * 若未来 Forge 改动 register 的签名导致此处匹配失败，
     * 允许其静默跳过而不是让整个服务端在引导阶段崩溃。
     */
    @Redirect(
        method = "register(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/resources/ResourceLocation;Ljava/util/function/Supplier;)V",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"
        ),
        require = 0
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Object xuanqingfix$safeSupplierGet(
            Supplier<?> original,
            ResourceKey<?> registryKey,
            ResourceLocation name) {

        // 客户端不存在该问题，完全放行，不做任何干预
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER) {
            return original.get();
        }

        try {
            return original.get();
        } catch (Throwable e) {
            if (!isClientClassError(e)) {
                // 与客户端类加载无关的异常照常抛出，避免掩盖真实问题
                throw asRuntime(e);
            }

            // 作用域收窄：本兜底只服务于玄青模组。
            //
            // RegisterEvent.register 是所有模组共用的注册入口，
            // 若不限制命名空间，任何模组的客户端类加载错误都会被本逻辑
            // 静默替换成占位方块/物品，从而掩盖真实问题，
            // 并可能让服务端注册出与客户端行为不符的方块。
            // 其他模组的此类错误应当照常抛出、由其自身负责修复。
            if (!TARGET_NAMESPACE.equals(name.getNamespace())) {
                System.err.println("[XuanqingFix] Client-only class error while registering '"
                        + name + "' (namespace is not '" + TARGET_NAMESPACE + "'), not intervening.");
                throw asRuntime(e);
            }

            Object dummy = createPlaceholder(registryKey);
            if (dummy == null) {
                // 无法为该注册表类型构造安全占位对象时，明确报错而非静默破坏注册表
                System.err.println("[XuanqingFix] Client-only class error while registering '"
                        + name + "' into registry " + registryKey.location()
                        + ", but no placeholder is available for this registry type. Aborting.");
                throw asRuntime(e);
            }

            System.err.println("[XuanqingFix] Replaced unsafe entry '" + name
                    + "' in registry " + registryKey.location()
                    + " with a placeholder. Cause: " + rootMessage(e));
            return dummy;
        }
    }

    /**
     * 判断异常链中是否存在 Forge 运行时侧清理器抛出的客户端类加载错误。
     */
    private static boolean isClientClassError(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            String msg = c.getMessage();
            if (msg == null) {
                continue;
            }
            if (msg.contains("invalid dist DEDICATED_SERVER")
                    || msg.contains("net/minecraft/client")
                    || msg.contains("net.minecraft.client")
                    || msg.contains("com/mojang/blaze3d")
                    || msg.contains("com.mojang.blaze3d")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按注册表类型构造占位对象。类型必须与注册表匹配，
     * 否则后续注册环节会抛出 ClassCastException。
     *
     * 返回 null 表示当前注册表类型没有安全的占位实现。
     */
    private static Object createPlaceholder(ResourceKey<?> registryKey) {
        if (Registries.BLOCK.equals(registryKey)) {
            return new Block(BlockBehaviour.Properties.of()
                    .noCollission()
                    .noLootTable()
                    .strength(0.0F));
        }
        if (Registries.ITEM.equals(registryKey)) {
            return new Item(new Item.Properties());
        }
        return null;
    }

    private static RuntimeException asRuntime(Throwable e) {
        return e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException(e);
    }

    private static String rootMessage(Throwable e) {
        Throwable c = e;
        while (c.getCause() != null) {
            c = c.getCause();
        }
        return c.getClass().getName() + ": " + c.getMessage();
    }
}
