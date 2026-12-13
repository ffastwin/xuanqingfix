package com.fufusuperba.xuanqingfix.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * 【主修复】让 PlaqueBlock 能在专用服务端完成类加载与校验。
 *
 * === 为什么只有 PlaqueBlock 崩溃 ===
 *
 * 玄青模组中有 4 个方块类引用了客户端专属类型：
 * PlaqueBlock、PremiumPlaqueBlock、DressingCsaeBlock、ShaoxingWineBlock。
 *
 * 后三者的客户端代码都位于 registerColorHandlers（SRG 名 m_92566_）方法内，
 * 且该方法标注了 @OnlyIn(Dist.CLIENT)。Forge 的 RuntimeDistCleaner
 * 在服务端加载这些类时会自动剥离受该注解保护的方法及其内部 lambda，
 * 因此客户端引用被干净地移除，类校验顺利通过。
 *
 * 而 PlaqueBlock 全类没有任何 @OnlyIn 注解（已用 javap -v 验证，注解数为 0）。
 * 它的 use 方法（SRG 名 m_6227_）中直接写有：
 *     Minecraft.getInstance().setScreen(new PlaqueEditScreen(pos, lines));
 * 这段代码在服务端依然留在字节码里。
 *
 * === 崩溃发生的精确时刻 ===
 *
 * 崩溃并不在 use 方法被执行时，而在 PlaqueBlock 被加载校验的瞬间：
 * JVM 校验 use 方法体时，必须确认 PlaqueEditScreen 可以赋值给
 * Minecraft.setScreen(Screen) 的参数类型，于是加载 PlaqueEditScreen，
 * 继而加载其父类 net/minecraft/client/gui/screens/Screen。
 * RuntimeDistCleaner 发现 Screen 标注了 @OnlyIn(CLIENT) 而当前是
 * DEDICATED_SERVER，直接抛出 RuntimeException。
 *
 * 这也解释了为什么"拦截 Supplier.get() 并替换成占位方块"虽然能阻止崩溃，
 * 但代价过高：匾额会在服务端退化成无碰撞、无 BlockEntity 的占位方块，
 * 而客户端仍渲染真正的匾额，两端方块行为不一致，
 * 世界中已放置匾额的 PlaqueTextBlockEntity 数据也会因方块类型不匹配而丢失。
 *
 * === 本方案的原理 ===
 *
 * 用 @Overwrite 在服务端把 use 方法体替换为不含任何客户端类型引用的等价实现。
 * 替换后 PlaqueBlock 的字节码不再提及 PlaqueEditScreen 与 Screen，
 * JVM 校验时无需加载它们，RuntimeDistCleaner 自然不会被触发。
 *
 * 服务端行为与原实现完全一致：原方法的 GUI 逻辑整个包在
 * if (level.isClientSide()) 分支内，服务端永远不会进入该分支，
 * 唯一实际执行的就是末尾的 return InteractionResult.sidedSuccess(...)，
 * 本实现原样保留了这一句。
 *
 * === 为什么客户端不受影响 ===
 *
 * 本 Mixin 在 mixins.xuanqingfix.json 的 "server" 数组中声明，
 * Mixin 只会将其应用到 DEDICATED_SERVER 环境。
 * 客户端加载的是未经修改的 PlaqueBlock，右键匾额打开编辑界面功能完整保留。
 *
 * === 关于 targets 与 remap ===
 *
 * 使用字符串形式的 targets 而非 value = PlaqueBlock.class，
 * 因为玄青模组不是本工程的编译期依赖，无法直接引用其类。
 *
 * PlaqueBlock 本身是模组类，类名不参与混淆，故 @Mixin 上设 remap = false；
 * 但被覆写的 use 是 Minecraft 的方法，运行时的 SRG 名为 m_6227_，
 * 因此 @Overwrite 上必须单独设 remap = true，
 * 由 Mixin 注解处理器生成 refmap 完成 use -> m_6227_ 的映射。
 */
@Mixin(targets = "net.mcreator.xuanqing.block.PlaqueBlock", remap = false)
public class PlaqueBlockServerMixin {

    /**
     * 服务端专用的 use 实现：保留原方法的实际服务端行为，剔除客户端类型引用。
     *
     * 方法签名必须与 PlaqueBlock.use 完全一致，@Overwrite 才能正确匹配并替换。
     *
     * @author FuFusuperBa
     * @reason PlaqueBlock 的 use 方法缺少 @OnlyIn(Dist.CLIENT) 保护，其字节码中的
     *         PlaqueEditScreen 引用会在专用服务端触发 RuntimeDistCleaner 抛出
     *         "invalid dist DEDICATED_SERVER" 导致模组加载失败。此处以不含客户端
     *         类型引用的等价实现覆写该方法，仅服务端生效，客户端行为不变。
     */
    @Overwrite(remap = false)
    public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos,
                                     Player player, InteractionHand hand, BlockHitResult hit) {
        // 原实现在服务端唯一会执行的语句，行为完全等价。
        // level.isClientSide 在服务端恒为 false，故返回 InteractionResult.PASS。
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
