/*
 * 离线测试：不动 Minecraft，直接跑内核（TrainCore 零 Minecraft 依赖）。
 * 用法：
 *   javac -cp build/libs/hbmzz-5.0.0.jar -d build/tmp/tests tools/tests/TrainCoreTest.java
 *   java  -cp build/libs/hbmzz-5.0.0.jar;build/tmp/tests TrainCoreTest
 *
 * 覆盖三件反复出问题的事：
 *   ① 到站开门（相位机：RUN → BRAKING → DOOR_OPENING → DWELL → DOOR_CLOSING）
 *   ② 空载不发车（车里没人、站台没人 → 继续停着）
 *   ③ 弯道时车厢跟着轨道走（位姿不是"车头直线往后排"）
 */
import com.rsaudio.train.TrainCore;
import com.rsaudio.train.TrainSettings;
import com.rsaudio.train.TrainSpec;

public class TrainCoreTest {

    private static int failures = 0;
    /** 当前测试铺过的轨道格（用来判断车厢位姿有没有贴在轨道上） */
    private static final java.util.List<int[]> RAIL_CELLS = new java.util.ArrayList<int[]>();

    public static void main(String[] args) {
        testDoorOpensAtStation();
        testEmptyTrainHolds();
        testCornerPosesFollowTrack();
        testGeometryConsistency();
        testDoorGeometry();
        System.out.println(failures == 0 ? "\n全部通过" : "\n失败 " + failures + " 项");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------- ① 开门

    private static void testDoorOpensAtStation() {
        TrainCore core = new TrainCore(new TrainSettings());
        for (int z = 0; z <= 19; z++) {
            core.addRail(0, 4, z, TrainSpec.DIR_POS_Z, false);
        }
        core.addStation(0, 4, 2, "A", 100);
        core.addStation(0, 4, 12, "B", 100);
        core.rebuildLinks();
        while (core.cars() < 3) {
            core.addCar();
        }
        core.startAtStation(0);
        core.setPassengers(1);   // 有人上车，停站结束才关门（空载会一直停着）

        boolean sawDwell = false;
        boolean sawOpen = false;
        boolean sawClose = false;
        int openTick = -1;
        int phaseAtOpen = -1;
        for (int i = 0; i < 4000; i++) {
            core.tick();
            core.setPassengers(1);
            int phase = core.getPhase();
            if (phase == TrainSpec.PH_DWELL) {
                sawDwell = true;
            }
            if (core.doorOpen()) {
                sawOpen = true;
                if (openTick < 0) {
                    openTick = i;
                    phaseAtOpen = phase;
                }
            }
            if (sawOpen && phase == TrainSpec.PH_DOOR_CLOSING) {
                sawClose = true;
            }
            if (sawClose) {
                break;
            }
        }
        check("① 到站会进 DWELL", sawDwell);
        check("① 停站时门是开的", sawOpen);
        check("① 停完会关门", sawClose);
        check("① 失败原因不是故障（fail=" + core.getFail() + "）", core.getFail() == TrainSpec.FAIL_NONE);
        if (openTick >= 0) {
            System.out.println("   开门发生在第 " + openTick + " tick，相位=" + phaseAtOpen);
        }
    }

    // ---------------------------------------------------------------- ② 空载

    private static void testEmptyTrainHolds() {
        TrainCore core = new TrainCore(new TrainSettings());
        for (int z = 0; z <= 19; z++) {
            core.addRail(0, 4, z, TrainSpec.DIR_POS_Z, false);
        }
        core.addStation(0, 4, 2, "A", 100);
        core.addStation(0, 4, 12, "B", 100);
        core.rebuildLinks();
        while (core.cars() < 3) {
            core.addCar();
        }
        core.startAtStation(0);
        // 模拟 MC 层：车里没人、站台也没人等
        core.setPassengers(0);
        core.setWaiting(0);

        boolean dwell = false;
        boolean left = false;
        for (int i = 0; i < 4000; i++) {
            core.tick();
            core.setPassengers(0);
            core.setWaiting(0);
            if (core.getPhase() == TrainSpec.PH_DWELL) {
                dwell = true;
            }
            if (dwell && core.getPhase() == TrainSpec.PH_ACCEL) {
                left = true;
            }
            if (left) {
                break;
            }
        }
        check("② 空载到站会停着开门", dwell);
        check("② 空载不会自己开走", !left);
    }

    // ---------------------------------------------------------------- ③ 弯道

    private static void testCornerPosesFollowTrack() {
        TrainCore core = new TrainCore(new TrainSettings());
        // L 形：z=0..9 沿 +Z，再 x=1..9 沿 +X（拐角在 (0,4,9)）
        RAIL_CELLS.clear();
        for (int z = 0; z <= 9; z++) {
            core.addRail(0, 4, z, TrainSpec.DIR_POS_Z, false);
            RAIL_CELLS.add(new int[] { 0, 4, z });
        }
        for (int x = 1; x <= 9; x++) {
            core.addRail(x, 4, 9, TrainSpec.DIR_POS_X, false);
            RAIL_CELLS.add(new int[] { x, 4, 9 });
        }
        core.addStation(0, 4, 0, "起", 60);
        core.rebuildLinks();
        while (core.cars() < 3) {
            core.addCar();
        }
        core.startAtStation(0);

        double pitch = TrainSpec.CELLS_PER_CAR;
        boolean checked = false;
        boolean onTrack = true;
        String detail = "";
        for (int t = 0; t < 3000; t++) {
            core.tick();
            core.setPassengers(1);   // 有人乘车，车才发车（空载规则）
            double hz = core.worldZ();
            double hx = core.worldX();
            if (hz > 5.0D && hz < 10.0D && hx < 1.5D) {
                double[] car = core.poseBehind(pitch);
                if (car != null) {
                    checked = true;
                    double best = Double.MAX_VALUE;
                    for (int[] c : RAIL_CELLS) {
                        double dx = car[0] - (c[0] + 0.5D);
                        double dz = car[2] - (c[2] + 0.5D);
                        double d = Math.sqrt(dx * dx + dz * dz);
                        if (d < best) {
                            best = d;
                        }
                    }
                    if (best > 1.2D) {
                        onTrack = false;
                        detail = String.format("车厢位姿 %.2f,%.2f 离最近轨道 %.2f 格",
                                car[0], car[2], best);
                    }
                }
            }
            if (checked && !onTrack) {
                break;
            }
        }
        check("③ 弯道上车厢位姿落在轨道上（" + detail + "）", checked && onTrack);
    }

    // ------------------------------------------------- ④ 渲染/碰撞/包围盒一致

    /**
     * 车厢位置只有一个算法（TrainGeometry），三处（渲染、碰撞、剔除用的包围盒）
     * 共用它。这条测试锁死三件事：
     *   a) 客户端拿到的位姿和服务端内核算出来的是同一批数；
     *   b) 包围盒盖得住每一节车厢（否则站在车厢里整列车会被剔除 → "车消失"）；
     *   c) 局部↔世界换算是可逆的（碰撞箱和画出来的车不会错位）。
     */
    private static void testGeometryConsistency() {
        TrainCore core = new TrainCore(new TrainSettings());
        for (int z = 0; z <= 14; z++) {
            core.addRail(0, 4, z, TrainSpec.DIR_POS_Z, false);
        }
        for (int x = 1; x <= 8; x++) {
            core.addRail(x, 4, 14, TrainSpec.DIR_POS_X, false);
        }
        core.addStation(0, 4, 0, "起", 60);
        core.rebuildLinks();
        while (core.cars() < 3) {
            core.addCar();
        }
        core.startAtStation(0);
        for (int t = 0; t < 400; t++) {
            core.tick();
            core.setPassengers(1);
        }
        int cars = core.cars();
        double pitch = TrainSpec.CELLS_PER_CAR;
        float[] poses = new float[cars * 4];
        boolean same = true;
        String detail = "";
        for (int i = 1; i <= cars; i++) {
            double[] p = core.poseBehind(i * pitch);
            if (p == null) {
                continue;
            }
            int o = (i - 1) * 4;
            poses[o] = (float) p[0];
            poses[o + 1] = (float) p[1];
            poses[o + 2] = (float) p[2];
            poses[o + 3] = (float) p[3];
        }
        double[][] frames = com.rsaudio.train.TrainGeometry.carFrames(cars, poses,
                core.worldX(), core.worldY(), core.worldZ(), 0.0F, pitch);
        for (int i = 1; i <= cars; i++) {
            int o = (i - 1) * 4;
            if (Math.abs(frames[i][0] - poses[o]) > 1.0e-4
                    || Math.abs(frames[i][2] - poses[o + 2]) > 1.0e-4) {
                same = false;
                detail = String.format("第 %d 节：内核 %.3f,%.3f ≠ 位姿 %.3f,%.3f",
                        i, frames[i][0], frames[i][2], poses[o], poses[o + 2]);
            }
        }
        check("④ 客户端位姿 = 服务端内核算出的位置（" + detail + "）", same);

        double hw = TrainSpec.CAR_W * 0.5D + 0.2D;
        double hl = TrainSpec.CAR_LEN * 0.5D + 0.2D;
        double[] b = com.rsaudio.train.TrainGeometry.consistBounds(frames, hw, hl);
        boolean covered = b != null;
        for (int i = 1; i <= cars && covered; i++) {
            double[] f = frames[i];
            // 车厢是转过角度的长条：四个角都要落在包围盒里
            for (int c = 0; c < 4 && covered; c++) {
                double lx = (c == 0 || c == 3) ? -hw : hw;
                double lz = (c < 2) ? -hl : hl;
                double[] w = com.rsaudio.train.TrainGeometry.localToWorld(f, lx, lz);
                covered = w[0] >= b[0] - 1.0e-6 && w[0] <= b[2] + 1.0e-6
                        && w[1] >= b[1] - 1.0e-6 && w[1] <= b[3] + 1.0e-6;
            }
        }
        check("④ 剔除用的包围盒盖得住每一节车厢", covered);

        boolean inverse = true;
        for (int i = 1; i <= cars; i++) {
            double[] f = frames[i];
            double[] w = com.rsaudio.train.TrainGeometry.localToWorld(f, 0.8D, -1.2D);
            double[] l = com.rsaudio.train.TrainGeometry.worldToLocal(f, w[0], w[1]);
            if (Math.abs(l[0] - 0.8D) > 1.0e-6 || Math.abs(l[1] + 1.2D) > 1.0e-6) {
                inverse = false;
            }
        }
        check("④ 局部↔世界换算可逆", inverse);
    }

    // ------------------------------------------------- ⑤ 车门几何

    /**
     * "门不开"这条：门洞必须在<b>外壳、内饰、碰撞</b>三处都是同一个洞。
     * <p>
     * ★ 以前内饰侧墙是一整面 —— 门洞后面堵着墙，从外面看就是"门永远关着"。
     * 这条测试把三处必须一致这件事锁死。
     */
    private static void testDoorGeometry() {
        com.rsaudio.train.TrainGeometry g = null;   // 只是让 import 用起来顺眼
        double zc = 0.0D;
        double z0 = -2.3D;
        double z1 = 2.3D;
        double[] gap = com.rsaudio.train.TrainGeometry.doorGap(zc);
        check("⑤ 门洞宽 1.44（两侧各 0.72）",
                Math.abs(gap[0] - (-0.72D)) < 1.0e-9 && Math.abs(gap[1] - 0.72D) < 1.0e-9);

        double[][] seg = com.rsaudio.train.TrainGeometry.sideWallSegments(z0, z1, zc);
        boolean covered = false;
        for (double[] s2 : seg) {
            if (s2[0] < gap[1] && s2[1] > gap[0]) {
                covered = true;
            }
        }
        check("⑤ 侧墙的墙段不覆盖门洞", !covered);
        boolean full = seg.length == 2
                && Math.abs(seg[0][0] - z0) < 1.0e-9 && Math.abs(seg[0][1] - gap[0]) < 1.0e-9
                && Math.abs(seg[1][0] - gap[1]) < 1.0e-9 && Math.abs(seg[1][1] - z1) < 1.0e-9;
        check("⑤ 侧墙只被门洞切成两段", full);

        // 门开度：只有停站/手动开门才是全开
        float open = com.rsaudio.train.TrainGeometry.doorAjar(TrainSpec.PH_DWELL, false);
        float run = com.rsaudio.train.TrainGeometry.doorAjar(TrainSpec.PH_RUN, false);
        float manual = com.rsaudio.train.TrainGeometry.doorAjar(TrainSpec.PH_RUN, true);
        check("⑤ 停站时门全开", open == 1.0F);
        check("⑤ 运行时门关着", run == 0.0F);
        check("⑤ 手动开门时门全开", manual == 1.0F);
        if (g != null) {
            System.out.println("unused");
        }
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) {
            failures++;
        }
    }
}
