package com.hbmzz.console.api;

import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import net.minecraft.client.gui.GuiScreen;

/**
 * 控件的画法与手感 —— 客户端侧注册。
 *
 * <p>★ 别的 Mod 注册了 {@link ConsoleWidgetType} 之后，再注册一个本接口的实现，
 * 它的控件就能出现在面板上、能点、能拖。
 *
 * <p>坐标一律是<b>界面像素</b>：{@code (x, y)} 是控件左上角，{@code (w, h)} 是控件大小。
 */
public interface IConsoleWidgetRenderer {

    /**
     * 画一个控件。
     *
     * @param screen  当前界面
     * @param state   元件状态（位置、通道、标签……）
     * @param value   当前值 0..15
     * @param selected 是否被选中（编辑界面用）
     */
    void render(GuiScreen screen, ConsoleWidgetState state, int x, int y, int w, int h,
                ConsoleTheme theme, int value, boolean selected);

    /**
     * 点了一下。返回 true 表示"点中了，界面别再处理这次点击"。
     * <p>
     * 输出型控件（开关/推杆/滑块）在这里改值并返回 true 即可。
     */
    default boolean mouseClicked(GuiScreen screen, ConsoleWidgetState state,
                                 int mouseX, int mouseY, int button,
                                 int x, int y, int w, int h, int value) {
        return false;
    }

    /**
     * 拖动（滑块用）。返回新的值，返回 -1 表示"这次拖动不改变值"。
     */
    default int valueFromDrag(ConsoleWidgetState state, int mouseX, int mouseY,
                               int x, int y, int w, int h) {
        return -1;
    }
}
