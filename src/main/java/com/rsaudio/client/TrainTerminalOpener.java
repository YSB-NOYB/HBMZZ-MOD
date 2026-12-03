package com.rsaudio.client;

import com.rsaudio.entity.EntityTrain;
import com.rsaudio.network.PacketHandler;
import com.rsaudio.network.PacketTrainAction;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.Event;

/**
 * 右键打开车厢控制终端 —— 只活在客户端。
 *
 * <h3>★ 为什么不能只靠 {@code EntityTrain.processInitialInteract}</h3>
 * 那个方法是"右键<b>实体</b>"才走得到的。可人坐进车厢之后，视线从车厢内部
 * 往外看：射线要么打空（{@code RightClickEmpty}），要么打在车厢底板下面的
 * 轨道/月台方块上（{@code RightClickBlock}）—— <b>根本打不到车头那个实体</b>。
 * 只在实体交互里开界面，玩家的体感就是"右键没反应"。
 *
 * <h3>做法</h3>
 * 客户端在两种右键上都判一次"我是不是正坐在这台车上"，是就发一个
 * {@link PacketTrainAction#ACT_OPEN}。服务端还会再验一次"你人在不在车上"，
 * 所以这里宽松一点没有安全问题。
 * <p>
 * ★ 打方块那一路要 {@code cancel}：否则右键会去挖/放方块，人在车上点一下就
 * 在车厢地板上放了个方块（车厢是纯渲染的，那些方块会掉在半空）。
 */
public class TrainTerminalOpener {

    /** 同一个 tick 里两种右键事件可能都来，只发一次 */
    private boolean sentThisTick;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            sentThisTick = false;
        }
    }

    @SubscribeEvent
    public void onRightClickEmpty(PlayerInteractEvent.RightClickEmpty event) {
        openIfRiding(event.getEntityPlayer());
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        EntityPlayer player = event.getEntityPlayer();
        if (player == null || !player.world.isRemote) {
            return;
        }
        if (!(player.getRidingEntity() instanceof EntityTrain)
                && !(player.getRidingEntity() == null && isInsideAnyTrain(player))) {
            return;
        }
        if (player.isSneaking()) {
            // 潜行右键仍然是"看车况"，别抢它
            return;
        }
        if (openIfRiding(player)) {
            event.setCanceled(true);
            event.setUseBlock(Event.Result.DENY);
            event.setUseItem(Event.Result.DENY);
        }
    }

    private static boolean isInsideAnyTrain(EntityPlayer player) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) {
            return false;
        }
        for (Entity e : mc.world.loadedEntityList) {
            if (e instanceof EntityTrain && ((EntityTrain) e).isInsideCabin(player)) {
                return true;
            }
        }
        return false;
    }

    private boolean openIfRiding(EntityPlayer player) {
        if (player == null || !player.world.isRemote || sentThisTick) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null) {
            return false;
        }
        EntityTrain train = null;
        Entity riding = player.getRidingEntity();
        if (riding instanceof EntityTrain) {
            train = (EntityTrain) riding;
        } else if (riding == null) {
            // 走进车厢、但还没被挂上车（比如车满了）：人站在车厢里也该能开终端。
            // 服务端会用同一个 isInsideCabin 再验一次，所以这里只需要找到"我在这台车里"。
            for (Entity e : mc.world.loadedEntityList) {
                if (e instanceof EntityTrain && ((EntityTrain) e).isInsideCabin(player)) {
                    train = (EntityTrain) e;
                    break;
                }
            }
        }
        if (train == null) {
            return false;
        }
        sentThisTick = true;
        PacketHandler.INSTANCE.sendToServer(new PacketTrainAction(
                train.getEntityId(), PacketTrainAction.ACT_OPEN, 0));
        return true;
    }
}
