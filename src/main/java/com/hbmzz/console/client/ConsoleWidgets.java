package com.hbmzz.console.client;

import com.hbmzz.console.api.ConsoleApi;
import com.hbmzz.console.api.IConsoleWidgetRenderer;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.math.MathHelper;

/**
 * 内置四种控件的画法与手感：模拟仪表 / 拨动开关 / 推杆 / 滑块。
 *
 * <p>★ 这些画法同时注册进 {@link ConsoleApi}：别的 Mod 注册的控件走同一套
 * {@link IConsoleWidgetRenderer} 接口，界面不区分"内置"还是"外来"。
 *
 * <p>配色全部取自 {@link ConsoleTheme}，所以换配色时整套面板一起变。
 */
public final class ConsoleWidgets {

    private ConsoleWidgets() {
    }

    /** 把内置控件注册进 API（客户端启动时调一次） */
    public static void register() {
        ConsoleApi.registerRenderer(ConsoleSpec.TYPE_GAUGE, new IConsoleWidgetRenderer() {
            @Override
            public void render(GuiScreen screen, ConsoleWidgetState state, int x, int y, int w, int h,
                               ConsoleTheme theme, int value, boolean selected) {
                drawGauge(screen, state, x, y, w, h, theme, value, selected);
            }
        });
        ConsoleApi.registerRenderer(ConsoleSpec.TYPE_TOGGLE, new IConsoleWidgetRenderer() {
            @Override
            public void render(GuiScreen screen, ConsoleWidgetState state, int x, int y, int w, int h,
                               ConsoleTheme theme, int value, boolean selected) {
                drawToggle(screen, state, x, y, w, h, theme, value, selected);
            }

            @Override
            public boolean mouseClicked(GuiScreen screen, ConsoleWidgetState state,
                                        int mouseX, int mouseY, int button,
                                        int x, int y, int w, int h, int value) {
                if (!inside(mouseX, mouseY, x, y, w, h)) {
                    return false;
                }
                state.value = value > 0 ? 0 : ConsoleSpec.VALUE_MAX;
                return true;
            }
        });
        ConsoleApi.registerRenderer(ConsoleSpec.TYPE_PUSHROD, new IConsoleWidgetRenderer() {
            @Override
            public void render(GuiScreen screen, ConsoleWidgetState state, int x, int y, int w, int h,
                               ConsoleTheme theme, int value, boolean selected) {
                drawPushrod(screen, state, x, y, w, h, theme, value, selected);
            }

            @Override
            public boolean mouseClicked(GuiScreen screen, ConsoleWidgetState state,
                                        int mouseX, int mouseY, int button,
                                        int x, int y, int w, int h, int value) {
                if (!inside(mouseX, mouseY, x, y, w, h)) {
                    return false;
                }
                // 点上半段 = 拉到底，下半段 = 收到顶
                state.value = mouseY < y + h / 2 ? ConsoleSpec.VALUE_MAX : 0;
                return true;
            }
        });
        ConsoleApi.registerRenderer(ConsoleSpec.TYPE_SLIDER, new IConsoleWidgetRenderer() {
            @Override
            public void render(GuiScreen screen, ConsoleWidgetState state, int x, int y, int w, int h,
                               ConsoleTheme theme, int value, boolean selected) {
                drawSlider(screen, state, x, y, w, h, theme, value, selected);
            }

            @Override
            public boolean mouseClicked(GuiScreen screen, ConsoleWidgetState state,
                                        int mouseX, int mouseY, int button,
                                        int x, int y, int w, int h, int value) {
                if (!inside(mouseX, mouseY, x, y, w, h)) {
                    return false;
                }
                state.value = valueFromX(mouseX, x, w);
                return true;
            }

            @Override
            public int valueFromDrag(ConsoleWidgetState state, int mouseX, int mouseY,
                                      int x, int y, int w, int h) {
                return valueFromX(mouseX, x, w);
            }
        });
    }

    // ---------------------------------------------------------------- 画法

    /** 模拟仪表：指针式 / 数字式 */
    public static void drawGauge(GuiScreen screen, ConsoleWidgetState state,
                                 int x, int y, int w, int h, ConsoleTheme theme,
                                 int value, boolean selected) {
        int face = theme.face();
        int bezel = theme.bezel();
        int accent = theme.accent();
        // 表盘底
        Gui.drawRect(x, y, x + w, y + h, face);
        border(screen, x, y, w, h, bezel, selected ? accent : bezel);
        if (state.gaugeMode == ConsoleSpec.GAUGE_DIGITAL) {
            // 数字式：中间显示数值
            String s = Integer.toString(value);
            net.minecraft.client.gui.FontRenderer fr = net.minecraft.client.Minecraft.getMinecraft().fontRenderer;
            fr.drawString(s, x + w / 2 - fr.getStringWidth(s) / 2, y + h / 2 - 4, theme.text());
            String ch = "ch" + state.channel;
            fr.drawString(ch, x + w / 2 - fr.getStringWidth(ch) / 2, y + h - 10, theme.text());
            return;
        }
        // 指针式：表盘中心在下方，扫 270°
        int cx = x + w / 2;
        int cy = y + h - 4;
        int r = Math.min(w / 2 - 2, h - 6);
        if (r <= 2) {
            return;
        }
        // 刻度
        for (int i = 0; i <= 4; i++) {
            double ang = Math.toRadians(-225.0D + i * 45.0D);
            int tx = cx + (int) (Math.cos(ang) * (r - 2));
            int ty = cy + (int) (Math.sin(ang) * (r - 2));
            screen.drawRect(tx - 1, ty - 1, tx + 1, ty + 1, theme.text());
        }
        // 指针
        double ang = Math.toRadians(-225.0D + (value / (double) ConsoleSpec.VALUE_MAX) * 270.0D);
        int nx = cx + (int) (Math.cos(ang) * (r - 1));
        int ny = cy + (int) (Math.sin(ang) * (r - 1));
        drawLine(screen, cx, cy, nx, ny, accent);
        screen.drawRect(cx - 1, cy - 1, cx + 1, cy + 1, theme.text());
    }

    /** 拨动开关：一个拨杆，通时亮 */
    public static void drawToggle(GuiScreen screen, ConsoleWidgetState state,
                                  int x, int y, int w, int h, ConsoleTheme theme,
                                  int value, boolean selected) {
        boolean on = value > 0;
        int bezel = theme.bezel();
        int accent = theme.accent();
        Gui.drawRect(x, y, x + w, y + h, theme.face());
        border(screen, x, y, w, h, selected ? accent : bezel, selected ? accent : bezel);
        int cx = x + w / 2;
        int baseY = y + h - 4;
        // 杆：断开时歪向一边
        int tx = cx + (on ? 0 : (w / 4));
        int ty = on ? baseY - (h - 10) : baseY - (h - 14);
        drawLine(screen, cx, baseY, tx, ty, on ? accent : theme.text());
        screen.drawRect(cx - 2, baseY - 2, cx + 2, baseY + 1, bezel);
        net.minecraft.client.gui.FontRenderer fr0 = net.minecraft.client.Minecraft.getMinecraft().fontRenderer;
        String ch0 = "ch" + state.channel;
        fr0.drawString(ch0, x + w / 2 - fr0.getStringWidth(ch0) / 2, y + 1, theme.text());
    }

    /** 推杆：一根竖着的杆，伸出长度 = 值 */
    public static void drawPushrod(GuiScreen screen, ConsoleWidgetState state,
                                   int x, int y, int w, int h, ConsoleTheme theme,
                                   int value, boolean selected) {
        Gui.drawRect(x, y, x + w, y + h, theme.face());
        border(screen, x, y, w, h, selected ? theme.accent() : theme.bezel(),
                selected ? theme.accent() : theme.bezel());
        int cx = x + w / 2;
        int top = y + 4;
        int bottom = y + h - 5;
        // 导轨
        screen.drawRect(cx - 1, top, cx + 1, bottom, theme.bezel());
        int len = (int) ((value / (double) ConsoleSpec.VALUE_MAX) * (bottom - top));
        int knobY = bottom - len;
        screen.drawRect(cx - 3, knobY - 3, cx + 3, knobY + 3,
                value > 0 ? theme.accent() : theme.text());
        net.minecraft.client.gui.FontRenderer fr1 = net.minecraft.client.Minecraft.getMinecraft().fontRenderer;
        String v1 = Integer.toString(value);
        fr1.drawString(v1, x + w / 2 - fr1.getStringWidth(v1) / 2, y + h - 10, theme.text());
    }

    /** 滑块：横轨 + 滑块 */
    public static void drawSlider(GuiScreen screen, ConsoleWidgetState state,
                                  int x, int y, int w, int h, ConsoleTheme theme,
                                  int value, boolean selected) {
        Gui.drawRect(x, y, x + w, y + h, theme.face());
        border(screen, x, y, w, h, selected ? theme.accent() : theme.bezel(),
                selected ? theme.accent() : theme.bezel());
        int cy = y + h / 2;
        int left = x + 4;
        int right = x + w - 4;
        screen.drawRect(left, cy - 1, right, cy + 1, theme.bezel());
        int kx = left + (int) ((value / (double) ConsoleSpec.VALUE_MAX) * (right - left));
        screen.drawRect(kx - 2, cy - 5, kx + 2, cy + 5,
                value > 0 ? theme.accent() : theme.text());
        net.minecraft.client.gui.FontRenderer fr2 = net.minecraft.client.Minecraft.getMinecraft().fontRenderer;
        String v2 = Integer.toString(value);
        fr2.drawString(v2, x + w / 2 - fr2.getStringWidth(v2) / 2, y + 1, theme.text());
    }

    /** 文字标签 */
    public static void drawLabel(GuiScreen screen, ConsoleWidgetState state,
                                 int x, int y, int w, int h, ConsoleTheme theme,
                                 int value, boolean selected) {
        net.minecraft.client.Minecraft.getMinecraft().fontRenderer.drawString(state.label == null ? "" : state.label,
                x + 2, y + 2, theme.text());
    }

    // ---------------------------------------------------------------- 小工具

    private static void border(GuiScreen screen, int x, int y, int w, int h, int color, int line) {
        screen.drawRect(x, y, x + w, y + 1, line);
        screen.drawRect(x, y + h - 1, x + w, y + h, line);
        screen.drawRect(x, y, x + 1, y + h, line);
        screen.drawRect(x + w - 1, y, x + w, y + h, line);
    }

    private static void drawLine(GuiScreen screen, int x0, int y0, int x1, int y1, int color) {
        // 简单直线：够表针和拨杆用
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0;
        int y = y0;
        while (true) {
            screen.drawRect(x, y, x + 1, y + 1, color);
            if (x == x1 && y == y1) {
                break;
            }
            int e2 = err << 1;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int valueFromX(int mouseX, int x, int w) {
        int left = x + 4;
        int right = x + w - 4;
        if (right <= left) {
            return 0;
        }
        int t = MathHelper.clamp(mouseX - left, 0, right - left);
        return Math.round((t / (float) (right - left)) * ConsoleSpec.VALUE_MAX);
    }
}
