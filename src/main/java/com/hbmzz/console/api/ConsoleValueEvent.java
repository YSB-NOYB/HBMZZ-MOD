package com.hbmzz.console.api;

import com.hbmzz.console.core.ConsolePanelState;

/**
 * 通道值变化事件。
 *
 * <p>别的 Mod 监听它就能知道"某个面板的某个通道变了"，从而做联动。
 */
public class ConsoleValueEvent {

    private final ConsolePanelState panel;
    private final int channel;
    private final int oldValue;
    private final int newValue;
    private final int source;

    public ConsoleValueEvent(ConsolePanelState panel, int channel,
                             int oldValue, int newValue, int source) {
        this.panel = panel;
        this.channel = channel;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.source = source;
    }

    /** 面板状态（可以读尺寸、元件、配色） */
    public ConsolePanelState panel() {
        return panel;
    }

    /** 通道号 0..15 */
    public int channel() {
        return channel;
    }

    /** 变化前的值 */
    public int oldValue() {
        return oldValue;
    }

    /** 变化后的值 */
    public int newValue() {
        return newValue;
    }

    /** 来源：0 玩家、1 外部 API、2 面板自算 */
    public int source() {
        return source;
    }
}
