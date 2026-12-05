package com.hbmzz.console.client;

import java.util.List;

import com.hbmzz.console.api.ConsoleApi;
import com.hbmzz.console.api.IConsoleWidgetRenderer;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.net.PacketConsoleAction;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;

/**
 * 控制台<b>编辑界面</b>：照 CCP 的编辑器做，两屏。
 *
 * <h3>第一屏：布局</h3>
 * 拖元件、增删元件、改面板尺寸、<b>改面板姿态</b>（平放 / 倾斜 / 上下翻转）、
 * <b>挪面板</b>（四边裁剪）、改面板高端高度。
 *
 * <h3>第二屏：控件属性（工作流）</h3>
 * 选中一个元件后点「属性」进来：通道号、<b>取反</b>、<b>量程</b>、
 * <b>模式</b>（保持 / 脉冲 / 边沿）、<b>互锁</b>、仪表样式、标签文字。
 *
 * <h3>★ 面板几何（照 CCP 的那套）</h3>
 * <ul>
 *   <li>a/b/c/d：斜板在方块面上四边的裁剪 → 决定板子占多大、偏在哪；</li>
 *   <li>height：斜板高端的高度（0 = 完全贴面）；</li>
 *   <li>angle：倾角（0 = 平放的台面，&gt;0 = 斜着的操作台）；</li>
 *   <li>up/down：板朝上还是朝下（天花板上的面板朝下）。</li>
 * </ul>
 * 公式和 CCP 完全一样：{@code h(z) = (H − 0.5·tanα) + tanα·z}。
 *
 * <h3>★ 编辑依然是服务端权威</h3>
 * 界面里的操作只是本地预览，落库前服务端要验（距离、类型、边界、几何范围）。
 */
public class GuiConsoleEditor extends GuiConsole {

    // 第一屏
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
    // 姿态 / 几何
    private static final int ID_FLAT = 220;
    private static final int ID_TILT_MINUS = 221;
    private static final int ID_TILT_PLUS = 222;
    private static final int ID_FLIP = 223;
    private static final int ID_OFF_LEFT = 224;
    private static final int ID_OFF_RIGHT = 225;
    private static final int ID_OFF_BACK = 226;
    private static final int ID_OFF_FRONT = 227;
    private static final int ID_PH_MINUS = 228;
    private static final int ID_PH_PLUS = 229;
    private static final int ID_PROPS = 230;
    // 第二屏：属性
    private static final int ID_BACK = 300;
    private static final int ID_CH_MINUS = 301;
    private static final int ID_CH_PLUS = 302;
    private static final int ID_INVERT = 303;
    private static final int ID_WMODE = 304;
    private static final int ID_SCALE_MINUS = 305;
    private static final int ID_SCALE_PLUS = 306;
    private static final int ID_LOCK_MINUS = 307;
    private static final int ID_LOCK_PLUS = 308;
    private static final int ID_GAUGE = 309;

    /** 当前选中的元件下标，-1 = 没选 */
    private int selected = -1;
    private int dragIndex = -1;
    private int dragOffsetX;
    private int dragOffsetY;
    private boolean dragging;
    /** 是否在"属性屏" */
    private boolean propMode;
    /** 标签输入框（属性屏） */
    private GuiTextField labelField;

    public GuiConsoleEditor(TileConsole tile) {
        super(tile);
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.labelField = null;
        if (propMode) {
            initPropButtons();
            return;
        }
        int y = this.height - 28;
        int y2 = this.height - 46;
        buttonList.add(new GuiButton(ID_ADD_GAUGE, 4, y, 46, 20, "仪表"));
        buttonList.add(new GuiButton(ID_ADD_TOGGLE, 52, y, 46, 20, "开关"));
        buttonList.add(new GuiButton(ID_ADD_PUSHROD, 100, y, 46, 20, "推杆"));
        buttonList.add(new GuiButton(ID_ADD_SLIDER, 148, y, 46, 20, "滑块"));
        buttonList.add(new GuiButton(ID_DEL, 196, y, 40, 20, "删除"));
        buttonList.add(new GuiButton(ID_PROPS, 238, y, 46, 20, "属性"));
        buttonList.add(new GuiButton(ID_DONE, this.width - 22, y, 18, 20, "X"));
        buttonList.add(new GuiButton(ID_W_MINUS, 4, y2, 24, 18, "W-"));
        buttonList.add(new GuiButton(ID_W_PLUS, 30, y2, 24, 18, "W+"));
        buttonList.add(new GuiButton(ID_H_MINUS, 56, y2, 24, 18, "H-"));
        buttonList.add(new GuiButton(ID_H_PLUS, 82, y2, 24, 18, "H+"));
        buttonList.add(new GuiButton(ID_FLAT, 108, y2, 34, 18, "平放"));
        buttonList.add(new GuiButton(ID_TILT_MINUS, 144, y2, 34, 18, "斜-"));
        buttonList.add(new GuiButton(ID_TILT_PLUS, 180, y2, 34, 18, "斜+"));
        buttonList.add(new GuiButton(ID_FLIP, 216, y2, 34, 18, "翻转"));
        buttonList.add(new GuiButton(ID_OFF_LEFT, 252, y2, 30, 18, "<"));
        buttonList.add(new GuiButton(ID_OFF_RIGHT, 284, y2, 30, 18, ">"));
        buttonList.add(new GuiButton(ID_OFF_BACK, 316, y2, 30, 18, "^"));
        buttonList.add(new GuiButton(ID_OFF_FRONT, 348, y2, 30, 18, "v"));
        buttonList.add(new GuiButton(ID_PH_MINUS, 380, y2, 30, 18, "低-"));
        buttonList.add(new GuiButton(ID_PH_PLUS, 412, y2, 30, 18, "高+"));
    }

    private void initPropButtons() {
        int y = this.height - 28;
        buttonList.add(new GuiButton(ID_BACK, 4, y, 46, 20, "返回"));
        buttonList.add(new GuiButton(ID_CH_MINUS, 52, y, 46, 20, "通道-"));
        buttonList.add(new GuiButton(ID_CH_PLUS, 100, y, 46, 20, "通道+"));
        buttonList.add(new GuiButton(ID_INVERT, 148, y, 46, 20, "取反"));
        buttonList.add(new GuiButton(ID_WMODE, 196, y, 46, 20, "模式"));
        buttonList.add(new GuiButton(ID_SCALE_MINUS, 244, y, 46, 20, "量程-"));
        buttonList.add(new GuiButton(ID_SCALE_PLUS, 292, y, 46, 20, "量程+"));
        buttonList.add(new GuiButton(ID_LOCK_MINUS, 340, y, 46, 20, "互锁-"));
        buttonList.add(new GuiButton(ID_LOCK_PLUS, 388, y, 46, 20, "互锁+"));
        buttonList.add(new GuiButton(ID_GAUGE, 4, this.height - 46, 46, 18, "仪表样式"));
        labelField = new GuiTextField(0, this.fontRenderer, 56, this.height - 46, 160, 16);
        labelField.setMaxStringLength(32);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (!propMode) {
            applyDrag(mouseX, mouseY);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        ConsolePanelState s = state();
        if (s == null) {
            return;
        }
        if (propMode) {
            ConsoleWidgetState w = selected >= 0 && selected < s.widgets().size()
                    ? s.widgets().get(selected) : null;
            if (w == null) {
                this.fontRenderer.drawString("没有选中的元件", 8, this.height - 62, 0xFF5555);
            } else {
                this.fontRenderer.drawString(typeName(w.type)
                        + "  通道 " + w.channel
                        + "  " + (w.invert ? "取反" : "不取反")
                        + "  模式 " + modeName(w.mode)
                        + "  量程 " + (w.scaleMax < 0 ? "直出" : ("0-" + w.scaleMax))
                        + "  互锁 " + (w.interlock < 0 ? "无" : ("ch" + w.interlock)),
                        8, this.height - 62, 0xE0A32E);
            }
            if (labelField != null) {
                labelField.drawTextBox();
            }
            return;
        }
        int px = panelX();
        int py = panelY();
        if (selected >= 0 && selected < s.widgets().size()) {
            ConsoleWidgetState w = s.widgets().get(selected);
            Gui.drawRect(px + w.x * CELL - 1, py + w.y * CELL - 1,
                    px + (w.x + w.w) * CELL + 1, py + (w.y + w.h) * CELL + 1, 0xE0A32E);
        }
        this.fontRenderer.drawString("拖动摆位 · 面板 " + s.getWidth() + "X" + s.getHeight()
                + " 格 · 倾角 " + Math.round(s.tiltDeg()) + "° · 高端 "
                + String.format("%.2f", s.panelHeight())
                + (s.faceUp() ? " · 朝上" : " · 朝下"),
                4, this.height - 62, 0xFFFFFF);
    }

    private String typeName(String id) {
        com.hbmzz.console.api.ConsoleWidgetType t = ConsoleApi.type(id);
        return t == null ? id : t.displayName();
    }

    private String modeName(int m) {
        switch (m) {
            case ConsoleSpec.MODE_PULSE:
                return "脉冲";
            case ConsoleSpec.MODE_EDGE:
                return "边沿";
            default:
                return "保持";
        }
    }

    @Override
    public void actionPerformed(GuiButton b) {
        ConsolePanelState s = state();
        if (s == null || tile == null) {
            return;
        }
        if (propMode) {
            actionProp(b, s);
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
                    sendEdit(5, selected, "", 0, 0, 1, 1, 0, 0, "");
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
            case ID_FLAT:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight(), 0.0F, s.faceUp());
                break;
            case ID_TILT_MINUS:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight(), s.tiltDeg() - ConsoleSpec.TILT_STEP_DEG, s.faceUp());
                break;
            case ID_TILT_PLUS:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight(), s.tiltDeg() + ConsoleSpec.TILT_STEP_DEG, s.faceUp());
                break;
            case ID_FLIP:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight(), s.tiltDeg(), !s.faceUp());
                break;
            case ID_OFF_LEFT:
                sendGeometry(s.aOff() + ConsoleSpec.OFF_STEP, s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight(), s.tiltDeg(), s.faceUp());
                break;
            case ID_OFF_RIGHT:
                sendGeometry(s.aOff(), s.bOff(), s.cOff() + ConsoleSpec.OFF_STEP, s.dOff(),
                        s.panelHeight(), s.tiltDeg(), s.faceUp());
                break;
            case ID_OFF_BACK:
                sendGeometry(s.aOff(), s.bOff() + ConsoleSpec.OFF_STEP, s.cOff(), s.dOff(),
                        s.panelHeight(), s.tiltDeg(), s.faceUp());
                break;
            case ID_OFF_FRONT:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff() + ConsoleSpec.OFF_STEP,
                        s.panelHeight(), s.tiltDeg(), s.faceUp());
                break;
            case ID_PH_MINUS:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight() - 0.1F, s.tiltDeg(), s.faceUp());
                break;
            case ID_PH_PLUS:
                sendGeometry(s.aOff(), s.bOff(), s.cOff(), s.dOff(),
                        s.panelHeight() + 0.1F, s.tiltDeg(), s.faceUp());
                break;
            case ID_PROPS:
                propMode = true;
                initGui();
                break;
            case ID_DONE:
                this.mc.displayGuiScreen(null);
                break;
            default:
                break;
        }
    }

    /** 属性屏的按钮 */
    private void actionProp(GuiButton b, ConsolePanelState s) {
        ConsoleWidgetState w = selected >= 0 && selected < s.widgets().size()
                ? s.widgets().get(selected) : null;
        if (b.id == ID_BACK) {
            propMode = false;
            initGui();
            return;
        }
        if (w == null) {
            return;
        }
        int ch = w.channel;
        boolean inv = w.invert;
        int smin = w.scaleMin;
        int smax = w.scaleMax;
        int wm = w.mode;
        int lock = w.interlock;
        int gm = w.gaugeMode;
        switch (b.id) {
            case ID_CH_MINUS:
                ch = ConsoleSpec.clampChannel(ch - 1);
                break;
            case ID_CH_PLUS:
                ch = ConsoleSpec.clampChannel(ch + 1);
                break;
            case ID_INVERT:
                inv = !inv;
                break;
            case ID_WMODE:
                wm = (wm + 1) % 3;
                break;
            case ID_SCALE_MINUS:
                smax = smax < 0 ? 15 : Math.max(0, smax - 1);
                break;
            case ID_SCALE_PLUS:
                smax = Math.min(15, smax + 1);
                break;
            case ID_LOCK_MINUS:
                lock = lock < 0 ? ConsoleSpec.CHANNEL_MAX : lock - 1;
                break;
            case ID_LOCK_PLUS:
                lock = lock >= ConsoleSpec.CHANNEL_MAX ? -1 : lock + 1;
                break;
            case ID_GAUGE:
                gm = (gm + 1) % 2;
                break;
            default:
                return;
        }
        String lb = labelField != null ? labelField.getText() : w.label;
        sendProps(ch, inv, smin, smax, wm, lock, gm, lb);
    }

    @Override
    public void keyTyped(char c, int keyCode) throws java.io.IOException {
        if (propMode && labelField != null && labelField.isFocused()) {
            // ★ textboxKeyTyped 自己会处理退格，别在外面再来一次
            labelField.textboxKeyTyped(c, keyCode);
            return;
        }
        super.keyTyped(c, keyCode);
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int button) {
        if (propMode) {
            if (labelField != null) {
                labelField.mouseClicked(mouseX, mouseY, button);
            }
            super.mouseClicked(mouseX, mouseY, button);
            return;
        }
        ConsolePanelState s = state();
        if (s == null) {
            return;
        }
        int px = panelX();
        int py = panelY();
        List<ConsoleWidgetState> widgets = s.widgets();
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

    // ---------------------------------------------------------------- 发包

    private void sendAdd(String type, int w, int h) {
        ConsolePanelState s = state();
        if (s == null || tile == null) {
            return;
        }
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

    private void sendGeometry(float a, float b, float c, float d,
                              float height, float tilt, boolean up) {
        if (tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(
                PacketConsoleAction.geometry(tile.getPos(), a, b, c, d, height, tilt, up));
    }

    private void sendProps(int channel, boolean invert, int scaleMin, int scaleMax,
                            int workMode, int interlock, int gaugeMode, String label) {
        if (tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToServer(PacketConsoleAction.widgetProps(
                tile.getPos(), selected, channel, invert, scaleMin, scaleMax,
                workMode, interlock, gaugeMode, label));
    }
}
