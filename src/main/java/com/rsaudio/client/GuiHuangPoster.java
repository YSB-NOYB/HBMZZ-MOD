package com.rsaudio.client;

import com.rsaudio.Config;
import com.rsaudio.block.BlockHuangPoster;
import com.rsaudio.network.PacketHandler;
import com.rsaudio.network.PacketHuangPosterSet;
import com.rsaudio.tile.TileHuangPoster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 纪念挂画自定义图片界面（斧头潜行右键打开）。
 *
 * <p>左边选页，右边列出 {@code config/rsaudio/poster/} 下的图片文件，点一张就绑到
 * 当前页并发包给服务端（服务端同步给所有人）。"内置画面"= 取消绑定，恢复原图。
 * 图片文件只在客户端本地读取，界面里只显示文件名、不解码 —— 真正画到墙上的是
 * HuangPosterWorldRenderer。</p>
 */
public class GuiHuangPoster extends GuiScreen {

    private static final int W = 420;
    private static final int H = 260;
    private static final int ROW_H = 16;
    private static final int LIST_TOP = 56;
    private static final int LIST_BOTTOM_PAD = 34;

    private static final int ID_PREV_PAGE = 100;
    private static final int ID_NEXT_PAGE = 101;
    private static final int ID_DONE = 102;
    private static final int ID_CHANT = 103;

    private static final int AMBER = 0xFFFFB03A;
    private static final int MINT = 0xFF5FD9C0;
    private static final int DIM = 0xFF9A9186;
    private static final int WHITE = 0xFFEDE6D6;

    private final BlockPos pos;
    private int page;
    private List<String> files = new ArrayList<String>();
    private int scroll;
    private int left;
    private int top;
    private int listX;
    private int listW;
    private String notice = "";

    public GuiHuangPoster(BlockPos pos) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        TileHuangPoster te = tile();
        this.page = te == null ? 0 : te.getPage();
        reload();
    }

    private TileHuangPoster tile() {
        World world = Minecraft.getMinecraft().world;
        if (world == null) {
            return null;
        }
        TileEntity te = world.getTileEntity(pos);
        return te instanceof TileHuangPoster ? (TileHuangPoster) te : null;
    }

    private void reload() {
        files.clear();
        java.io.File dir = Config.getPosterDir();
        java.io.File[] arr = dir.listFiles();
        if (arr != null) {
            for (java.io.File f : arr) {
                String n = f.getName().toLowerCase();
                if (f.isFile() && (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                        || n.endsWith(".gif") || n.endsWith(".bmp"))) {
                    files.add(f.getName());
                }
            }
        }
        Collections.sort(files, String.CASE_INSENSITIVE_ORDER);
        if (scroll >= files.size()) {
            scroll = 0;
        }
    }

    @Override
    public void initGui() {
        this.left = (this.width - W) / 2;
        this.top = (this.height - H) / 2;
        this.listX = this.left + 84;
        this.listW = W - 84 - 14;
        this.buttonList.clear();
        this.buttonList.add(new GuiButton(ID_PREV_PAGE, this.left + 10, this.top + 44, 30, 16, "<"));
        this.buttonList.add(new GuiButton(ID_NEXT_PAGE, this.left + 46, this.top + 44, 30, 16, ">"));
        this.buttonList.add(new GuiButton(ID_CHANT, this.left + W - 96, this.top + H - 26, 82, 18, "♪ 念黄师"));
        this.buttonList.add(new GuiButton(ID_DONE, this.left + W / 2 - 40, this.top + H - 26, 80, 18, "完成"));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == ID_PREV_PAGE) {
            page = (page + BlockHuangPoster.PAGES - 1) % BlockHuangPoster.PAGES;
        } else if (button.id == ID_NEXT_PAGE) {
            page = (page + 1) % BlockHuangPoster.PAGES;
        } else if (button.id == ID_CHANT) {
            // 彩蛋挪到这里：想听才点，不再每次翻页自动唱
            HuangChantController.play(pos);
            notice = "已播放「念黄师」";
        } else if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(null);
        }
    }

    @Override
    protected void mouseClicked(int mx, int my, int btn) throws IOException {
        super.mouseClicked(mx, my, btn);
        if (btn != 0) {
            return;
        }
        int rows = (LIST_BOTTOM_PAD == 0) ? 0 : (H - LIST_TOP - LIST_BOTTOM_PAD) / ROW_H;
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx < 0 || idx > files.size()) {
                continue;
            }
            int ry = this.top + LIST_TOP + i * ROW_H;
            if (my < ry || my >= ry + ROW_H || mx < listX || mx >= listX + listW) {
                continue;
            }
            String name = idx == 0 ? "" : files.get(idx - 1);
            bind(name);
            return;
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = org.lwjgl.input.Mouse.getEventDWheel();
        if (d == 0) {
            return;
        }
        d = d > 0 ? 1 : -1;
        int rows = (H - LIST_TOP - LIST_BOTTOM_PAD) / ROW_H;
        int max = Math.max(0, files.size() + 1 - rows);
        scroll = Math.max(0, Math.min(max, scroll - (d > 0 ? 1 : -1)));
    }

    private void bind(String fileName) {
        PacketHandler.INSTANCE.sendToServer(new PacketHuangPosterSet(pos, page, fileName));
        notice = fileName.isEmpty() ? "第 " + (page + 1) + " 页已恢复内置画面"
                : "第 " + (page + 1) + " 页 -> " + fileName + "（已同步给所有人）";
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        drawRect(this.left, this.top, this.left + W, this.top + H, 0xFF1A1712);
        drawRect(this.left, this.top, this.left + W, this.top + 1, AMBER);

        this.fontRenderer.drawString("纪念挂画 · 自定义图片", this.left + 10, this.top + 10, AMBER);
        this.fontRenderer.drawString("斧头潜行右键打开。选图片绑到当前页，所有玩家同步显示。",
                this.left + 10, this.top + 24, DIM);
        this.fontRenderer.drawString("多块相邻画像绑同一张图 → 自动拼成大图；普通右键翻页。",
                this.left + 10, this.top + 38, DIM);

        this.fontRenderer.drawString("页码：", this.left + 10, this.top + 63, DIM);
        this.fontRenderer.drawString((page + 1) + " / " + BlockHuangPoster.PAGES,
                this.left + 82, this.top + 63, WHITE);

        TileHuangPoster te = tile();
        String cur = te == null ? null : te.getCustom(page);
        this.fontRenderer.drawString("当前：" + (cur == null ? "内置画面" : cur),
                this.left + 10, this.top + 80, cur == null ? DIM : MINT);

        // 文件列表（第 0 行是"内置画面/取消绑定"）
        int rows = (H - LIST_TOP - LIST_BOTTOM_PAD) / ROW_H;
        drawRect(listX - 2, this.top + LIST_TOP - 2, listX + listW + 2,
                this.top + LIST_TOP + rows * ROW_H + 2, 0xFF0E0C09);
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx > files.size()) {
                break;
            }
            int ry = this.top + LIST_TOP + i * ROW_H;
            String name = idx == 0 ? "[ 内置画面 / 取消绑定 ]" : files.get(idx - 1);
            boolean hover = mx >= listX && mx < listX + listW && my >= ry && my < ry + ROW_H;
            if (hover) {
                drawRect(listX, ry, listX + listW, ry + ROW_H, 0xFF2E4A2E);
            }
            int color = idx == 0 ? DIM : WHITE;
            this.fontRenderer.drawString(name, listX + 4, ry + 3, color);
        }
        if (files.isEmpty()) {
            this.fontRenderer.drawString("把图片放进 config/rsaudio/poster/ 后重开此界面",
                    listX + 4, this.top + LIST_TOP + 4, 0xFFC08A72);
        }

        this.fontRenderer.drawString(notice, this.left + 10, this.top + H - 42, MINT);
        super.drawScreen(mx, my, partial);
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
    }
}
