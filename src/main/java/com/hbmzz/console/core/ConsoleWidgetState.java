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
        return c;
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
