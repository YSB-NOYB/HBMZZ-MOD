package com.hbmzz.console.api;

import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleWidgetState;

/**
 * 控件类型描述 —— 别的 Mod 用 {@link ConsoleApi#registerType} 注册自己的控件。
 *
 * <p>★ 注册只需要给这几样东西：
 * <ul>
 *   <li>类型 id（字符串，面板存档里存的就是它）；</li>
 *   <li>显示名（编辑界面里列出用）；</li>
 *   <li>默认占几格 × 几格；</li>
 *   <li>它属于"输出型"还是"输入型"（决定它写不写通道）。</li>
 * </ul>
 * 真正怎么画、怎么点，由 {@link IConsoleWidgetRenderer} 负责（客户端侧注册）。
 */
public class ConsoleWidgetType {

    /** 输出型：会写通道（开关、推杆、滑块） */
    public static final int KIND_OUTPUT = 0;
    /** 输入型：只读通道（仪表） */
    public static final int KIND_INPUT = 1;
    /** 装饰型：不碰通道（标签） */
    public static final int KIND_DECOR = 2;

    private final String id;
    private final String displayName;
    private final int defaultW;
    private final int defaultH;
    private final int kind;

    public ConsoleWidgetType(String id, String displayName, int defaultW, int defaultH, int kind) {
        this.id = id;
        this.displayName = displayName;
        this.defaultW = Math.max(1, defaultW);
        this.defaultH = Math.max(1, defaultH);
        this.kind = kind;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public int defaultW() {
        return defaultW;
    }

    public int defaultH() {
        return defaultH;
    }

    public int kind() {
        return kind;
    }

    /** 按这个类型造一个默认元件 */
    public ConsoleWidgetState create(int x, int y, int channel) {
        ConsoleWidgetState w = new ConsoleWidgetState(id, x, y, defaultW, defaultH, channel);
        if (kind == KIND_OUTPUT) {
            w.value = 0;
        }
        return w;
    }

    /** 内置的四种类型 */
    public static ConsoleWidgetType gauge() {
        return new ConsoleWidgetType(ConsoleSpec.TYPE_GAUGE, "模拟仪表", 3, 3, KIND_INPUT);
    }

    public static ConsoleWidgetType toggle() {
        return new ConsoleWidgetType(ConsoleSpec.TYPE_TOGGLE, "拨动开关", 2, 2, KIND_OUTPUT);
    }

    public static ConsoleWidgetType pushrod() {
        return new ConsoleWidgetType(ConsoleSpec.TYPE_PUSHROD, "推杆", 2, 3, KIND_OUTPUT);
    }

    public static ConsoleWidgetType slider() {
        return new ConsoleWidgetType(ConsoleSpec.TYPE_SLIDER, "滑块", 3, 2, KIND_OUTPUT);
    }

    public static ConsoleWidgetType label() {
        return new ConsoleWidgetType(ConsoleSpec.TYPE_LABEL, "文字标签", 3, 1, KIND_DECOR);
    }
}
