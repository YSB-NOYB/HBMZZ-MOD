/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * See NOTICE.md for third-party provenance.
 */

package com.hbmzz.client;

import com.hbmzz.network.DfcOverriderConfigMessage;
import com.hbmzz.network.NetworkHandler;
import com.hbmzz.tile.TileEntityDfcOverrider;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.io.IOException;

/**
 * DFC 霸屏器配置窗口：编辑目标内容、颜色、持续时长。
 *
 * <p>保存只把配置写进方块实体（服务端权威校验后回同步）；触发由红石上升沿或
 * 方块普通右键完成，所以这个窗口只管"写什么"，不管"何时发"。</p>
 */
public class GuiDfcOverrider extends GuiScreen {

    private static final int W = 340;
    private static final int H = 210;
    private static final int AMBER = 0xFFFFB03A;
    private static final int DIM = 0xFF8894A0;
    private static final int MINT = 0xFF43D9A3;

    /** 常见颜色：红 / 橙 / 黄 / 绿 / 青 / 蓝 / 紫 / 品红 / 白。 */
    private static final int[] COLORS = {
            0xFFFF3B30, 0xFFFF9500, 0xFFFFE600, 0xFF34C759,
            0xFF00C7BE, 0xFF3A7BFF, 0xFFAF52DE, 0xFFFF2DAA, 0xFFFFFFFF
    };
    private static final String[] COLOR_NAMES = {
            "红", "橙", "黄", "绿", "青", "蓝", "紫", "品红", "白"
    };

    private static final int ID_COLOR = 0;
    private static final int ID_SAVE = 1;
    private static final int ID_DONE = 2;

    private final BlockPos pos;
    private GuiTextField textField;
    private GuiTextField ticksField;
    private int colorIndex;
    private int left;
    private int top;
    private String notice = "";

    public GuiDfcOverrider(BlockPos pos) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        TileEntityDfcOverrider te = tile();
        this.colorIndex = nearestColor(te == null ? TileEntityDfcOverrider.DEFAULT_COLOR : te.getColor());
    }

    private TileEntityDfcOverrider tile() {
        World world = net.minecraft.client.Minecraft.getMinecraft().world;
        if (world == null) {
            return null;
        }
        TileEntity te = world.getTileEntity(pos);
        return te instanceof TileEntityDfcOverrider ? (TileEntityDfcOverrider) te : null;
    }

    private static int nearestColor(int c) {
        int best = 0;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < COLORS.length; i++) {
            int a = COLORS[i];
            int d = Math.abs(((a >> 16) & 0xFF) - ((c >> 16) & 0xFF))
                    + Math.abs(((a >> 8) & 0xFF) - ((c >> 8) & 0xFF))
                    + Math.abs((a & 0xFF) - (c & 0xFF));
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    @Override
    public void initGui() {
        this.left = (this.width - W) / 2;
        this.top = (this.height - H) / 2;
        this.buttonList.clear();
        TileEntityDfcOverrider te = tile();
        String text = te == null ? TileEntityDfcOverrider.DEFAULT_TEXT : te.getText();
        int ticks = te == null ? TileEntityDfcOverrider.DEFAULT_TICKS : te.getTicks();

        this.textField = new GuiTextField(0, this.fontRenderer, this.left + 12, this.top + 40, W - 24, 20);
        this.textField.setMaxStringLength(64);
        this.textField.setText(text);
        this.textField.setFocused(true);

        this.ticksField = new GuiTextField(1, this.fontRenderer, this.left + 12, this.top + 104, 90, 20);
        this.ticksField.setMaxStringLength(6);
        this.ticksField.setText(String.valueOf(ticks));

        this.buttonList.add(new GuiButton(ID_COLOR, this.left + 12, this.top + 78, W - 24, 20, colorLabel()));
        this.buttonList.add(new GuiButton(ID_SAVE, this.left + 12, this.top + 148, 150, 20, "保存设置"));
        this.buttonList.add(new GuiButton(ID_DONE, this.left + W - 162, this.top + 148, 150, 20, "完成"));
    }

    private String colorLabel() {
        return "颜色：" + COLOR_NAMES[colorIndex];
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button.id == ID_COLOR) {
            colorIndex = (colorIndex + 1) % COLORS.length;
            button.displayString = colorLabel();
        } else if (button.id == ID_SAVE) {
            save();
        } else if (button.id == ID_DONE) {
            net.minecraft.client.Minecraft.getMinecraft().displayGuiScreen(null);
        }
    }

    private void save() {
        int ticks;
        try {
            ticks = Integer.parseInt(ticksField.getText().trim());
        } catch (NumberFormatException e) {
            ticks = TileEntityDfcOverrider.DEFAULT_TICKS;
        }
        NetworkHandler.sendToServer(new DfcOverriderConfigMessage(
                pos, textField.getText(), COLORS[colorIndex], ticks));
        notice = "已保存，红石上升沿或右键方块即可霸屏。";
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        super.keyTyped(typedChar, keyCode);
        this.textField.textboxKeyTyped(typedChar, keyCode);
        this.ticksField.textboxKeyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mx, int my, int btn) throws IOException {
        super.mouseClicked(mx, my, btn);
        this.textField.mouseClicked(mx, my, btn);
        this.ticksField.mouseClicked(mx, my, btn);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        drawRect(this.left, this.top, this.left + W, this.top + H, 0xFF1A1712);
        drawRect(this.left, this.top, this.left + W, this.top + 1, AMBER);
        this.fontRenderer.drawString("DFC 强制霸屏器 · 配置", this.left + 12, this.top + 12, AMBER);
        this.fontRenderer.drawString("红石上升沿：向全图所有 DFC 监视器强制显示以下内容。",
                this.left + 12, this.top + 26, DIM);

        this.fontRenderer.drawString("显示内容", this.left + 12, this.top + 34, DIM);
        this.textField.drawTextBox();
        this.fontRenderer.drawString("持续 tick（0 = 一直显示，直到复位）", this.left + 12, this.top + 98, DIM);
        this.ticksField.drawTextBox();

        drawRect(this.left + 110, this.top + 108, this.left + 126, this.top + 124, COLORS[colorIndex]);
        this.fontRenderer.drawString(notice, this.left + 12, this.top + 180, MINT);

        super.drawScreen(mx, my, partial);
    }
}
