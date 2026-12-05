package com.hbmzz.console.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 一块控制台面板的全部状态：尺寸、配色、元件列表、通道值。
 *
 * <p>★ 纯数据 + 纯计算，<b>不依赖 Minecraft</b>。
 * 服务端方块实体、客户端界面、离线测试读的都是这一份。
 */
public class ConsolePanelState {

    /** 面板宽（格） */
    private int width = ConsoleSpec.DEFAULT_W;
    /** 面板高（格） */
    private int height = ConsoleSpec.DEFAULT_H;
    /** 配色 */
    private final ConsoleTheme theme = new ConsoleTheme();
    /** 元件列表 */
    private final List<ConsoleWidgetState> widgets = new ArrayList<ConsoleWidgetState>();
    /** 每个通道当前的红石强度（0..15） */
    private final int[] channels = new int[ConsoleSpec.CHANNELS];

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    /** 改面板尺寸（会夹到合法范围，并顺手把越界的元件拉回来） */
    public void setSize(int w, int h) {
        this.width = ConsoleSpec.clampW(w);
        this.height = ConsoleSpec.clampH(h);
        clampWidgets();
    }

    public ConsoleTheme theme() {
        return theme;
    }

    public List<ConsoleWidgetState> widgets() {
        return widgets;
    }

    /** 某通道当前值 */
    public int value(int channel) {
        return channels[ConsoleSpec.clampChannel(channel)];
    }

    /** 直接写某通道的值（不派发事件，事件由 {@link ConsoleCore} 负责） */
    public void setValueRaw(int channel, int value) {
        channels[ConsoleSpec.clampChannel(channel)] = ConsoleSpec.clampValue(value);
    }

    /** 加一个元件，返回它的下标 */
    public int add(ConsoleWidgetState w) {
        widgets.add(w);
        clampWidgets();
        return widgets.size() - 1;
    }

    public void remove(int index) {
        if (index >= 0 && index < widgets.size()) {
            widgets.remove(index);
        }
    }

    /** 按下标取元件（越界返回 null） */
    public ConsoleWidgetState widget(int index) {
        if (index >= 0 && index < widgets.size()) {
            return widgets.get(index);
        }
        return null;
    }

    /** 找某个通道上"会写通道"的元件（开关/推杆/滑块）；没有返回 null */
    public ConsoleWidgetState outputOf(int channel) {
        for (ConsoleWidgetState w : widgets) {
            if (w.isOutput() && w.channel == ConsoleSpec.clampChannel(channel)) {
                return w;
            }
        }
        return null;
    }

    /** 找出某个通道上"只读通道"的元件（仪表）；没有返回 null */
    public ConsoleWidgetState inputOf(int channel) {
        for (ConsoleWidgetState w : widgets) {
            if (w.isInput() && w.channel == ConsoleSpec.clampChannel(channel)) {
                return w;
            }
        }
        return null;
    }

    /**
     * 把所有元件夹回面板内。
     * <p>
     * ★ 缩面板的时候必须有这一步：不然元件会跑到面板外面去，
     * 既看不见也点不到，还会在存档里留下一堆野数据。
     */
    public void clampWidgets() {
        for (ConsoleWidgetState w : widgets) {
            if (w.x < 0) {
                w.x = 0;
            }
            if (w.y < 0) {
                w.y = 0;
            }
            if (w.x + w.w > width) {
                w.x = Math.max(0, width - w.w);
            }
            if (w.y + w.h > height) {
                w.y = Math.max(0, height - w.h);
            }
            if (w.w < 1) {
                w.w = 1;
            }
            if (w.h < 1) {
                w.h = 1;
            }
            w.channel = ConsoleSpec.clampChannel(w.channel);
            w.value = ConsoleSpec.clampValue(w.value);
        }
    }
}
