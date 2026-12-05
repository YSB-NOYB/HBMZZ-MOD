package com.hbmzz.console.client;

import java.util.HashSet;
import java.util.Set;

import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.core.PanelMesh;
import com.hbmzz.console.tile.TileConsole;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/**
 * 世界里的自定义控制台。
 *
 * <p>★ 画两层：
 * <ol>
 *   <li><b>面板本体</b>（斜板、边框、警示条、螺丝、凹槽）由 {@link PanelMesh} 画 —— 纯几何；</li>
 *   <li><b>控件本体</b>由 3D 模型画（OBJ + 贴图，部件分开渲染）——
 *       模型来自资源包，社区可以整套换掉（见 {@link ConsoleWidgetModels}）。</li>
 * </ol>
 * 没有模型的老类型（或者模型加载失败）会退回几何绘制 —— 少了细节，但不会缺件。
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

        // ---- 第一层：面板本体
        Set<String> withModel = new HashSet<String>();
        for (ConsoleWidgetState st : s.widgets()) {
            if (ConsoleWidgetModels.hasModel(st.type)) {
                withModel.add(st.type);
            }
        }
        Tessellator.getInstance().getBuffer().begin(
                org.lwjgl.opengl.GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        PanelMesh.build(s, theme, new TessSink(), withModel);
        Tessellator.getInstance().draw();

        // ---- 第二层：3D 控件模型
        drawModels(s, theme, withModel);

        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    /** 把带模型的控件画成 3D 模型 */
    private void drawModels(ConsolePanelState s, ConsoleTheme theme, Set<String> withModel) {
        PanelMesh.Frame f = PanelMesh.frameOf(s);
        int cw = s.getWidth();
        int chh = s.getHeight();
        double cellU = Math.abs(f.spanX) / Math.max(1, cw);
        double cellV = Math.abs(f.spanZ) / Math.max(1, chh);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        for (ConsoleWidgetState st : s.widgets()) {
            if (!withModel.contains(st.type)) {
                continue;
            }
            ConsoleWidgetModels.Def def = ConsoleWidgetModels.get(st.type);
            if (def == null || def.model == null) {
                continue;
            }
            double u0 = (double) st.x / cw;
            double u1 = (double) (st.x + st.w) / cw;
            double v0 = 1.0D - (double) (st.y + st.h) / chh;
            double v1 = 1.0D - (double) st.y / chh;
            double uc = (u0 + u1) * 0.5D;
            double vc = (v0 + v1) * 0.5D;
            double wx = f.px(uc, vc, 0.0D);
            double wy = f.py(uc, vc, 0.0D);
            double wz = f.pz(uc, vc, 0.0D);
            double sx = (u1 - u0) * cellU * def.scale[0];
            double sy = cellV * def.scale[1];
            double sz = (v1 - v0) * cellV * def.scale[2];

            if (def.texture != null) {
                Minecraft.getMinecraft().getTextureManager().bindTexture(def.texture);
            }
            GlStateManager.pushMatrix();
            GlStateManager.translate(wx, wy, wz);
            // ★ 朝向：先绕 X 转倾角（贴到斜板上），再绕 Y 转 180°（u 方向与世界 x 相反）
            GlStateManager.rotate(s.tiltDeg(), 1.0F, 0.0F, 0.0F);
            GlStateManager.rotate(180.0F, 0.0F, 1.0F, 0.0F);
            GlStateManager.scale(sx, sy, sz);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            def.model.renderPart("base");

            // 可动件
            String mv = def.movable;
            if (mv != null && !mv.isEmpty()) {
                GlStateManager.pushMatrix();
                applyMove(mv, st, theme);
                def.model.renderPart(mv);
                GlStateManager.popMatrix();
            }

            // 灯：亮 / 灭（照 CCP 的做法：用颜色乘 + 光图做出"发光"）
            if (def.lampOn != null && !def.lampOn.isEmpty()) {
                boolean on = st.value > 0;
                float lX = OpenGlHelper.lastBrightnessX;
                float lY = OpenGlHelper.lastBrightnessY;
                float mul = on ? 3.0F : 0.4F;
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                        on ? 240.0F : lX, on ? 240.0F : lY);
                GlStateManager.color(0.031F * mul, 0.17F * mul, 0.024F * mul, 1.0F);
                def.model.renderPart(on ? def.lampOn : def.lampOff);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lX, lY);
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            }
            GlStateManager.popMatrix();
        }
        GlStateManager.shadeModel(GL11.GL_FLAT);
    }

    /** 按控件类型给可动件加变换（值 → 位置/角度） */
    private static void applyMove(String part, ConsoleWidgetState st, ConsoleTheme theme) {
        double frac = st.value / (double) ConsoleSpec.VALUE_MAX;
        if ("needle".equals(part)) {
            // 指针：绕中心的竖轴转（-225°..+45°）
            double ang = -225.0D + frac * 270.0D;
            GlStateManager.translate(0.0D, 0.065D, 0.0D);
            GlStateManager.rotate((float) ang, 0.0F, 1.0F, 0.0F);
            GlStateManager.translate(0.0D, -0.065D, 0.0D);
        } else if ("lever".equals(part)) {
            // 拨杆：开 = 往前倒 60°，关 = 竖着
            GlStateManager.rotate(st.value > 0 ? -60.0F : 0.0F, 1.0F, 0.0F, 0.0F);
        } else if ("rod".equals(part)) {
            // 推杆：沿斜面往后伸
            GlStateManager.translate(0.0D, 0.0D, (float) (frac * 0.7D));
        } else if ("knob".equals(part)) {
            // 滑块头：沿面板横向挪
            GlStateManager.translate((float) ((frac - 0.5D) * 0.8D), 0.0D, 0.0D);
        }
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
