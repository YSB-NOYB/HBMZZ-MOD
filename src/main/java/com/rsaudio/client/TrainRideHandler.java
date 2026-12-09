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

    /**
     * 每台车上一次搬运时"玩家所在那节车厢"的 frame {x, y, z, yaw, car}。
     * <p>
     * ★★★ 为什么记车厢 frame、不是车头 posX：判定({@code isInsideCabin})和渲染画的
     * 都是 {@code PacketTrainSync} 每 tick 推来的车厢位姿 poses（见 {@code carFrames}），
     * 而 {@code train.posX} 走原版实体同步（每几 tick 才一次、还带插值）。
     * 原来拿 posX 做差分 → "箱子每 tick 往前挪、人却隔几 tick 被拽一大步"，
     * 人相对车厢来回漂，一漂出内壁就被判成不在车上 → 甩下来。
     * 现在搬运和判定、渲染读同一份 poses，无论包多快，人相对车厢位置恒定。
     * 第 4 槽存 yaw（过弯时保留相对朝向），第 5 槽存车厢号（换节时重新锚定）。
     */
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
            // ★ 玩家所在车厢的 frame（和判定、渲染完全同源，都来自 carFrames()/poses）
            double[][] frames = train.carFrames();
            double[] loc = train.cabinLocal(player.posX, player.posY, player.posZ, false);
            int car = loc == null ? -1 : (int) loc[3];

            if (car >= 1 && car < frames.length && frames[car] != null
                    && !inDoorway(train, player)) {
                // 随车搬运：位移 = 这一节车厢的 frame 相对上一 tick 的变化，
                // 再把玩家相对这节车厢的局部坐标按新旧朝向旋转回去（过弯不被甩到侧壁）。
                // ★ 这里绝不能用 train.posX：那是低频实体包，和 poses 不同步 = 甩人根源。
                double[] f = frames[car];
                double[] last = LAST_POS.get(Integer.valueOf(train.getEntityId()));
                double dx = 0.0D;
                double dy = 0.0D;
                double dz = 0.0D;
                if (last != null && last.length >= 5 && (int) last[4] == car) {
                    // 玩家相对上一 tick 车厢的局部坐标
                    double[] oldFrame = { last[0], last[1], last[2], last[3] };
                    double[] local = com.rsaudio.train.TrainGeometry.worldToLocal(
                            oldFrame, player.posX, player.posZ);
                    // 用新 frame 把同一个局部坐标放回世界 —— 车平移+旋转都跟着，相对位置不变
                    double[] moved = com.rsaudio.train.TrainGeometry.localToWorld(f,
                            local[0], local[1]);
                    dx = moved[0] - player.posX;
                    dz = moved[1] - player.posZ;
                    dy = f[1] - last[1];
                    // 车被瞬移（换线/传送/换节）时不要把人一起甩出去
                    if (dx * dx + dy * dy + dz * dz > 64.0D) {
                        dx = 0.0D;
                        dy = 0.0D;
                        dz = 0.0D;
                    }
                }
                LAST_POS.put(Integer.valueOf(train.getEntityId()),
                        new double[] { f[0], f[1], f[2], f[3], car });
                TrainDebug.lastCarryDx = dx;
                TrainDebug.lastCarryDy = dy;
                TrainDebug.lastCarryDz = dz;
                TrainDebug.lastInside = true;
                if (dx * dx + dy * dy + dz * dz > 1.0e-10D) {
                    player.setPosition(player.posX + dx, player.posY + dy, player.posZ + dz);
                }
            } else {
                // 不在车厢里 / 站在门口：重新锚定到当前车厢 frame，下一 tick 从这里接着算。
                // 门口那段不参与搬运（见 inDoorway 注释），但要更新锚点，否则下 tick 会把
                // 这几 tick 的累积位移一次性加上去，把刚迈出车门的人猛拽回去。
                if (loc != null && car >= 1 && car < frames.length && frames[car] != null) {
                    double[] f = frames[car];
                    LAST_POS.put(Integer.valueOf(train.getEntityId()),
                            new double[] { f[0], f[1], f[2], f[3], car });
                } else {
                    LAST_POS.remove(Integer.valueOf(train.getEntityId()));
                }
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

    /**
     * 碰撞解算：<b>车外的人只能被推离车，绝不能被推进车里</b>。
     * <p>
     * ★ 之前所有碰撞面一起解算，玩家从侧面撞上车时，"最小穿透轴"有可能是
     *   沿车长方向 —— 那等于把人<b>推进车厢内部</b>。玩家一靠近车就被推进去，
     *   摄像机进了车厢壳子里，看上去就是"列车一靠近就消失"。
     * <p>
     * 现在分成两种情况：
     * <ul>
     *   <li>人已在车厢里：用车厢内部的面（地板/顶/壁/门框）解算，能站能走；</li>
     *   <li>人在车外：只跟车厢<b>外壳</b>解算，而且只往<b>外</b>推；
     *       站在门洞那一段不推（否则门开着也进不去）。</li>
     * </ul>
     */
    private static void resolve(EntityTrain train, EntityPlayer player) {
        TrainDebug.lastInside = train.isInsideCabin(player);
        if (train.isInsideCabin(player)) {
            resolveInterior(train, player);
            return;
        }
        if (inDoorway(train, player)) {
            return;
        }
        resolveHull(train, player);
    }

    /** 人已经在车厢里：用地板/顶/壁这些内部面解算 */
    private static void resolveInterior(EntityTrain train, EntityPlayer player) {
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
     * 人在车外：沿车厢外壳把它推出去，只推水平方向。
     * <p>
     * ★ 方向必须保证是"离开车"：四个方向里取最小位移，但结果一定落在外壳之外。
     */
    private static void resolveHull(EntityTrain train, EntityPlayer player) {
        double hw = train.getCarW() * 0.5D;
        double hl = train.getCarLen() * 0.5D;
        double pitch = train.getPitch();
        double floor = TrainSpec.CAR_FLOOR_Y;
        double top = TrainSpec.CAR_Y0 + TrainSpec.CAR_H;
        // ★ 用每节车厢自己的轨道位姿（车头 + 各车厢），不要"车头直线往后排"
        double[][] frames = train.carFrames();
        for (int i = 1; i < frames.length; i++) {
            double[] f = frames[i];
            if (f == null) {
                continue;
            }
            AxisAlignedBB hull = worldBox(f[0], f[1], f[2], (float) f[3],
                    -hw, floor, -hl, hw, top, hl);
            AxisAlignedBB pb = player.getEntityBoundingBox();
            if (hull.maxX <= pb.minX || hull.minX >= pb.maxX
                    || hull.maxY <= pb.minY || hull.minY >= pb.maxY
                    || hull.maxZ <= pb.minZ || hull.minZ >= pb.maxZ) {
                continue;
            }
            double pushRight = hull.maxX - pb.minX;
            double pushLeft = pb.maxX - hull.minX;
            double pushBack = hull.maxZ - pb.minZ;
            double pushFront = pb.maxZ - hull.minZ;
            double best = pushRight;
            int axis = 0;
            int sign = 1;
            if (pushLeft < best) { best = pushLeft; axis = 0; sign = -1; }
            if (pushBack < best) { best = pushBack; axis = 2; sign = 1; }
            if (pushFront < best) { best = pushFront; axis = 2; sign = -1; }
            double eps = 0.001D;
            double dx = axis == 0 ? sign * (best + eps) : 0.0D;
            double dz = axis == 2 ? sign * (best + eps) : 0.0D;
            player.setPosition(player.posX + dx, player.posY, player.posZ + dz);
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

    /**
     * ★ 车门此刻算不算"开着"，用<b>同步读数</b>判，不用实体自己那份内核。
     * <p>
     * 故障现象：门怎么都不开，人得侧着身蹭进车里。
     * 根因是这里以前读 {@code train.isDoorOpen()} —— 那是客户端实体自己维护的
     * {@code core}，而客户端<b>不跑内核</b>（见 PacketTrainSync 的注释：两边各跑一份会分叉），
     * 它那份 phase 永远停在初值，门就永远当墙。
     * <p>
     * 现在读 {@link ClientTrainState#phase}（服务端 SAVE_VERSION 槽 7）：
     * 只有 {@code PH_DWELL} 才算门开；{@code PH_DOOR_OPENING} /
     * {@code PH_DOOR_CLOSING} 这两种"门正在动"的阶段仍然算墙 —— 宁可多等半秒，
     * 也不要出现"门还没到位人就穿过去了"。
     * 读数包没到（state 为 null）时保守当墙。
     */
    private static boolean doorOpen(EntityTrain train) {
        int[] state = ClientTrainState.get(train.getEntityId());
        if (state == null) {
            return false;
        }
        return ClientTrainState.phase(state) == TrainSpec.PH_DWELL;
    }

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
        double doorHalf = com.rsaudio.train.TrainGeometry.DOOR_HALF;
        double doorTop = floor + 2.10D;

        // 车头：没有车门，两侧是整面墙（驾驶室）
        addCar(out, train, train.posX, train.posY, train.posZ, train.rotationYaw,
                hw, hl, floor, top, th, floorTh, doorHalf, doorTop, false, false,
                -hl, true, true);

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
            // 贯通道：车厢 i 与 i+1 之间那 0.4 格也要有地板，
            // 否则人站在两节车厢之间脚下是空的（"没有碰撞箱"）。
            double backZ = (i < cars) ? -(train.getPitch() - hl) : -hl;
            addCar(out, train, cx, cy, cz, yaw, hw, hl, floor, top, th, floorTh,
                    doorHalf, doorTop, true, doorOpen(train), backZ,
                    i == 1, i == cars);
        }
        return out;
    }

    /** 一节车的盒子（局部 -> 世界） */
    private static void addCar(List<AxisAlignedBB> out, EntityTrain train,
                               double cx, double cy, double cz, float yaw,
                               double hw, double hl, double floor, double top,
                               double th, double floorTh, double doorHalf, double doorTop,
                               boolean hasDoor, boolean doorOpen,
                               double backZ, boolean frontWall, boolean rearWall) {
        // 地板 / 车顶：一直铺到下一节车厢（贯通道），所以是 backZ..+hl
        out.add(worldBox(cx, cy, cz, yaw, -hw, floor - floorTh, backZ, hw, floor, hl));
        out.add(worldBox(cx, cy, cz, yaw, -hw, top, backZ, hw, top + th, hl));
        // 端墙：只在编组的最前/最后保留 —— 中间那几道墙正好堵住贯通道
        if (frontWall) {
            out.add(worldBox(cx, cy, cz, yaw, -hw, floor, hl - th, hw, top, hl));
        }
        if (rearWall) {
            out.add(worldBox(cx, cy, cz, yaw, -hw, floor, backZ, hw, top, backZ + th));
        }
        // 两侧
        for (int s = -1; s <= 1; s += 2) {
            double xOuter = s * hw;
            double xInner = s * (hw - th);
            double xa = Math.min(xOuter, xInner);
            double xb = Math.max(xOuter, xInner);
            if (!hasDoor) {
                out.add(worldBox(cx, cy, cz, yaw, xa, floor, backZ, xb, top, hl));
                continue;
            }
            out.add(worldBox(cx, cy, cz, yaw, xa, floor, backZ, xb, top, -doorHalf));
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
        // ★ 用 TrainGeometry 里那一份换算（渲染/碰撞/包围盒共用同一个算法）
        double[] frame = new double[] { cx, cy, cz, yaw };
        double[] a = com.rsaudio.train.TrainGeometry.localToWorld(frame, x0, z0);
        double[] b = com.rsaudio.train.TrainGeometry.localToWorld(frame, x1, z1);
        double minX = Math.min(a[0], b[0]);
        double maxX = Math.max(a[0], b[0]);
        double minZ = Math.min(a[1], b[1]);
        double maxZ = Math.max(a[1], b[1]);
        return new AxisAlignedBB(minX, cy + y0, minZ, maxX, cy + y1, maxZ);
    }
}
