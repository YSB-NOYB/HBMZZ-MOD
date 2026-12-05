package com.hbmzz.console.core;

/**
 * 自定义控制台的常量表。
 *
 * <p>★ 这一整个包（{@code com.hbmzz.console.core}）<b>不依赖 Minecraft</b>：
 * 面板状态、通道计算、事件派发都在纯 Java 里完成。
 * 这样它们能被离线测试直接跑（见 {@code tools/tests/ConsoleCoreTest.java}），
 * 也方便别的 Mod 在服务端/客户端两侧用同一份逻辑。
 */
public final class ConsoleSpec {

    private ConsoleSpec() {
    }

    // ---------------------------------------------------------------- 面板尺寸

    /** 面板宽度最小值（格） */
    public static final int MIN_W = 8;
    /** 面板宽度最大值（格） */
    public static final int MAX_W = 24;
    /** 面板高度最小值（格） */
    public static final int MIN_H = 6;
    /** 面板高度最大值（格） */
    public static final int MAX_H = 16;

    /** 面板默认宽（格） */
    public static final int DEFAULT_W = 16;
    /** 面板默认高（格） */
    public static final int DEFAULT_H = 10;

    // ---------------------------------------------------------------- 通道

    /** 红石通道数量（0..15 对应红石强度 0..15） */
    public static final int CHANNELS = 16;
    /** 通道号最小值 */
    public static final int CHANNEL_MIN = 0;
    /** 通道号最大值 */
    public static final int CHANNEL_MAX = CHANNELS - 1;

    // ---------------------------------------------------------------- 元件

    /** 元件类型：模拟仪表（指针 / 数字） */
    public static final String TYPE_GAUGE = "gauge";
    /** 元件类型：拨动开关 */
    public static final String TYPE_TOGGLE = "toggle";
    /** 元件类型：推杆 */
    public static final String TYPE_PUSHROD = "pushrod";
    /** 元件类型：滑块 */
    public static final String TYPE_SLIDER = "slider";
    /** 元件类型：文字标签 */
    public static final String TYPE_LABEL = "label";

    /** 仪表：指针式 */
    public static final int GAUGE_ANALOG = 0;
    /** 仪表：数字式 */
    public static final int GAUGE_DIGITAL = 1;

    /** 元件默认值范围 */
    public static final int VALUE_MIN = 0;
    public static final int VALUE_MAX = 15;
    /** 电压表满量程（内部单位） */
    public static final int VOLTAGE_MAX = 240;

    /** 推杆/滑块的档位数（0..15） */
    public static final int STEPS = 16;

    // ---------------------------------------------------------------- 网络

    /** 客户端 → 服务端：操作元件（扳开关 / 推杆 / 滑块 / 改仪表目标） */
    public static final int ACT_SET_VALUE = 0;
    /** 客户端 → 服务端：编辑布局（增删元件 / 拖动 / 改尺寸） */
    public static final int ACT_EDIT = 1;
    /** 客户端 → 服务端：改配色 */
    public static final int ACT_THEME = 2;

    /** 操作距离（格）：界面是站在面板前打开的，卡紧一点 */
    public static final double MAX_DISTANCE = 8.0D;

    /** 把通道号夹到合法范围 */
    public static int clampChannel(int c) {
        if (c < CHANNEL_MIN) {
            return CHANNEL_MIN;
        }
        if (c > CHANNEL_MAX) {
            return CHANNEL_MAX;
        }
        return c;
    }

    /** 把红石强度夹到 0..15 */
    public static int clampValue(int v) {
        if (v < VALUE_MIN) {
            return VALUE_MIN;
        }
        if (v > VALUE_MAX) {
            return VALUE_MAX;
        }
        return v;
    }

    /** 把面板宽高夹到合法范围 */
    public static int clampW(int w) {
        return w < MIN_W ? MIN_W : (w > MAX_W ? MAX_W : w);
    }

    public static int clampH(int h) {
        return h < MIN_H ? MIN_H : (h > MAX_H ? MAX_H : h);
    }
}
