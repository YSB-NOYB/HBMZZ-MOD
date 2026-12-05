package com.hbmzz.console.client;

import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.PanelMesh;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/**
 * 世界里的自定义控制台。
 *
 * <p>★ 几何<b>不在这个类里</b>：全部在 {@link PanelMesh}（纯 Java）。
 * 这里只负责三件事：把它摆到世界里（朝上/朝下）、把三角形塞进显卡、
 * 把状态复原。这么分是因为几何要能离线渲染成图看效果 ——
 * 见 {@code tools/tests/PanelPreview.java}。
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

        Tessellator.getInstance().getBuffer().begin(
                org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        PanelMesh.build(s, theme, new TessSink());
        Tessellator.getInstance().draw();

        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** 把纯几何的三角形塞进 Tessellator */
    private static final class TessSink implements PanelMesh.Sink {
        @Override
        public void quad(double x0, double y0, double z0,
                         double x1, double y1, double z1,
                         double x2, double y2, double z2,
                         double x3, double y3, double z3, int color) {
            float r = ((color >> 16) & 0xFF) / 255.0F;
            float g = ((color >> 8) & 0xFF) / 255.0F;
            float b = (color & 0xFF) / 255.0F;
            Tessellator.getInstance().getBuffer().pos(x0, y0, z0).color(r, g, b, 1.0F).endVertex();
            Tessellator.getInstance().getBuffer().pos(x1, y1, z1).color(r, g, b, 1.0F).endVertex();
            Tessellator.getInstance().getBuffer().pos(x2, y2, z2).color(r, g, b, 1.0F).endVertex();
            Tessellator.getInstance().getBuffer().pos(x3, y3, z3).color(r, g, b, 1.0F).endVertex();
        }
    }
}
