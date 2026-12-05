package com.rsaudio.client;

import com.rsaudio.RsAudio;
import com.rsaudio.entity.EntityTrain;
import com.rsaudio.train.TrainSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;

/**
 * 列车诊断：每 2 秒打一行，把"车在哪 / 画没画 / 被没被剔除 / 人在哪 / 门开没开"
 * 一次性写进日志。
 * <p>
 * ★ 这套东西是给"看不见车 / 不开门 / 被甩掉"这三类症状做定位用的。
 *   前几轮都是靠猜，改一版试一版，猜错的代价是好几轮构建。
 *   现在把判断依据全打出来：一次日志就能分清是<b>剔除</b>、<b>矩阵算错</b>、
 *   还是<b>状态没同步</b>。
 */
public final class TrainDebug {

    /** 渲染器最后一次进入 doRender 的时刻（客户端游戏时间） */
    public static long lastRenderTick = -1L;
    /** 渲染器累计画了多少帧 */
    public static long renderFrames = 0L;
    /** 最近一次随车搬运的位移（格） */
    public static double lastCarryDx;
    public static double lastCarryDy;
    public static double lastCarryDz;
    /** 最近一次搬运时玩家是否被判定为"在车厢里" */
    public static boolean lastInside;

    private static int counter;
    private static long lastFrames;

    private TrainDebug() {
    }

    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (++counter < 40) {
            return;
        }
        counter = 0;
        EntityPlayer player = mc.player;
        for (Entity e : mc.world.loadedEntityList) {
            if (!(e instanceof EntityTrain)) {
                continue;
            }
            EntityTrain train = (EntityTrain) e;
            double d2 = train.getDistanceSq(player);
            if (d2 > 256.0D) {
                continue;
            }
            int[] st = ClientTrainState.get(train.getEntityId());
            float[] poses = ClientTrainState.poses(train.getEntityId());
            AxisAlignedBB box = train.getEntityBoundingBox();
            StringBuilder sb = new StringBuilder();
            sb.append("[列车诊断] #").append(train.getEntityId())
                    .append(" 玩家距车 ").append(String.format("%.1f", Math.sqrt(d2)))
                    .append(" 渲染帧 ").append(renderFrames)
                    .append(" 末次渲染t ").append(lastRenderTick)
                    .append(" 渲染帧增 ").append(renderFrames - lastFrames)
                    .append(" 盒子 ").append(box)
                    .append(" 车 ").append(String.format("%.2f,%.2f,%.2f",
                            train.posX, train.posY, train.posZ))
                    .append(" 玩家 ").append(String.format("%.2f,%.2f,%.2f",
                            player.posX, player.posY, player.posZ))
                    .append(" 相位 ").append(st == null ? -1 : ClientTrainState.phase(st))
                    .append(" 车厢数 ").append(st == null ? -1 : ClientTrainState.cars(st))
                    .append(" 位姿 ").append(poses == null ? -1 : poses.length / 4);
            if (poses != null && poses.length >= 4) {
                sb.append(" 1号车位 ").append(String.format("%.2f,%.2f,%.2f yaw%.1f",
                        poses[0], poses[1], poses[2], poses[3]));
            }
            double[] loc = train.cabinLocal(player.posX, player.posY, player.posZ, false);
            sb.append(" 局部 ").append(loc == null ? "null"
                    : String.format("%.2f,%.2f 车%d", loc[0], loc[2], (int) loc[3]));
            sb.append(" 在车内 ").append(lastInside)
                    .append(" 搬运位移 ").append(String.format("%.3f,%.3f,%.3f",
                            lastCarryDx, lastCarryDy, lastCarryDz));
            RsAudio.log("%s", sb.toString());
            lastFrames = renderFrames;
        }
    }
}
