package com.rsaudio.client;

import java.util.HashMap;
import java.util.Map;

/**
 * 客户端侧的列车读数表：按实体 id 存最近一次收到的快照 int[]。
 *
 * <h3>★ 为什么是"按实体 id 的静态表"而不是"存在实体对象上"</h3>
 * 和 {@link ClientDmrState} 同一个理由：客户端的实体是"影子"，
 * 玩家走出视距再回来实体会被重新创建，写在对象上的读数会丢；
 * 而渲染器每帧都要读它。用静态表把"服务端什么时候推"和"渲染器什么时候画"解耦开。
 *
 * <h3>★ 槽位含义一律以 {@code TrainCore.saveState()} 为准</h3>
 * 客户端<b>不应该</b>自己去猜某个下标是什么。所以这里提供的是"按下标取值"的
 * 基础访问器，再由 {@link #speed(int[])} / {@link #cars(int[])} 这样的小工具
 * 把下标收在一处。下标散在渲染器里的话，内核改一次槽位布局就要满世界找。
 */
public final class ClientTrainState {

    private static final Map<Integer, int[]> STATES = new HashMap<Integer, int[]>();
    /** 每节车厢的位姿 {x,y,z,yaw}，按车厢顺序摊平 */
    private static final Map<Integer, float[]> POSES = new HashMap<Integer, float[]>();
    /** 上一份位姿：渲染时在 two 份之间插值，车厢不会一格一格跳 */
    private static final Map<Integer, float[]> PREV_POSES = new HashMap<Integer, float[]>();
    /** 车厢尺寸 {车长, 车宽}，终端里可调 */
    private static final Map<Integer, float[]> DIMS = new HashMap<Integer, float[]>();

    private ClientTrainState() {
    }

    public static void put(int entityId, int[] state) {
        if (state == null) {
            return;
        }
        STATES.put(Integer.valueOf(entityId), state);
    }

    /** 没收到过就返回 null —— 渲染器必须能处理"还没同步到"的状态 */
    public static int[] get(int entityId) {
        return STATES.get(Integer.valueOf(entityId));
    }

    public static void putPoses(int entityId, float[] poses) {
        if (poses == null || poses.length == 0) {
            return;
        }
        Integer key = Integer.valueOf(entityId);
        float[] old = POSES.get(key);
        if (old != null && old.length == poses.length) {
            PREV_POSES.put(key, old);
        }
        POSES.put(key, poses);
    }

    public static float[] poses(int entityId) {
        return POSES.get(Integer.valueOf(entityId));
    }

    public static float[] prevPoses(int entityId) {
        return PREV_POSES.get(Integer.valueOf(entityId));
    }

    public static void putDims(int entityId, float[] dims) {
        if (dims != null && dims.length >= 2 && dims[0] > 0.1F && dims[1] > 0.1F) {
            DIMS.put(Integer.valueOf(entityId), dims);
        }
    }

    public static float[] dims(int entityId) {
        return DIMS.get(Integer.valueOf(entityId));
    }

    public static void remove(int entityId) {
        STATES.remove(Integer.valueOf(entityId));
        POSES.remove(Integer.valueOf(entityId));
        PREV_POSES.remove(Integer.valueOf(entityId));
        DIMS.remove(Integer.valueOf(entityId));
    }

    public static void clear() {
        STATES.clear();
        POSES.clear();
        PREV_POSES.clear();
        DIMS.clear();
    }

    // ---- 下标访问器（与 TrainCore.saveState 一一对应）

    /** 速度（格/tick）。槽位 4/5 是两个 int 拼出来的 double */
    public static double speed(int[] s) {
        if (s == null || s.length < 6) {
            return 0.0;
        }
        long bits = ((long) s[4] << 32) | (s[5] & 0xFFFFFFFFL);
        return Double.longBitsToDouble(bits);
    }

    /** 当前相位（TrainSpec.PH_*） */
    public static int phase(int[] s) {
        return s == null || s.length < 8 ? 0 : s[7];
    }

    /** 编组里的车厢数（不含车头） */
    public static int cars(int[] s) {
        return s == null || s.length < 13 ? 0 : s[12];
    }

    /** 车上乘客数 */
    public static int passengers(int[] s) {
        return s == null || s.length < 14 ? 0 : s[13];
    }

    /** 故障原因（TrainSpec.FAIL_*） */
    public static int fail(int[] s) {
        return s == null || s.length < 15 ? 0 : s[14];
    }

    /** 手动开门（槽 37）：半路故障停车时给车里的人一条出路 */
    public static boolean manualDoor(int[] s) {
        return s != null && s.length > 37 && s[37] != 0;
    }

    /** 这条线是不是倒挂式单轨（槽 36，见 TrainSpec.SLOT_HANGING） */
    public static boolean hanging(int[] s) {
        return s != null && s.length > 36 && s[36] != 0;
    }
}
