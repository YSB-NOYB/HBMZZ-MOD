package com.hbmzz.console.client;

import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;

/**
 * 世界里的控制台面板：<b>贴在这一面墙上的操作台</b>。
 *
 * <p>画的是"面板长什么样"：金属边框 + 面板底色 + 每个元件一个指示块。
 * 世界里不画仪表指针、标签那些细节 —— 那是<b>打开界面</b>才看的东西；
 * 世界里只要一眼看出"这块面板现在是什么状态"。
 *
 * <p>★ 颜色全部来自 {@link ConsoleTheme}，换配色时世界里的面板也跟着变。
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
        EnumFacing facing = tile.facing();

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        // 让面板贴在自己那一面，并且面朝外
        switch (facing) {
            case SOUTH:
                GlStateManager.translate(0.0D, 0.0D, 1.0D);
                break;
            case NORTH:
                GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
                break;
            case WEST:
                GlStateManager.rotate(-90.0F, 0.0F, 1.0F, 0.0F);
                break;
            case EAST:
                GlStateManager.rotate(90.0F, 0.0F, 1.0F, 0.0F);
                GlStateManager.translate(1.0D, 0.0D, 0.0D);
                break;
            default:
                break;
        }

        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        Tessellator tess = Tessellator.getInstance();
        tess.getBuffer().begin(org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        // 底板 + 金属边框 + 面板本体
        quad(0.06F, 0.06F, 0.999F, 0.999F, theme.background());
        quad(0.10F, 0.10F, 0.96F, 0.96F, theme.bezel());
        quad(0.12F, 0.12F, 0.94F, 0.94F, theme.face());

        // 元件指示块
        float w = s.getWidth();
        float h = s.getHeight();
        for (ConsoleWidgetState st : s.widgets()) {
            float x0 = 0.12F + 0.82F * (st.x / (float) w);
            float y0 = 0.12F + 0.82F * (1.0F - (st.y + st.h) / (float) h);
            float x1 = 0.12F + 0.82F * ((st.x + st.w) / (float) w);
            float y1 = 0.12F + 0.82F * (1.0F - st.y / (float) h);
            int color;
            if (st.isOutput()) {
                color = st.value > 0 ? theme.accent() : theme.lampOff();
            } else if (st.isInput()) {
                color = st.value > 0 ? theme.lampOn() : theme.lampOff();
            } else {
                color = theme.bezel();
            }
            quad(x0, y0, x1, y1, color);
        }
        tess.draw();

        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** 一块纯色面片（XY 平面，法线 +Z） */
    private static void quad(float x0, float y0, float x1, float y1, int color) {
        float r = ((color >> 16) & 0xFF) / 255.0F;
        float g = ((color >> 8) & 0xFF) / 255.0F;
        float b = (color & 0xFF) / 255.0F;
        Tessellator.getInstance().getBuffer().pos(x0, y0, 0.0D).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x1, y0, 0.0D).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x1, y1, 0.0D).color(r, g, b, 1.0F).endVertex();
        Tessellator.getInstance().getBuffer().pos(x0, y1, 0.0D).color(r, g, b, 1.0F).endVertex();
    }
}
