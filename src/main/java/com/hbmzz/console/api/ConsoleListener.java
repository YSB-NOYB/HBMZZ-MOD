package com.hbmzz.console.api;

import net.minecraft.util.math.BlockPos;

/**
 * 别的 Mod 挂在控制台上的回调。
 *
 * <p>★ 用法：
 * <pre>
 * ConsoleApi.addListener(new ConsoleListener() {
 *     public void onValue(ConsoleValueEvent e) {
 *         if (e.channel() == 3 &amp;&amp; e.newValue() &gt; 0) { ... }
 *     }
 * });
 * </pre>
 */
public interface ConsoleListener {

    /** 某个通道的值变了 */
    void onValue(ConsoleValueEvent event);

    /** 面板的元件/布局变了（默认什么都不做） */
    default void onLayoutChanged(BlockPos pos) {
    }
}
