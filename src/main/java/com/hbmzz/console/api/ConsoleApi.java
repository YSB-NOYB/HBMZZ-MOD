package com.hbmzz.console.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.hbmzz.console.core.ConsoleCore;
import com.hbmzz.console.core.ConsolePanelState;

import net.minecraft.util.math.BlockPos;

/**
 * ★ 自定义控制台的<b>标准 API</b> —— 别的 Mod 只依赖这个类就能和面板联动。
 *
 * <h3>能干什么</h3>
 * <ul>
 *   <li>{@link #registerType} 注册自己的控件类型（连同 {@link IConsoleWidgetRenderer} 画法）；</li>
 *   <li>{@link #read} / {@link #write} 读写任意面板的任意通道；</li>
 *   <li>{@link #addListener} 监听通道变化（值变了、谁改的、什么时候）；</li>
 *   <li>{@link #panel} 拿到面板状态，自己加元件、改布局。</li>
 * </ul>
 *
 * <h3>★ 为什么读写要经过这里，而不是直接拿方块实体改</h3>
 * 直接改方块实体能改到值，但<b>旁路</b>了"写回通道 → 通知红石 → 派发事件"这条链：
 * 别的 Mod 改了值，仪表不刷新、红石不输出、监听者也听不到。
 * 这里统一走 {@link ConsoleCore#writeChannel}，所有出口都是同一条路。
 *
 * <h3>用法示例</h3>
 * <pre>
 * // 1) 注册自己的控件
 * ConsoleApi.registerType(new ConsoleWidgetType("my_valve", "阀门", 2, 2, ConsoleWidgetType.KIND_OUTPUT));
 * ConsoleApi.registerRenderer("my_valve", new MyValveRenderer());
 *
 * // 2) 监听某个通道
 * ConsoleApi.addListener(new ConsoleListener() {
 *     public void onValue(ConsoleValueEvent e) {
 *         if (e.channel() == 5 &amp;&amp; e.newValue() &gt; 0) { openValve(); }
 *     }
 * });
 *
 * // 3) 写值
 * ConsoleApi.write(pos, 5, 15);
 * </pre>
 */
public final class ConsoleApi {

    private ConsoleApi() {
    }

    /** 面板注册表：位置 → 面板核心（由方块实体自己登记） */
    private static final Map<BlockPos, ConsoleCore> PANELS =
            new LinkedHashMap<BlockPos, ConsoleCore>();
    private static final List<ConsoleListener> LISTENERS = new ArrayList<ConsoleListener>();
    private static final Map<String, ConsoleWidgetType> TYPES =
            new LinkedHashMap<String, ConsoleWidgetType>();
    private static final Map<String, IConsoleWidgetRenderer> RENDERERS =
            new LinkedHashMap<String, IConsoleWidgetRenderer>();

    static {
        // 内置四种类型先进来，别人注册同名的会覆盖（后注册优先）
        registerType(ConsoleWidgetType.gauge());
        registerType(ConsoleWidgetType.toggle());
        registerType(ConsoleWidgetType.pushrod());
        registerType(ConsoleWidgetType.slider());
        registerType(ConsoleWidgetType.label());
    }

    // ---------------------------------------------------------------- 控件类型

    /** 注册控件类型 */
    public static void registerType(ConsoleWidgetType type) {
        if (type == null || type.id() == null || type.id().isEmpty()) {
            return;
        }
        TYPES.put(type.id(), type);
    }

    /** 取控件类型（没有返回 null） */
    public static ConsoleWidgetType type(String id) {
        return TYPES.get(id);
    }

    /** 全部已注册的类型 */
    public static List<ConsoleWidgetType> types() {
        return new ArrayList<ConsoleWidgetType>(TYPES.values());
    }

    /** 注册控件的画法（客户端侧） */
    public static void registerRenderer(String id, IConsoleWidgetRenderer renderer) {
        if (id == null || renderer == null) {
            return;
        }
        RENDERERS.put(id, renderer);
    }

    /** 取画法（没有返回 null，调用方自己兜底画个方框） */
    public static IConsoleWidgetRenderer renderer(String id) {
        return RENDERERS.get(id);
    }

    // ---------------------------------------------------------------- 面板登记

    /** 方块实体登记自己（加载/卸载时调用） */
    public static void registerPanel(BlockPos pos, ConsoleCore core) {
        if (pos == null || core == null) {
            return;
        }
        PANELS.put(pos, core);
    }

    /** 方块实体注销自己 */
    public static void unregisterPanel(BlockPos pos) {
        if (pos != null) {
            PANELS.remove(pos);
        }
    }

    /** 取某个位置的面板核心（没有返回 null） */
    public static ConsoleCore core(BlockPos pos) {
        return pos == null ? null : PANELS.get(pos);
    }

    /** 取某个位置的面板状态（没有返回 null） */
    public static ConsolePanelState panel(BlockPos pos) {
        ConsoleCore c = core(pos);
        return c == null ? null : c.state();
    }

    // ---------------------------------------------------------------- 读写

    /** 读一个通道的值（0..15）；面板不存在返回 -1 */
    public static int read(BlockPos pos, int channel) {
        ConsoleCore c = core(pos);
        return c == null ? -1 : c.readChannel(channel);
    }

    /** 写一个通道的值；返回有没有真的变 */
    public static boolean write(BlockPos pos, int channel, int value) {
        ConsoleCore c = core(pos);
        if (c == null) {
            return false;
        }
        return c.writeChannel(channel, value, ConsoleCore.SOURCE_API);
    }

    // ---------------------------------------------------------------- 事件

    /** 加监听 */
    public static void addListener(ConsoleListener l) {
        if (l != null && !LISTENERS.contains(l)) {
            LISTENERS.add(l);
        }
    }

    /** 撤监听 */
    public static void removeListener(ConsoleListener l) {
        LISTENERS.remove(l);
    }

    /** 面板的值变了 —— 由控制台核心调用（内部用） */
    public static void fireValue(ConsoleValueEvent e) {
        for (ConsoleListener l : new ArrayList<ConsoleListener>(LISTENERS)) {
            l.onValue(e);
        }
    }

    /** 面板布局变了（内部用） */
    public static void fireLayout(BlockPos pos) {
        for (ConsoleListener l : new ArrayList<ConsoleListener>(LISTENERS)) {
            l.onLayoutChanged(pos);
        }
    }
}
