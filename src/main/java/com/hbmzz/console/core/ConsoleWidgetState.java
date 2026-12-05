package com.hbmzz.console.core;

/**
 * 面板上一个元件（控件）的状态。
 *
 * <p>★ 这是<b>纯数据</b>：不碰 Minecraft、不含渲染逻辑。
 * 想加新控件类型，不用改这个类 —— 新类型只是 {@code type} 换成一个新字符串，
 * 其余字段（位置、通道、值）都通用。
 */
public class ConsoleWidgetState {

    /** 元件类型（见 {@link ConsoleSpec#TYPE_*}） */
    public String type = ConsoleSpec.TYPE_LABEL;

    /** 左上角格坐标（面板格网） */
    public int x;
    public int y;
    /** 占用格数 */
    public int w = 2;
    public int h = 2;

    /** 绑定的红石通道（0..15） */
    public int channel;

    /** 当前值（0..15；仪表的"读数"、开关的"通断"、推杆/滑块的"档位"） */
    public int value;

    /** 仪表模式（0 = 指针，1 = 数字） */
    public int gaugeMode = ConsoleSpec.GAUGE_ANALOG;

    /** 标签文字 */
    public String label = "";

    // ---- 工作流（这一组决定"这个控件怎么参与控制"） ----

    /** 输出取反：通 = 0、断 = 15 */
    public boolean invert;
    /** 输���量程下限（-1 = 直接输出原值） */
    public int scaleMin = -1;
    /** 输出量程上限（-1 = 直接输出原值） */
    public int scaleMax = -1;
    /** 工作流模式：保持 / 脉冲 / 边沿 */
    public int mode = ConsoleSpec.MODE_HOLD;
    /** 互锁：只有这条通道为 1 时本控件才生效（-1 = 不互锁） */
    public int interlock = -1;

    public ConsoleWidgetState() {
    }

    public ConsoleWidgetState(String type, int x, int y, int w, int h, int channel) {
        this.type = type;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.channel = channel;
    }

    /** 深拷贝（编辑界面要复制一份再改，改坏了能退回去） */
    public ConsoleWidgetState copy() {
        ConsoleWidgetState c = new ConsoleWidgetState();
        c.type = type;
        c.x = x;
        c.y = y;
        c.w = w;
        c.h = h;
        c.channel = channel;
        c.value = value;
        c.gaugeMode = gaugeMode;
        c.label = label;
        c.invert = invert;
        c.scaleMin = scaleMin;
        c.scaleMax = scaleMax;
        c.mode = mode;
        c.interlock = interlock;
        return c;
    }

    /**
     * 把控件的"原始值"换算成它往通道上写的值。
     * <p>
     * ★ 取反和量程都在这里做，通道里存的<b>永远是 0..15 的红石强度</b>，
     * 别的 Mod 读到的永远是可直接当红石用的数。
     */
    public int toChannelValue(int raw) {
        int v = ConsoleSpec.clampValue(raw);
        if (scaleMin >= 0 || scaleMax >= 0) {
            int lo = scaleMin >= 0 ? scaleMin : 0;
            int hi = scaleMax >= 0 ? scaleMax : 15;
            if (hi <= lo) {
                hi = lo + 1;
            }
            v = lo + Math.round((raw / 15.0F) * (hi - lo));
        }
        if (invert) {
            v = ConsoleSpec.VALUE_MAX - v;
        }
        return ConsoleSpec.clampValue(v);
    }

    /** 这个元件是不是"输出型"（会写通道） */
    public boolean isOutput() {
        return ConsoleSpec.TYPE_TOGGLE.equals(type)
                || ConsoleSpec.TYPE_PUSHROD.equals(type)
                || ConsoleSpec.TYPE_SLIDER.equals(type);
    }

    /** 这个元件是不是"输入型"（只读通道） */
    public boolean isInput() {
        return ConsoleSpec.TYPE_GAUGE.equals(type);
    }
}
