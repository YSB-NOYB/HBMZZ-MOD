package com.hbmzz.console.client;

import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/**
 * 世界里的自定义控制台：<b>一个柜体 + 柜体顶面（或底面）上的一块斜板</b>。
 *
 * <p>几何完全照 CCP 的那套：
 * <ul>
 *   <li>斜板在方块面上占一个矩形，被四个偏移（a/b/c/d）裁过；</li>
 *   <li>斜面高度随深度线性变化：{@code h(z) = (H − 0.5·tanα) + tanα·z}；</li>
 *   <li>倾角 0 = 平放的一块板（台面），&gt;0 = 斜着伸出去（操作台）。</li>
 * </ul>
 * 控件按格网铺在斜板上，格网的范围就是裁剪后的矩形 —— 所以裁剪面板，
 * 布局会跟着一起缩，不会出现"控件跑到板外"。
 *
 * <p>★ 颜色全部来自 {@link ConsoleTheme}，换配色时世界里也跟着变。
 */
public class RenderConsole extends net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer<TileConsole> {

    @Override
    public void render(TileConsole tile, double x, double y, double z, float partialTicks,
                       int damage, float alpha) {
        ConsolePanelState s = tile.state();
        if (s == null) {
            return;
        }
        ConsoleTheme theme = s.theme();
        boolean up = tile.faceUp();

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        if (!up) {
            // 朝下：整块面板翻过来（顶 ↔ 底）
            GlStateManager.translate(0.0D, 1.0D, 0.0D);
            GlStateManager.rotate(180.0F, 1.0F, 0.0F, 0.0F);
        }

        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        Tessellator tess = Tessellator.getInstance();
        tess.getBuffer().begin(org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);

        // ---- 柜体
        box(0.0F, 0.0F, 0.0F, 1.0F, 0.82F, 1.0F, theme.background());
        // 柜体上的散热槽（纯装饰，让它看起来像机柜）
        for (int i = 0; i < 4; i++) {
            float y0 = 0.10F + i * 0.16F;
            float x0 = 0.08F;
            quad(x0, y0, 0.001F, x0 + 0.06F, y0 + 0.05F, 0.001F,
                    x0 + 0.06F, y0 + 0.05F, 0.001F, x0, y0, 0.001F, theme.bezel());
            quad(1.0F - x0, y0, 0.001F, 1.0F - x0 - 0.06F, y0 + 0.05F, 0.001F,
                    1.0F - x0 - 0.06F, y0 + 0.05F, 0.001F, 1.0F - x0, y0, 0.001F, theme.bezel());
        }

        // ---- 斜板
        float[] r = s.rect();
        float x0 = r[0];
        float z0 = r[1];
        float x1 = r[2];
        float z1 = r[3];
        float hBack = s.heightAt(0.0F);
        float hFront = s.heightAt(1.0F);
        // 板面（四个角：后沿低、前沿高）
        quadTilt(x0, hBack, z0, x1, hBack, z0, x1, hFront, z1, x0, hFront, z1, theme.face());
        // 板的下沿（把厚度露出来，不然看着像一张纸）
        quad(x0, 0.82F, z0, x1, hBack, z0, x1, hBack, z0, x0, 0.82F, z0, theme.bezel());
        // 金属边框（前沿）
        quad(x0, hFront - 0.03F, z1 - 0.02F, x1, hFront, z1 - 0.02F,
                x1, hFront, z1, x0, hFront, z1, theme.accent());

        // ---- 控件指示块
        float w = s.getWidth();
        float h = s.getHeight();
        float span = Math.max(0.0001F, z1 - z0);
        for (ConsoleWidgetState st : s.widgets()) {
            float u0 = x0 + (x1 - x0) * (st.x / (float) w);
            float u1 = x0 + (x1 - x0) * ((st.x + st.w) / (float) w);
            float v0 = z0 + (z1 - z0) * (st.y / (float) h);
            float v1 = z0 + (z1 - z0) * ((st.y + st.h) / (float) h);
            int color;
            if (st.isOutput()) {
                color = st.value > 0 ? theme.accent() : theme.lampOff();
            } else if (st.isInput()) {
                color = st.value > 0 ? theme.lampOn() : theme.lampOff();
            } else {
                color = theme.bezel();
            }
            // 指示块贴在斜面上：四角按各自的深度取高度
            float dBack = s.heightAt((v0 - z0) / span);
            float dFront = s.heightAt((v1 - z0) / span);
            quadTilt(u0, dBack, v0, u1, dBack, v0, u1, dFront, v1, u0, dFront, v1, color);
        }
        tess.draw();

        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** 一个立方体（六个面） */
    private static void box(float x0, float y0, float z0, float x1, float y1, float z1, int color) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        quadC(x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, r, g, b);
        quadC(x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, r, g, b);
        quadC(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b);
        quadC(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b);
        quadC(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b);
        quadC(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b);
    }

    /** 水平面上的一块纯色面片 */
    private static void quad(float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3, int color) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        quadC(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, r, g, b);
    }

    /** 斜面上的四边形：四角各自带高度 */
    private static void quadTilt(float x0, float h0, float z0,
                                 float x1, float h1, float z1,
                                 float x2, float h2, float z2,
                                 float x3, float h3, float z3, int color) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        quadC(x0, h0, z0, x1, h1, z1, x2, h2, z2, x3, h3, z3, r, g, b);
    }

    private static void quadC(float x0, float y0, float z0,
                              float x1, float y1, float z1,
                              float x2, float y2, float z2,
                              float x3, float y3, float z3,
                              float r, float g, float b) {
        Tessellator.getInstance().getBuffer().pos(x0, y0, z0).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x1, y1, z1).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x2, y2, z2).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x3, y3, z3).color(r, g, b, 1.0F).endVertex();
    }
}
