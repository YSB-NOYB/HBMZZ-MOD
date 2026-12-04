package com.rsaudio.client;

import com.rsaudio.entity.EntityTrain;
import com.rsaudio.train.TrainSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 车厢碰撞：<b>复合碰撞箱</b>（地板 / 四壁 / 门楣 / 车顶），不是一个包住整节车的大方块。
 *
 * <h3>为什么不用实体自带的 bounding box</h3>
 * 1.12 的实体只有<b>一个</b>轴对齐盒子，而车厢是空心的、侧面还有门洞。
 * 一个盒子要么把门堵死，要么整节车穿模。这里按车厢真实几何列出一组盒子，
 * 每 tick 对玩家做"推出"（沿最小穿透轴），于是：
 * <ul>
 *   <li>地板能站（脚被推到车底板上，onGround=true）；</li>
 *   <li>侧壁/端墙/车顶挡人，门洞那段只有门关着时才是实体；</li>
 *   <li>从外面也撞不进去，从开着的门可以正常走进走出。</li>
 * </ul>
 *
 * <h3>★ 只对 90° 倍数朝向有效</h3>
 * 轨道是轴对齐的，车头 yaw 只会是 0/90/180/270，所以局部盒子旋转后仍是轴对齐盒子。
 * 如果以后支持任意角度轨道，这里必须换成 OBB 相交。
 *
 * <h3>为什么在客户端做</h3>
 * 服务端每 tick 传送玩家会变成橡皮筋；玩家的位置本来就是客户端权威的，
 * 客户端本地解算碰撞、把最终位置发给服务端即可。服务端只做大幅偏移的兜底。
 */
public class TrainRideHandler {

    /** 每 tick 最多迭代几次推出（角落会同时压到两个盒子） */
    private static final int PASSES = 3;

    /** 每台车上一次出现时的位置，用来算这一 tick 车走了多少 */
    private static final java.util.Map<Integer, double[]> LAST_POS =
            new java.util.HashMap<Integer, double[]>();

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
            if (train.getDistanceSq(player) > 64.0D * 64.0D) {
                continue;
            }
            if (train.isInsideCabin(player) && !inDoorway(train, player)) {
                // 随车搬运：位移由**我们自己记的上一次车在哪**算出来。
                // ★ 不能用 train.posX - train.prevPosX：实体位置包到达时 prev 常常
                //   就等于 pos（服务端每 tick 推一次），差值恒为 0 ——
                //   车走了，人没动，地板从脚下抽走，人直接摔下去。
                double[] last = LAST_POS.get(Integer.valueOf(train.getEntityId()));
                double dx = 0.0D;
                double dy = 0.0D;
                double dz = 0.0D;
                if (last != null) {
                    dx = train.posX - last[0];
                    dy = train.posY - last[1];
                    dz = train.posZ - last[2];
                    // 车被瞬移（换线/传送）时不要把人一起甩出去
                    if (dx * dx + dy * dy + dz * dz > 64.0D) {
                        dx = 0.0D;
                        dy = 0.0D;
                        dz = 0.0D;
                    }
                }
                LAST_POS.put(Integer.valueOf(train.getEntityId()),
                        new double[] { train.posX, train.posY, train.posZ });
                if (dx * dx + dy * dy + dz * dz > 1.0e-10D) {
                    player.setPosition(player.posX + dx, player.posY + dy, player.posZ + dz);
                }
            } else {
                LAST_POS.put(Integer.valueOf(train.getEntityId()),
                        new double[] { train.posX, train.posY, train.posZ });
            }
            resolve(train, player);
        }
    }

    /**
     * 人是不是正站在门洞那一段。
     * <p>
     * ★ 这一段不参与"随车搬运"：门开着的时候站在门口的人是在上下车，
     *   车一动就把他拽走，正是玩家说的"自动拉人的车厢"。
     */
    private static boolean inDoorway(EntityTrain train, EntityPlayer player) {
        if (!train.isDoorOpen()) {
            return false;
        }
        double[] loc = train.cabinLocal(player.posX, player.posY, player.posZ, false);
        if (loc == null) {
            return false;
        }
        int car = (int) loc[3];
        double center = -car * (double) train.getPitch();
        return Math.abs(loc[2] - center) <= 0.80D
                && Math.abs(loc[0]) >= train.getCarW() * 0.5D - 0.45D;
    }

    /** 把玩家从车厢的所有实体面里推出去 */
    private static void resolve(EntityTrain train, EntityPlayer player) {
        List<AxisAlignedBB> boxes = collisionBoxes(train);
        for (int pass = 0; pass < PASSES; pass++) {
            boolean moved = false;
            AxisAlignedBB pb = player.getEntityBoundingBox();
            for (AxisAlignedBB box : boxes) {
                if (box.maxX <= pb.minX || box.minX >= pb.maxX
                        || box.maxY <= pb.minY || box.minY >= pb.maxY
                        || box.maxZ <= pb.minZ || box.minZ >= pb.maxZ) {
                    continue;
                }
                double pushRight = box.maxX - pb.minX;
                double pushLeft = pb.maxX - box.minX;
                double pushUp = box.maxY - pb.minY;
                double pushDown = pb.maxY - box.minY;
                double pushBack = box.maxZ - pb.minZ;
                double pushFront = pb.maxZ - box.minZ;
                double best = pushRight;
                int axis = 0;
                int sign = 1;
                if (pushLeft < best) { best = pushLeft; axis = 0; sign = -1; }
                if (pushUp < best) { best = pushUp; axis = 1; sign = 1; }
                if (pushDown < best) { best = pushDown; axis = 1; sign = -1; }
                if (pushBack < best) { best = pushBack; axis = 2; sign = 1; }
                if (pushFront < best) { best = pushFront; axis = 2; sign = -1; }
                // 沿最小穿透方向推出 1 毫米余量，避免贴面抖动
                double eps = 0.001D;
                double dx = axis == 0 ? sign * (best + eps) : 0.0D;
                double dy = axis == 1 ? sign * (best + eps) : 0.0D;
                double dz = axis == 2 ? sign * (best + eps) : 0.0D;
                player.setPosition(player.posX + dx, player.posY + dy, player.posZ + dz);
                if (axis == 1 && sign > 0) {
                    player.onGround = true;
                    player.motionY = 0.0D;
                }
                moved = true;
                pb = player.getEntityBoundingBox();
            }
            if (!moved) {
                return;
            }
        }
    }

    /**
     * 一列车的所有碰撞面（世界坐标 AABB）。
     * <p>
     * ★ 必须按<b>每节车自己的轨道位姿</b>生成，不能"车头位置 + 直线往后排" ——
     * 过弯时后者会把碰撞箱留在弯道外侧的空气里：玩家撞到看不见的墙，
     * 而真正的车厢能穿过去（2026-12-04 "站在旁边被空气挡住" 就是这个）。
     * 位姿和渲染用的是同一份 {@code ClientTrainState.poses}。
     */
    private static List<AxisAlignedBB> collisionBoxes(EntityTrain train) {
        List<AxisAlignedBB> out = new ArrayList<AxisAlignedBB>();
        int[] state = ClientTrainState.get(train.getEntityId());
        // ★ 取"同步读数"和"实体自身内核"的较小值：读数包可能比实体晚到，
        //   按大的那边生成会凭空多出几节不存在的车厢 —— 玩家撞到的就是"空气车厢"。
        int cars = state != null ? ClientTrainState.cars(state) : train.getCore().cars();
        cars = Math.min(cars, train.getCore().cars());
        double hw = train.getCarW() * 0.5D;
        double hl = train.getCarLen() * 0.5D;
        double floor = TrainSpec.CAR_FLOOR_Y;
        double top = TrainSpec.CAR_Y0 + TrainSpec.CAR_H;
        // ★ 0.30 不是随便写的：玩家走路约 0.22 格/刻、下落可以更快，
        //   墙比这薄就会被"一 tick 穿过去"（隧道效应）。
        double th = 0.30D;
        double floorTh = 0.40D;
        double doorHalf = 0.72D;
        double doorTop = floor + 2.10D;

        // 车头：没有车门，两侧是整面墙（驾驶室）
        addCar(out, train, train.posX, train.posY, train.posZ, train.rotationYaw,
                hw, hl, floor, top, th, floorTh, doorHalf, doorTop, false, false);

        float[] poses = ClientTrainState.poses(train.getEntityId());
        for (int i = 1; i <= cars; i++) {
            int o = (i - 1) * 4;
            boolean hasPose = poses != null && poses.length >= o + 4;
            double cx;
            double cy;
            double cz;
            float yaw;
            if (hasPose) {
                cx = poses[o];
                cy = poses[o + 1];
                cz = poses[o + 2];
                yaw = poses[o + 3];
            } else {
                // ★ 没有位姿 = 这节车厢此刻不在轨道上（弯道太长/线路断了）。
                //   绝不能退回"车头直线往后排"——那正是"乱跑的车厢"的来源：
                //   玩家会撞到一个悬在半空的箱子。这一节直接不生成碰撞面。
                continue;
            }
            addCar(out, train, cx, cy, cz, yaw, hw, hl, floor, top, th, floorTh,
                    doorHalf, doorTop, true, train.isDoorOpen());
        }
        return out;
    }

    /** 一节车的盒子（局部 -> 世界） */
    private static void addCar(List<AxisAlignedBB> out, EntityTrain train,
                               double cx, double cy, double cz, float yaw,
                               double hw, double hl, double floor, double top,
                               double th, double floorTh, double doorHalf, double doorTop,
                               boolean hasDoor, boolean doorOpen) {
        // 地板 / 车顶
        out.add(worldBox(cx, cy, cz, yaw, -hw, floor - floorTh, -hl, hw, floor, hl));
        out.add(worldBox(cx, cy, cz, yaw, -hw, top, -hl, hw, top + th, hl));
        // 两端墙
        out.add(worldBox(cx, cy, cz, yaw, -hw, floor, -hl, hw, top, -hl + th));
        out.add(worldBox(cx, cy, cz, yaw, -hw, floor, hl - th, hw, top, hl));
        // 两侧
        for (int s = -1; s <= 1; s += 2) {
            double xOuter = s * hw;
            double xInner = s * (hw - th);
            double xa = Math.min(xOuter, xInner);
            double xb = Math.max(xOuter, xInner);
            if (!hasDoor) {
                out.add(worldBox(cx, cy, cz, yaw, xa, floor, -hl, xb, top, hl));
                continue;
            }
            out.add(worldBox(cx, cy, cz, yaw, xa, floor, -hl, xb, top, -doorHalf));
            out.add(worldBox(cx, cy, cz, yaw, xa, floor, doorHalf, xb, top, hl));
            out.add(worldBox(cx, cy, cz, yaw, xa, doorTop, -doorHalf, xb, top, doorHalf));
            if (!doorOpen) {
                out.add(worldBox(cx, cy, cz, yaw, xa, floor, -doorHalf, xb, doorTop, doorHalf));
            }
        }
    }

    /** 车厢局部盒子 -> 世界 AABB（yaw 只会是 90° 倍数，旋转后仍是轴对齐） */
    private static AxisAlignedBB worldBox(double cx, double cy, double cz, float yaw,
                                          double x0, double y0, double z0,
                                          double x1, double y1, double z1) {
        double rad = Math.toRadians(yaw);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double minX = Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            double lx = (i == 0 || i == 3) ? x0 : x1;
            double lz = (i < 2) ? z0 : z1;
            double wx = cx + lx * cos - lz * sin;
            double wz = cz + lx * sin + lz * cos;
            minX = Math.min(minX, wx);
            maxX = Math.max(maxX, wx);
            minZ = Math.min(minZ, wz);
            maxZ = Math.max(maxZ, wz);
        }
        return new AxisAlignedBB(minX, cy + y0, minZ, maxX, cy + y1, maxZ);
    }
}
