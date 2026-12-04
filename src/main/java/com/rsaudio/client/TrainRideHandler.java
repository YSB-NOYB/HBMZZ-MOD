package com.rsaudio.client;

import com.rsaudio.entity.EntityTrain;
import com.rsaudio.train.TrainSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * 车厢碰撞的客户端部分：把站在车里的人<b>跟着车搬</b>，并且像墙一样夹住。
 *
 * <h3>★ 为什么放在客户端</h3>
 * 服务端每 tick 对玩家 {@code setPositionAndUpdate} 会被客户端当成"服务器把我拽回去"，
 * 表现是橡皮筋、走路一顿一顿。玩家的位置本来就是客户端权威的，
 * 正确的做法是客户端自己算：车走多少，人跟着走多少；要撞墙就地夹住。
 * 服务端只保留"偏得太离谱时兜底"（见 {@code EntityTrain.carryWalkers}）。
 *
 * <h3>这不是方块碰撞，是等效碰撞</h3>
 * 1.12 里方块只能待在整格上；要让列车平滑移动（像矿车），车厢就只能是实体 + 渲染。
 * 所以车厢的"硬碰撞"是这里每 tick 做的几何夹取：
 * <ul>
 *   <li>地板：人的脚永远钉在车底板上（不会掉下去）；</li>
 *   <li>侧墙/端墙：局部坐标夹在车厢内壁以内；</li>
 *   <li>车门：门开着且人正对门洞时不夹，可以走出去。</li>
 * </ul>
 */
public class TrainRideHandler {

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null || player.isDead || player.isSpectator()) {
            return;
        }
        for (Entity entity : mc.world.loadedEntityList) {
            if (!(entity instanceof EntityTrain)) {
                continue;
            }
            EntityTrain train = (EntityTrain) entity;
            if (!train.isInsideCabin(player)) {
                continue;
            }
            carry(mc, train, player);
            return;
        }
    }

    private static void carry(Minecraft mc, EntityTrain train, EntityPlayer player) {
        double dx = train.posX - train.prevPosX;
        double dy = train.posY - train.prevPosY;
        double dz = train.posZ - train.prevPosZ;
        double nx = player.posX + dx;
        double ny = player.posY + dy;
        double nz = player.posZ + dz;
        double[] loc = train.cabinLocal(nx, ny, nz, false);
        if (loc == null) {
            // 已经跨出车厢（从开着的门走出去）：把这 tick 的位移补上就放手
            player.setPosition(nx, ny, nz);
            return;
        }
        int car = (int) loc[3];
        double halfW = train.getCarW() * 0.5D - 0.28D;
        double halfL = train.getCarLen() * 0.5D - 0.28D;
        double center = -car * (double) train.getPitch();
        boolean atDoor = train.isDoorOpen()
                && Math.abs(loc[2] - center) <= 0.78D
                && Math.abs(loc[0]) >= halfW - 0.02D;
        double lx = loc[0];
        double lz = loc[2];
        if (!atDoor) {
            lx = clamp(lx, -halfW, halfW);
            lz = clamp(lz, center - halfL, center + halfL);
        }
        double rad = Math.toRadians(train.rotationYaw);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double wx = train.posX + lx * cos - lz * sin;
        double wz = train.posZ + lx * sin + lz * cos;
        double wy = train.posY + TrainSpec.CAR_FLOOR_Y;
        player.setPosition(wx, wy, wz);
        if (player.motionY < 0.0D) {
            player.motionY = 0.0D;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
