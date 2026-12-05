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
