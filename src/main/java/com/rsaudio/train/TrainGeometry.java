package com.rsaudio.train;

/**
 * 车厢几何：<b>唯一一份</b>"车厢在哪儿"的算法。
 *
 * <p>★ 为什么要有这个类：车厢的位置有<b>三个</b>地方要算 ——
 * 渲染（画在哪儿）、碰撞（碰撞箱在哪儿）、实体包围盒（剔除用多大），
 * 而这���处以前各写各的（客户端用直线、渲染用位姿、包围盒用内核快照），
 * 结果就是"看得见的车"和"碰得到的箱子"对不上、"车随便消失"。
 * 现在三个地方都调这里，算法只有一份，测试也只需要测一处。
 *
 * <p>本类<b>不依赖 Minecraft</b>，可以直接被离线测试调用。
 */
public final class TrainGeometry {

    private TrainGeometry() {
    }

    /**
     * 每节车厢在世界坐标里的框架 {x, y, z, yaw}，下标 0 是车头。
     *
     * @param cars  车厢节数（不含车头）
     * @param poses 客户端同步来的车厢位姿，每节 4 个 float（x,y,z,yaw）；可为 null
     * @param hx    车头世界坐标
     * @param hy    车头世界坐标
     * @param hz    车头世界坐标
     * @param hyaw  车头朝向（度）
     * @param pitch 节距（相邻两节车厢中心距）
     */
    public static double[][] carFrames(int cars, float[] poses,
                                       double hx, double hy, double hz, float hyaw, double pitch) {
        int n = Math.max(0, cars);
        double[][] out = new double[n + 1][];
        out[0] = new double[] { hx, hy, hz, hyaw };
        for (int i = 1; i <= n; i++) {
            double x;
            double y;
            double z;
            double yaw;
            if (poses != null && poses.length >= i * 4) {
                int o = (i - 1) * 4;
                x = poses[o];
                y = poses[o + 1];
                z = poses[o + 2];
                yaw = poses[o + 3];
            } else {
                // 兜底：车头正后方直线挂。位姿没到时只用于"别凭空挡人"。
                double rad = Math.toRadians(hyaw);
                x = hx + Math.sin(rad) * i * pitch;
                y = hy;
                z = hz - Math.cos(rad) * i * pitch;
                yaw = hyaw;
            }
            out[i] = new double[] { x, y, z, yaw };
        }
        return out;
    }

    /** 车厢局部坐标（横向 lx、纵向 lz）→ 世界坐标 */
    public static double[] localToWorld(double[] frame, double lx, double lz) {
        double rad = Math.toRadians(frame[3]);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new double[] {
                frame[0] + lx * cos - lz * sin,
                frame[2] + lx * sin + lz * cos
        };
    }

    /** 世界坐标 → 车厢局部坐标（横向 lx、纵向 lz） */
    public static double[] worldToLocal(double[] frame, double wx, double wz) {
        double dx = wx - frame[0];
        double dz = wz - frame[2];
        double rad = Math.toRadians(frame[3]);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new double[] { dx * cos + dz * sin, -dx * sin + dz * cos };
    }


    // ============================================================ 车门几何

    /** 门洞宽度（与碰撞箱一致）。 */
    public static final double DOOR_HALF = 0.72D;
    /** 门洞高度（从地板往上）。 */
    public static final double DOOR_TOP = 2.10D;

    /**
     * 车门开度：0 = 关着，1 = 全开。
     * <p>
     * ★ 纯函数，渲染器和测试都用它 —— "门开没开"这件事只有这一处判定，
     *   以前渲染器和碰撞各判各的（一个看相位、一个看 core.doorOpen()），
     *   就会出现"服务端说门开着、客户端门还是关着"。
     */
    public static float doorAjar(int phase, boolean manualDoor) {
        if (manualDoor) {
            return 1.0F;
        }
        switch (phase) {
            case TrainSpec.PH_DWELL:
                return 1.0F;
            case TrainSpec.PH_DOOR_OPENING:
            case TrainSpec.PH_DOOR_CLOSING:
                return 0.55F;
            default:
                return 0.0F;
        }
    }

    /**
     * 侧墙上"没有门洞"的那些段（车厢局部 z 区间）。
     * <p>
     * ★ 返回的是<b>墙</b>的区间：门洞那一段不在里面。
     *   渲染器按这个画墙、碰撞按这个画墙，两边天然一致 ——
     *   以前内饰侧墙是整面，门洞后面堵着墙，看上去"门永远关着"。
     *
     * @param z0 车厢前端（局部）
     * @param z1 车厢后端（局部）
     * @return 最多两段：{zStart, zEnd}
     */
    public static double[][] sideWallSegments(double z0, double z1, double zc) {
        double gap0 = zc - DOOR_HALF;
        double gap1 = zc + DOOR_HALF;
        if (gap0 <= z0 && gap1 >= z1) {
            // 门洞比整节车还大（极端尺寸）：整面墙都没了
            return new double[0][];
        }
        double[][] seg = new double[2][];
        int n = 0;
        if (gap0 > z0) {
            seg[n++] = new double[] { z0, gap0 };
        }
        if (gap1 < z1) {
            seg[n++] = new double[] { gap1, z1 };
        }
        double[][] out = new double[n][];
        System.arraycopy(seg, 0, out, 0, n);
        return out;
    }

    /**
     * 门洞区间（车厢局部 z）：门洞中心在车厢中心，宽 1.44。
     */
    public static double[] doorGap(double zc) {
        return new double[] { zc - DOOR_HALF, zc + DOOR_HALF };
    }

    /**
     * 整列车（含车头）的水平包围范围 {minX, minZ, maxX, maxZ}。
     * <p>
     * ★ 这就是视锥剔除用的盒子：<b>必须盖住每一节车厢</b>。
     * 以前只盖车头，人站在车厢里（车头在视锥外）整列车会被剔除 → "车随便消失"。
     */
    public static double[] consistBounds(double[][] frames, double halfW, double halfL) {
        double minX = Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxZ = -Double.MAX_VALUE;
        for (double[] f : frames) {
            if (f == null) {
                continue;
            }
            double[] a = localToWorld(f, -halfW, -halfL);
            double[] b = localToWorld(f, halfW, halfL);
            minX = Math.min(minX, Math.min(a[0], b[0]));
            maxX = Math.max(maxX, Math.max(a[0], b[0]));
            minZ = Math.min(minZ, Math.min(a[1], b[1]));
            maxZ = Math.max(maxZ, Math.max(a[1], b[1]));
        }
        if (minX > maxX) {
            return null;
        }
        return new double[] { minX, minZ, maxX, maxZ };
    }
}
