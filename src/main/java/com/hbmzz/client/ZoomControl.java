/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.hbmzz.client;

import org.lwjgl.input.Keyboard;

import com.hbmzz.HBMZZConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * 按住 <b>X</b> 放大视角，按住期间滚轮调倍率，松手平滑复原。
 *
 * <h3>★ 为什么不用直接改 fovSetting</h3>
 * {@code gameSettings.fovSetting} 是<b>玩家自己设的</b>视野，改它等于替玩家改设置
 * （退出游戏还会被写回 options.txt）。这里只拦渲染时的 FOV
 * （{@link EntityViewRenderEvent.FOVModifier}）：画面放大，设置不动。
 *
 * <h3>★ 平滑怎么做</h3>
 * 目标倍率 {@link #target} 是"滚轮选出来的"，实际倍率 {@link #current} 每 tick
 * 朝它靠近一个比例（{@link HBMZZConfig#zoomSmoothing}）。松手时目标是 1，
 * 于是自动滑回去 —— 不需要额外的动画状态机。
 *
 * <h3>★ 为什么滚轮要拦</h3>
 * 不拦的话滚轮会顺手切快捷栏（放大的时候切到手雷，很刺激）。所以按住 X 期间
 * 吃掉 {@link MouseEvent} 的滚轮，只调倍率。
 */
@SideOnly(Side.CLIENT)
public final class ZoomControl {

    /** 当前实际倍率（1 = 不放大） */
    private static float current = 1.0F;
    /** 目标倍率（滚轮调出来的） */
    private static float target = 1.0F;
    /** 上一 tick 按没按住 */
    private static boolean holding;

    public ZoomControl() {
    }

    /** 是不是正在放大（给别的地方判断用，比如以后要联动灵敏度） */
    public static boolean isZooming() {
        return current > 1.02F;
    }

    public static float currentZoom() {
        return current;
    }

    // ---------------------------------------------------------------- 按住 / 滚轮

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!HBMZZConfig.zoomEnabled) {
            current = 1.0F;
            target = 1.0F;
            holding = false;
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        boolean canZoom = mc.world != null && mc.player != null
                && mc.currentScreen == null && mc.inGameHasFocus
                && mc.gameSettings.thirdPersonView == 0;
        boolean down = canZoom && Keyboard.isKeyDown(Keyboard.KEY_X);

        if (down && !holding) {
            // 刚按下：从默认倍率起步（滚轮会再改）
            target = clamp(HBMZZConfig.zoomDefault);
        }
        if (!down) {
            target = 1.0F;
        }
        holding = down;

        // ★ 平滑：每 tick 靠近目标 zoomSmoothing 比例。
        //   0.12 ≈ 0.4 秒到位；想更"黏"就把 zoomSmoothing 调小。
        float k = clampf(HBMZZConfig.zoomSmoothing, 0.02F, 1.0F);
        current += (target - current) * k;
        if (Math.abs(target - current) < 0.005F) {
            current = target;
        }
    }

    @SubscribeEvent
    public void onMouse(MouseEvent event) {
        if (!HBMZZConfig.zoomEnabled || event.getDwheel() == 0) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null || !mc.inGameHasFocus || mc.player == null) {
            return;
        }
        if (!holding) {
            return;
        }
        // ★ 吃掉滚轮：按住 X 时滚轮只调倍率，不切快捷栏
        event.setCanceled(true);
        float step = clampf(HBMZZConfig.zoomStep, 0.05F, 4.0F);
        target = clamp(target + (event.getDwheel() > 0 ? step : -step));
        // 滚轮调倍率是"即时目标"，让画面立刻有点反馈：
        // 不直接把 current 拉过去（那会破坏平滑），而是让它下一次 tick 追得更起劲。
        if (Math.abs(target - current) > 0.01F) {
            current += (target - current) * 0.35F;
        }
    }

    // ---------------------------------------------------------------- 渲染

    @SubscribeEvent
    public void onFov(EntityViewRenderEvent.FOVModifier event) {
        if (current <= 1.0001F) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.gameSettings.thirdPersonView != 0) {
            return;
        }
        // 放大 m 倍 = fov 除以 m
        event.setFOV(event.getFOV() / current);
    }

    /** 倍率数字显示在准星下面（很小，不挡视线） */
    @SubscribeEvent
    public void onHud(RenderGameOverlayEvent.Post event) {
        if (event.getType() != RenderGameOverlayEvent.ElementType.ALL) {
            return;
        }
        if (!HBMZZConfig.zoomShowHud || current <= 1.02F) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null) {
            return;
        }
        ScaledResolution res = event.getResolution();
        String txt = String.format("%.1fx", Float.valueOf(current));
        int w = mc.fontRenderer.getStringWidth(txt);
        int x = res.getScaledWidth() / 2 - w / 2;
        int y = res.getScaledHeight() / 2 + 14;
        // 先画一层暗底再画字，亮背景（雪地/沙漠）上也能看清
        mc.fontRenderer.drawString(txt, x + 1, y + 1, 0x80000000);
        mc.fontRenderer.drawString(txt, x, y, 0xFFE0A32E);
    }

    // ---------------------------------------------------------------- 工具

    private static float clamp(float v) {
        return clampf(v, HBMZZConfig.zoomMin, HBMZZConfig.zoomMax);
    }

    private static float clampf(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
