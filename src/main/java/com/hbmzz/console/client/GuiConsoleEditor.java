package com.hbmzz.console.client;

import java.util.List;

import com.hbmzz.console.api.ConsoleApi;
import com.hbmzz.console.api.IConsoleWidgetRenderer;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.net.PacketConsoleAction;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/**
 * 控制台<b>编辑界面</b>：拖元件、增删元件、改面板尺寸和配色。
 *
 * <h3>★ 拖拽怎么算</h3>
 * 按下 → 选中并记下"按下时鼠标和元件左上角的偏移"；拖动 → 元件跟着鼠标走，
 * <b>按格吸附</b>（半格以内的移动不算）；松手 → 把最终位置发���服务端。
 * <p>
 * 吸附到格是必须的：面板的布局是格网，元件坐标存的是格号。
 * 不吸附的话拖出来一堆 3.7 格、5.2 格的位置，别的 Mod 读布局会一脸问号。
 *
 * <h3>★ 编辑同样是服务端权威</h3>
 * 界面里的拖动只是本地预览，松手才发包；服务端验过（距离、类型、边界）才落库。
 */
public class GuiConsoleEditor extends GuiConsole {

    private static final int ID_ADD_GAUGE = 200;
    private static final int ID_ADD_TOGGLE = 201;
    private static final int ID_ADD_PUSHROD = 202;
    private static final int ID_ADD_SLIDER = 203;
    private static final int ID_DEL = 210;
    private static final int ID_W_MINUS = 211;
    private static final int ID_W_PLUS = 212;
    private static final int ID_H_MINUS = 213;
    private static final int ID_H_PLUS = 214;
    private static final int ID_PALETTE = 215;
    private static final int ID_DONE = 216;

    /** 当前选中的元件下标，-1 = 没选 */
    private int selected = -1;
    /** 拖动起点 */
    private int dragIndex = -1;
    private int dragOffsetX;
    private int dragOffsetY;
    private boolean dragging;

    public GuiConsoleEditor(TileConsole tile) {
        super(tile);
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        int y = this.height - 28;
        buttonList.add(new GuiButton(ID_ADD_GAUGE, 6, y, 60, 20, "仪表"));
        buttonList.add(new GuiButton(ID_ADD_TOGGLE, 70, y, 60, 20, "开关"));
        buttonList.add(new GuiButton(ID_ADD_PUSHROD, 134, y, 60, 20, "推杆"));
        buttonList.add(new GuiButton(ID_ADD_SLIDER, 198, y, 60, 20, "滑块"));
        buttonList.add(new GuiButton(ID_DEL, 262, y, 40, 20, "删除"));
        buttonList.add(new GuiButton(ID_W_MINUS, this.width - 172, y, 20, 20, "W-"));
        buttonList.add(new GuiButton(ID_W_PLUS, this.width - 150, y, 20, 20, "W+"));
        buttonList.add(new GuiButton(ID_H_MINUS, this.width - 128, y, 20, 20, "H-"));
        buttonList.add(new GuiButton(ID_H_PLUS, this.width - 106, y, 20, 20, "H+"));
        buttonList.add(new GuiButton(ID_PALETTE, this.width - 84, y, 60, 20, "配色"));
        buttonList.add(new GuiButton(ID_DONE, this.width - 22, y, 20, 20, "×"));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // ★ 拖动时元件要<b>跟着鼠标走</b>（本地预览）。
        //   这个版本没有 mouseDragged（1.12 的 GuiScreen 没这个回调），
        //   但 mouseX/mouseY 每帧都在更新，所以在 drawScreen 里算一次就够。
        applyDrag(mouseX, mouseY);
        super.drawScreen(mouseX, mouseY, partialTicks);
        ConsolePanelState s = state();
        if (s == null) {
            return;
        }
        int px = panelX();
        int py = panelY();
        // 选中框
        if (selected >= 0 && selected < s.widgets().size()) {
            ConsoleWidgetState w = s.widgets().get(selected);
            Gui.drawRect(px + w.x * CELL - 1, py + w.y * CELL - 1,
                    px + (w.x + w.w) * CELL + 1, py + (w.y + w.h) * CELL + 1, 0xE0A32E);
        }
        this.fontRenderer.drawString("编辑：拖动元件 · 选中后「删除」 · 尺寸 " + s.getWidth() + "×" + s.getHeight(),
                8, this.height - 40, 0xFFFFFF);
        // 提示当前选中元件的信息
        if (selected >= 0 && selected < s.widgets().size()) {
            ConsoleWidgetState w = s.widgets().get(selected);
            this.fontRenderer.drawString("选中：" + typeName(w.type) + "  通道 " + w.channel
                    + "  值 " + w.value, 8, this.height - 52, 0xE0A32E);
        }
    }

    private String typeName(String id) {
        com.hbmzz.console.api.ConsoleWidgetType t = ConsoleApi.type(id);
        return t == null ? id : t.displayName();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        ConsolePanelState s = state();
        if (s == null || tile == null) {
            return;
        }
        switch (b.id) {
            case ID_ADD_GAUGE:
                sendAdd(ConsoleSpec.TYPE_GAUGE, 3, 3);
                break;
            case ID_ADD_TOGGLE:
                sendAdd(ConsoleSpec.TYPE_TOGGLE, 2, 2);
                break;
            case ID_ADD_PUSHROD:
                sendAdd(ConsoleSpec.TYPE_PUSHROD, 2, 3);
                break;
            case ID_ADD_SLIDER:
                sendAdd(ConsoleSpec.TYPE_SLIDER, 3, 2);
                break;
            case ID_DEL:
                if (selected >= 0) {
                    sendEdit(3, selected, "", 0, 0, 1, 1, 0, 0, "");
                    selected = -1;
                }
                break;
            case ID_W_MINUS:
                sendSize(s.getWidth() - 1, s.getHeight());
                break;
            case ID_W_PLUS:
                sendSize(s.getWidth() + 1, s.getHeight());
                break;
            case ID_H_MINUS:
                sendSize(s.getWidth(), s.getHeight() - 1);
                break;
            case ID_H_PLUS:
                sendSize(s.getWidth(), s.getHeight() + 1);
                break;
            case ID_PALETTE:
                com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(
                        PacketConsoleAction.theme(tile.getPos(), (s.theme().palette + 1) % 3));
                break;
            case ID_DONE:
                this.mc.displayGuiScreen(null);
                break;
            default:
                break;
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        ConsolePanelState s = state();
        if (s == null) {
            return;
        }
        int px = panelX();
        int py = panelY();
        List<ConsoleWidgetState> widgets = s.widgets();
        // 从后往前找：后加的元件在上面
        for (int i = widgets.size() - 1; i >= 0; i--) {
            ConsoleWidgetState w = widgets.get(i);
            int x = px + w.x * CELL;
            int y = py + w.y * CELL;
            int ww = w.w * CELL;
            int hh = w.h * CELL;
            if (mouseX >= x && mouseX < x + ww && mouseY >= y && mouseY < y + hh) {
                selected = i;
                dragIndex = i;
                dragging = true;
                dragOffsetX = mouseX - x;
                dragOffsetY = mouseY - y;
                // 输出型元件在编辑界面里也能直接试一下手感
                IConsoleWidgetRenderer r = ConsoleApi.renderer(w.type);
                if (r != null && r.mouseClicked(this, w, mouseX, mouseY, button, x, y, ww, hh, w.value)) {
                    sendSetValue(i, w.value);
                    dragging = false;
                }
                return;
            }
        }
        selected = -1;
    }

    /** 把正在拖的元件挪到鼠标所在的那一格（只改本地，松手才发包） */
    private void applyDrag(int mouseX, int mouseY) {
        if (!dragging || dragIndex < 0) {
            return;
        }
        ConsolePanelState s = state();
        if (s == null || dragIndex >= s.widgets().size()) {
            return;
        }
        ConsoleWidgetState w = s.widgets().get(dragIndex);
        int px = panelX();
        int py = panelY();
        int nx = (mouseX - dragOffsetX - px) / CELL;
        int ny = (mouseY - dragOffsetY - py) / CELL;
        nx = Math.max(0, Math.min(s.getWidth() - w.w, nx));
        ny = Math.max(0, Math.min(s.getHeight() - w.h, ny));
        w.x = nx;
        w.y = ny;
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        applyDrag(mouseX, mouseY);
        if (dragging && dragIndex >= 0) {
            ConsolePanelState s = state();
            if (s != null && dragIndex < s.widgets().size()) {
                ConsoleWidgetState w = s.widgets().get(dragIndex);
                sendEdit(1, dragIndex, w.type, w.x, w.y, w.w, w.h, w.channel, w.gaugeMode, w.label);
            }
        }
        dragging = false;
        dragIndex = -1;
    }

    // ---------------------------------------------------------------- 发包

    private void sendAdd(String type, int w, int h) {
        ConsolePanelState s = state();
        if (s == null || tile == null) {
            return;
        }
        // 找一个空位放，别叠在一起
        int x = 0;
        int y = 0;
        outer:
        for (y = 0; y + h <= s.getHeight(); y++) {
            for (x = 0; x + w <= s.getWidth(); x++) {
                boolean free = true;
                for (ConsoleWidgetState o : s.widgets()) {
                    if (x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y) {
                        free = false;
                        break;
                    }
                }
                if (free) {
                    break outer;
                }
            }
        }
        sendEdit(0, -1, type, x, y, w, h, 0, ConsoleSpec.GAUGE_ANALOG, "");
    }

    private void sendEdit(int mode, int index, String type, int x, int y, int w, int h,
                          int channel, int gaugeMode, String label) {
        if (tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(PacketConsoleAction.edit(
                tile.getPos(), mode, index, type, x, y, w, h, channel, gaugeMode, label));
    }

    private void sendSize(int w, int h) {
        if (tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(
                PacketConsoleAction.size(tile.getPos(), w, h));
    }
}
