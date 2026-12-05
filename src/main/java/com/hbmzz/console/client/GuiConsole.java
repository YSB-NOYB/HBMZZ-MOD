package com.hbmzz.console.client;

import com.hbmzz.console.api.ConsoleApi;
import com.hbmzz.console.client.ConsoleSounds;
import com.hbmzz.console.client.ConsoleWidgetModels;
import com.hbmzz.console.api.IConsoleWidgetRenderer;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.net.PacketConsoleAction;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.math.BlockPos;

/**
 * 控制台<b>操作界面</b>：看仪表、扳开关、推推杆、拉滑块。
 *
 * <p>★ 界面只读客户端这份面板状态，操作一律发包给服务端改 ——
 * 客户端自己改本地那份只是"手感"，真正的值在服务端。
 * 否则两个玩家看同一块面板会看到不同的值。
 */
public class GuiConsole extends GuiScreen {

    /** 一格多少像素 */
    public static final int CELL = 14;

    protected final TileConsole tile;

    public GuiConsole(TileConsole tile) {
        this.tile = tile;
        this.width = 320;
        this.height = 240;
    }

    protected ConsolePanelState state() {
        return tile == null ? null : tile.state();
    }

    /** 面板左上角在界面上的位置 */
    protected int panelX() {
        ConsolePanelState s = state();
        int pw = s == null ? 0 : s.getWidth() * CELL;
        return (width - pw) / 2;
    }

    protected int panelY() {
        ConsolePanelState s = state();
        int ph = s == null ? 0 : s.getHeight() * CELL;
        return 24 + Math.max(0, (height - 60 - ph) / 2);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        ConsolePanelState s = state();
        if (s == null) {
            this.fontRenderer.drawString("控制台数据还没到", 8, 8, 0xFFFFFF);
            return;
        }
        ConsoleTheme theme = s.theme();
        int px = panelX();
        int py = panelY();
        int pw = s.getWidth() * CELL;
        int ph = s.getHeight() * CELL;

        // 底板 + 金属边框
        Gui.drawRect(px - 4, py - 4, px + pw + 4, py + ph + 4, theme.bezel());
        Gui.drawRect(px - 2, py - 2, px + pw + 2, py + ph + 2, theme.background());
        Gui.drawRect(px, py, px + pw, py + ph, theme.face());

        this.fontRenderer.drawString("控制台", 8, 8, theme.text());
        this.fontRenderer.drawString("通道：", width - 150, 8, theme.text());
        StringBuilder ch = new StringBuilder();
        for (int i = 0; i < ConsoleSpec.CHANNELS; i++) {
            if (i % 8 == 0) {
                ch.append(' ');
            }
            ch.append(s.value(i));
        }
        this.fontRenderer.drawString(ch.toString(), width - 110, 8, theme.accent());

        // 元件
        for (int i = 0; i < s.widgets().size(); i++) {
            ConsoleWidgetState w = s.widgets().get(i);
            IConsoleWidgetRenderer r = ConsoleApi.renderer(w.type);
            int x = px + w.x * CELL;
            int y = py + w.y * CELL;
            int ww = w.w * CELL;
            int hh = w.h * CELL;
            if (r == null) {
                Gui.drawRect(x, y, x + ww, y + hh, theme.lampOff());
                continue;
            }
            r.render(this, w, x, y, ww, hh, theme, w.value, false);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        ConsolePanelState s = state();
        if (s == null) {
            return;
        }
        int px = panelX();
        int py = panelY();
        for (int i = 0; i < s.widgets().size(); i++) {
            ConsoleWidgetState w = s.widgets().get(i);
            IConsoleWidgetRenderer r = ConsoleApi.renderer(w.type);
            if (r == null) {
                continue;
            }
            int x = px + w.x * CELL;
            int y = py + w.y * CELL;
            int ww = w.w * CELL;
            int hh = w.h * CELL;
            int old = w.value;
            if (r.mouseClicked(this, w, mouseX, mouseY, button, x, y, ww, hh, w.value)) {
                if (w.value != old) {
                    sendSetValue(i, w.value);
                    // ★ 操作音效：控件类型自己的"点击声"，社区可以换
                    ConsoleWidgetModels.Def def = ConsoleWidgetModels.get(w.type);
                    if (def != null) {
                        ConsoleSounds.play(def.click, 1.0F);
                    }
                }
                return;
            }
        }
    }

    /** 把一次操作发��服务端 */
    protected void sendSetValue(int index, int value) {
        if (tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(
                PacketConsoleAction.setValue(tile.getPos(), index, value));
    }
}
