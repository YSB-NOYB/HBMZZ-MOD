package com.hbmzz.console.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 控制台的行为核心：把"元件的操作"翻译成"通道的变化"，并派发事件。
 *
 * <p>★ 无 Minecraft 依赖：离线测试可以直接跑。
 *
 * <h3>★ 数据流只有一条</h3>
 * <pre>
 *   玩家扳开关 / 推杆 / 滑块
 *        └─&gt; {@link #setWidgetValue} 改元件值
 *              └─&gt; 写回它绑定的通道
 *                    └─&gt; 派发 {@link ValueListener#onValue}（别的 Mod 能听见）
 *                          └─&gt; 服务端把通道值写成红石输出
 * </pre>
 * 仪表只读通道，不参与写回；外部 Mod 调 {@link #writeChannel} 写通道，
 * 仪表读到的就是那个值 —— 两条路最后汇到同一处。
 */
public class ConsoleCore {

    /** 值变化回调（API 层再包一层事件对象） */
    public interface ValueListener {
        /**
         * @param source 谁改的：0 = 玩家操作，1 = 外部 API，2 = 元件自身重算
         */
        void onValue(ConsolePanelState panel, int channel, int oldValue, int newValue, int source);
    }

    /** 改动来源：玩家在界面上操作 */
    public static final int SOURCE_PLAYER = 0;
    /** 改动来源：外部 Mod 通过 API 写入 */
    public static final int SOURCE_API = 1;
    /** 改动来源：面板自己重算 */
    public static final int SOURCE_INTERNAL = 2;

    private final ConsolePanelState state = new ConsolePanelState();
    private final List<ValueListener> listeners = new ArrayList<ValueListener>();

    public ConsolePanelState state() {
        return state;
    }

    public void addListener(ValueListener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(ValueListener l) {
        listeners.remove(l);
    }

    /**
     * 玩家操作某个元件：改它的值，并写回它绑定的通道。
     *
     * @return 通道值有没有变
     */
    public boolean setWidgetValue(int widgetIndex, int newValue) {
        ConsoleWidgetState w = state.widget(widgetIndex);
        if (w == null) {
            return false;
        }
        int v = ConsoleSpec.clampValue(newValue);
        w.value = v;
        if (w.isOutput()) {
            return writeChannel(w.channel, v, SOURCE_PLAYER);
        }
        // 仪表这类只读元件：改它自己的显示值不影响通道
        return false;
    }

    /**
     * 写一个通道（外部 API 或内部重算都走这里）。
     *
     * @return 值有没有变
     */
    public boolean writeChannel(int channel, int value, int source) {
        int ch = ConsoleSpec.clampChannel(channel);
        int v = ConsoleSpec.clampValue(value);
        int old = state.value(ch);
        if (old == v) {
            return false;
        }
        state.setValueRaw(ch, v);
        // 仪表读到的是通道值
        ConsoleWidgetState input = state.inputOf(ch);
        if (input != null) {
            input.value = v;
        }
        fireValue(ch, old, v, source);
        return true;
    }

    /** 读一个通道 */
    public int readChannel(int channel) {
        return state.value(channel);
    }

    /**
     * 按当前元件重算所有通道。
     * <p>
     * ★ 每个 tick 调一次：元件值是"真相"，通道是"输出"。
     *   谁改了元件（界面、API、别的 Mod），下一次重算都会同步到通道上。
     */
    public void recompute() {
        for (int ch = 0; ch < ConsoleSpec.CHANNELS; ch++) {
            ConsoleWidgetState w = state.outputOf(ch);
            if (w != null) {
                writeChannel(ch, w.value, SOURCE_INTERNAL);
            }
        }
    }

    private void fireValue(int channel, int oldValue, int newValue, int source) {
        for (ValueListener l : new ArrayList<ValueListener>(listeners)) {
            l.onValue(state, channel, oldValue, newValue, source);
        }
    }
}
