package com.rsaudio.util;

import com.rsaudio.block.BlockHuangPoster;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumHand;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

/**
 * 让<b>斧头潜行右键</b>能打到纪念挂画上 —— 只做这一件事。
 *
 * <h3>为什么需要这个类（和 {@link CurtainToolHandler} 是同一个坑）</h3>
 * 1.12.2 原版 {@code PlayerControllerMP#processRightClickBlock}：
 * <pre>
 *   boolean bypass = held.doesSneakBypassUse(world, pos, player);   // 空手 true，工具 false
 *   if (!player.isSneaking() || bypass || event.getUseBlock() == ALLOW)
 *       block.onBlockActivated(...);
 * </pre>
 * 斧头是 {@code ItemTool}，{@code doesSneakBypassUse} 走 {@code Item} 默认实现（false）。
 * 所以<b>只要潜行</b>，挂画就收不到 {@code onBlockActivated} ——
 * "潜行 + 斧头 = 打开自定义图片界面"的入口压根不会被调用。
 * 只有把 {@code useBlock} 显式设成 ALLOW 才能放行。
 *
 * <h3>★ 两个必须记住的写法</h3>
 * <ul>
 *   <li><b>不能 {@code setCanceled(true)}</b>：事件一 cancel，原版当场 return，
 *       连 {@code onBlockActivated} 都不会走到。</li>
 *   <li><b>只处理潜行 + 斧头</b>：不潜行时原版本来就会调用 {@code onBlockActivated}
 *       （翻页靠的就是那条），这里插手反而容易把动作吃掉。</li>
 * </ul>
 *
 * <h3>不挂 {@code @Mod.EventBusSubscriber}</h3>
 * 与 {@link CurtainToolHandler} 同理，由 {@code RsAudio#preInit} 显式注册。
 */
public final class HuangPosterAxeHandler {

    private HuangPosterAxeHandler() {
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != EnumHand.MAIN_HAND) {
            return;
        }
        EntityPlayer player = event.getEntityPlayer();
        if (player == null || !player.isSneaking()) {
            return;
        }
        if (!BlockHuangPoster.isAxe(player.getHeldItem(EnumHand.MAIN_HAND))) {
            return;
        }
        Block block = player.world.getBlockState(event.getPos()).getBlock();
        if (block instanceof BlockHuangPoster) {
            // 把这次右键交还给挂画自己（它去开自定义图片界面），但不 cancel 事件
            event.setUseBlock(Event.Result.ALLOW);
        }
    }
}
