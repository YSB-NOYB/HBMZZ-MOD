/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * See NOTICE.md for third-party provenance.
 */

package com.hbmzz.gate;

import com.hbmzz.HBMZZ;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Draws the Tartarus gate as the HBM CE giant security door turned onto its
 * back: the same steel hatch plates, yellow/black frame and drive controller
 * the wall seal uses, only lying in the floor.
 *
 * <h3>Why a TESR and not block models</h3>
 * <p>A block model is baked once at resource load. This door has to part and
 * sink every tick, its two leaves moving independently of the frame. Every
 * cell therefore renders nothing ({@code block/block} with no elements) and
 * the corner tile entity's renderer draws the whole 26×26 assembly from the
 * HBM block-atlas sprites in {@link GateTextures}. Nothing is redrawn: the
 * plate, hazard, frame, controller and lock pixels are HBM's own.</p>
 *
 * <h3>What "open" looks like</h3>
 * <p>The two leaves split down the middle. As the door opens they slide apart
 * by {@link #SPLIT} and sink {@link #DESCENT} into the shaft, widening a gap
 * you can actually fall through; the hazard frame, controller and lock stay
 * put. Closing runs the same windows backwards. Like {@code RenderVault} the
 * boolean state is anchored to the world clock the moment it flips, so every
 * rendered frame of the {@link #CYCLE_TICKS}-tick run is different and no
 * network traffic is involved.</p>
 */
public class RenderTartarusGate extends TileEntitySpecialRenderer<TileEntityTartarusGate> {

    /** Beyond this the 26-block plate is small on screen; skip the tessellation. */
    private static final double VIEW_RANGE = 88.0D;
    /** One full open or close run, in ticks. */
    private static final double CYCLE_TICKS = 70.0D;
    /** How far the two leaves sink into the shaft when fully open. */
    private static final double DESCENT = 1.85D;
    /** How far the two leaves slide apart, each, at full open. */
    private static final double SPLIT = 2.6D;

    // ---- fixed layout, in block-local coordinates (origin = corner cell) ----
    /** The door spans [0,SIZE] on both horizontal axes; the TE sits at (0,0). */
    private static final double SIZE = 26.0D;
    /** Width of the hazard frame ring. */
    private static final double FRAME = 1.0D;
    /** Interior the leaves fill, [FRAME, SIZE-FRAME]. */
    private static final double INNER0 = FRAME, INNER1 = SIZE - FRAME;
    /** Where the two leaves meet. */
    private static final double MID = SIZE * 0.5D;

    /** Plate top when shut, just under the frame lip. */
    private static final double TOP = 0.94D;
    /** Plate thickness. */
    private static final double THICK = 0.12D;
    /** The frame lip stands a little proud of the plates. */
    private static final double FRAME_TOP = 1.03D;
    /** Controller pedestal on the corner. */
    private static final double CTRL_H = 0.62D;

    /** A cached animation: the last open state and the tick it flipped. */
    private static final class Anim {
        boolean wasOpen;
        boolean fresh = true;   // first sighting snaps, never replays on load
        double flipTime;
    }

    private final Map<Long, Anim> anims = new HashMap<Long, Anim>();

    @Override
    public void render(TileEntityTartarusGate te, double x, double y, double z, float partialTicks,
                       int destroyStage, float alpha) {
        if (destroyStage >= 0 || te == null || te.getWorld() == null || te.getPos() == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) {
            return;
        }
        BlockPos pos = te.getPos();
        if (mc.player.getDistanceSqToCenter(pos) > VIEW_RANGE * VIEW_RANGE) {
            return;
        }
        IBlockState state = te.getWorld().getBlockState(pos);
        if (!(state.getBlock() instanceof BlockTartarusGate)) {
            return;
        }
        boolean open = state.getValue(BlockTartarusGate.OPEN);

        double now = te.getWorld().getTotalWorldTime() + partialTicks;
        double p = openProgress(pos, open, now);

        TextureAtlasSprite hatch = sprite(GateTextures.HATCH);
        TextureAtlasSprite hazard = sprite(GateTextures.HAZARD);
        TextureAtlasSprite frame = sprite(GateTextures.FRAME);
        TextureAtlasSprite controller = sprite(GateTextures.CONTROLLER);
        TextureAtlasSprite lock = sprite(GateTextures.LOCK);
        if (hatch == null || frame == null || controller == null) {
            return;
        }

        try {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            GlStateManager.enableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            GlStateManager.disableBlend();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(
                    net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, 240.0F, 240.0F);

            // ★ 巨型安全门（CE 的 transition_seal）：整扇门是一张 512×512 的门皮，
            //   不是一格一格的舱盖板。这里直接绑 CE 的模型贴图，按左右两半各取半边 UV，
            //   开关时两半向两侧滑开并下沉。没有控制器 —— 用户明确要求"超大型门，无控制器"。
            net.minecraft.util.ResourceLocation sealTex = sealTexture();
            if (sealTex == null) {
                return;
            }
            mc.getTextureManager().bindTexture(sealTex);
            BufferBuilder buf = Tessellator.getInstance().getBuffer();
            double slide = SPLIT * ease(p);
            double sink = DESCENT * ease(p);
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
            drawHalf(buf, 0.0D, MID, 0.0F, 0.5F, -slide, -sink);
            drawHalf(buf, MID, SIZE, 0.5F, 1.0F, slide, -sink);
            Tessellator.getInstance().draw();

            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        } catch (Throwable throwable) {
            // A renderer exception would take the client down; skip one frame.
            HBMZZ.logger.error("Tartarus gate at " + pos + " failed to render", throwable);
        }
    }

    /** CE 的巨型安全门门皮；HBM 不是编译期依赖，所以反射取，取不到就这一帧不画 */
    private static net.minecraft.util.ResourceLocation sealTexture() {
        if (sealTexCache != null) {
            return sealTexCache;
        }
        try {
            Class<?> rm = Class.forName("com.hbm.main.ResourceManager");
            Object v = rm.getField("transition_seal_tex").get(null);
            if (v instanceof net.minecraft.util.ResourceLocation) {
                sealTexCache = (net.minecraft.util.ResourceLocation) v;
            }
        } catch (Throwable ignored) {
            // CE 没装 / 字段改名：退回不画，由调用方保留原状态
        }
        return sealTexCache;
    }

    private static net.minecraft.util.ResourceLocation sealTexCache;

    // ------------------------------------------------------------ animation

    /** Anchor the boolean to the world clock; first sighting snaps to state. */
    private double openProgress(BlockPos pos, boolean open, double now) {
        Long key = pos.toLong();
        Anim a = this.anims.get(key);
        if (a == null) {
            a = new Anim();
            a.wasOpen = open;
            a.fresh = true;
            a.flipTime = now;
            this.anims.put(key, a);
            if (this.anims.size() > 256) {
                prune();
            }
            return open ? 1.0D : 0.0D;
        }
        if (a.fresh) {
            if (open != a.wasOpen) {
                a.wasOpen = open;
                a.flipTime = now;
                a.fresh = false;
            } else {
                return open ? 1.0D : 0.0D;
            }
        } else if (open != a.wasOpen) {
            a.wasOpen = open;
            a.flipTime = now;
        }
        double dt = now - a.flipTime;
        if (dt < 0.0D) {          // world clock rewound on relog
            a.flipTime = now;
            dt = 0.0D;
        }
        double prog = a.wasOpen ? dt / CYCLE_TICKS : 1.0D - dt / CYCLE_TICKS;
        return Math.max(0.0D, Math.min(1.0D, prog));
    }

    private void prune() {
        Iterator<Long> it = this.anims.keySet().iterator();
        while (it.hasNext() && this.anims.size() > 128) {
            it.next();
            it.remove();
        }
    }

    private static double ease(double t) {
        return 0.5D - 0.5D * Math.cos(Math.PI * Math.max(0.0D, Math.min(1.0D, t)));
    }

    // -------------------------------------------------------------- geometry

    /** The yellow/black hazard ring: four strips with a raised outer lip. */
    private static void drawFrame(BufferBuilder buf, TextureAtlasSprite frame) {
        double h = FRAME_TOP;
        // Four perimeter strips, tiled one sprite per block.
        tiledTop(buf, 0.0D, 0.0D, SIZE, FRAME, h, frame);              // north
        tiledTop(buf, 0.0D, SIZE - FRAME, SIZE, SIZE, h, frame);       // south
        tiledTop(buf, 0.0D, FRAME, FRAME, SIZE - FRAME, h, frame);     // west
        tiledTop(buf, SIZE - FRAME, FRAME, SIZE, SIZE - FRAME, h, frame); // east

        // Outer vertical faces so the frame reads as a raised curb.
        faceXY(buf, 0.0D, 0.28D, FRAME_TOP, SIZE, 0.0D, frame, false);            // north outer
        faceXY(buf, 0.0D, 0.28D, FRAME_TOP, SIZE, SIZE, frame, true);             // south outer
        faceZY(buf, 0.0D, 0.28D, FRAME_TOP, SIZE, 0.0D, frame, true);             // west outer
        faceZY(buf, SIZE, 0.28D, FRAME_TOP, SIZE, SIZE, frame, false);            // east outer
    }

    /**
     * 半边门：一整块 13×26 的门皮（UV 取整张图的一半），四周补一圈厚度面。
     * <p>
     * ★ 门皮是 CE 的 {@code textures/models/doors/transition_seal.png}，
     * 512×512 一张整图；按 0..0.5 / 0.5..1 分给左右两扇，滑开时两半的图案不会错位。
     */
    private static void drawHalf(BufferBuilder buf, double x0, double x1,
                                 float u0, float u1, double dx, double dy) {
        double y = TOP + dy;
        double yb = y - THICK;
        double xa = x0 + dx;
        double xb = x1 + dx;
        // 顶面（整张门皮的一半）
        buf.pos(xa, y, INNER0).tex(u0, 1.0F).endVertex();
        buf.pos(xb, y, INNER0).tex(u1, 1.0F).endVertex();
        buf.pos(xb, y, INNER1).tex(u1, 0.0F).endVertex();
        buf.pos(xa, y, INNER1).tex(u0, 0.0F).endVertex();
        // 四条厚度边：取门皮最外一列像素，避免明显拉伸
        buf.pos(xa, yb, INNER0).tex(u0, 0.02F).endVertex();
        buf.pos(xa, yb, INNER1).tex(u0, 0.02F).endVertex();
        buf.pos(xa, y, INNER1).tex(u0, 0.0F).endVertex();
        buf.pos(xa, y, INNER0).tex(u0, 0.0F).endVertex();
        buf.pos(xb, yb, INNER1).tex(u1, 0.02F).endVertex();
        buf.pos(xb, yb, INNER0).tex(u1, 0.02F).endVertex();
        buf.pos(xb, y, INNER0).tex(u1, 0.0F).endVertex();
        buf.pos(xb, y, INNER1).tex(u1, 0.0F).endVertex();
        // 前后两条长边
        buf.pos(xa, yb, INNER0).tex(u0, 0.05F).endVertex();
        buf.pos(xb, yb, INNER0).tex(u1, 0.05F).endVertex();
        buf.pos(xb, y, INNER0).tex(u1, 0.0F).endVertex();
        buf.pos(xa, y, INNER0).tex(u0, 0.0F).endVertex();
        buf.pos(xb, yb, INNER1).tex(u1, 0.05F).endVertex();
        buf.pos(xa, yb, INNER1).tex(u0, 0.05F).endVertex();
        buf.pos(xa, y, INNER1).tex(u0, 0.0F).endVertex();
        buf.pos(xb, y, INNER1).tex(u1, 0.0F).endVertex();
    }

    /**
     * One leaf: a grid of steel hatch plates from a0..a1, plus a red/white
     * hazard band along the seam edge. {@code dx}/{@code dy} are the animation
     * offsets so the whole leaf moves as a rigid piece.
     */
    private static void drawLeaf(BufferBuilder buf, double a0, double a1,
                                 TextureAtlasSprite hatch, TextureAtlasSprite hazard,
                                 double dx, double dy) {
        double cells = a1 - a0;
        for (int i = 0; i < (int) cells; i++) {
            double xa = a0 + i;
            double xb = xa + 1.0D;
            // The cell nearest the centre split is the hazard band.
            TextureAtlasSprite tex = (a1 <= MID && xb > a1 - 1.0D)
                    || (a0 >= MID && xa < a0 + 1.0D) ? hazard : hatch;
            double top = TOP + dy;
            double bot = TOP - THICK + dy;
            tiledTop(buf, xa + dx, INNER0, xb + dx, INNER1, top, tex);
            // Front and back thin edges, so the plate has visible thickness.
            faceXY(buf, xa + dx, bot, top, xb + dx, INNER0, tex, false);
            faceXY(buf, xa + dx, bot, top, xb + dx, INNER1, tex, true);
        }
    }

    /** The drive controller at the corner: a pedestal with a face and a lock. */
    private static void drawController(BufferBuilder buf, TextureAtlasSprite frame,
                                       TextureAtlasSprite controller, TextureAtlasSprite lock) {
        double x0 = 0.10D, x1 = 1.55D;
        double z0 = 0.10D, z1 = 1.55D;
        double base = FRAME_TOP;
        double top = base + CTRL_H;
        // Body sides.
        faceXY(buf, x0, base, top, x1, z0, frame, false);
        faceXY(buf, x0, base, top, x1, z1, frame, true);
        faceZY(buf, x0, base, top, z0, x1, frame, true);
        faceZY(buf, x1, base, top, z0, x1, frame, false);
        // Top reads as the controller panel, with the circular lock inset.
        quad(buf, v(x0, top, z0), v(x1, top, z0), v(x1, top, z1), v(x0, top, z1), controller);
        if (lock != null) {
            double r = 0.30D, cx = (x0 + x1) * 0.5D, cz = (z0 + z1) * 0.5D, ly = top + 0.004D;
            quad(buf, v(cx - r, ly, cz - r), v(cx + r, ly, cz - r),
                    v(cx + r, ly, cz + r), v(cx - r, ly, cz + r), lock);
        }
    }

    // -------------------------------------------------------- quad primitives

    private static final class V3 {
        final double x, y, z;
        V3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
    }

    private static V3 v(double x, double y, double z) {
        return new V3(x, y, z);
    }

    /** One quad mapped to a whole atlas sprite tile. */
    private static void quad(BufferBuilder buf, V3 p0, V3 p1, V3 p2, V3 p3, TextureAtlasSprite sp) {
        float u0 = sp.getMinU(), u1 = sp.getMaxU();
        float v0 = sp.getMinV(), v1 = sp.getMaxV();
        buf.pos(p0.x, p0.y, p0.z).tex(u0, v1).endVertex();
        buf.pos(p1.x, p1.y, p1.z).tex(u1, v1).endVertex();
        buf.pos(p2.x, p2.y, p2.z).tex(u1, v0).endVertex();
        buf.pos(p3.x, p3.y, p3.z).tex(u0, v0).endVertex();
    }

    /** A top face tiled so every block-sized square shows one full sprite. */
    private static void tiledTop(BufferBuilder buf, double x0, double z0,
                                 double x1, double z1, double y, TextureAtlasSprite sp) {
        int nx = Math.max(1, (int) Math.round(x1 - x0));
        int nz = Math.max(1, (int) Math.round(z1 - z0));
        for (int i = 0; i < nx; i++) {
            double xa = x0 + (x1 - x0) * i / nx;
            double xb = x0 + (x1 - x0) * (i + 1) / nx;
            for (int j = 0; j < nz; j++) {
                double za = z0 + (z1 - z0) * j / nz;
                double zb = z0 + (z1 - z0) * (j + 1) / nz;
                quad(buf, v(xa, y, za), v(xb, y, za), v(xb, y, zb), v(xa, y, zb), sp);
            }
        }
    }

    /** A vertical face in the XY plane at constant z. */
    private static void faceXY(BufferBuilder buf, double x0, double y0, double y1,
                               double x1, double z, TextureAtlasSprite sp, boolean flip) {
        if (flip) {
            quad(buf, v(x1, y0, z), v(x0, y0, z), v(x0, y1, z), v(x1, y1, z), sp);
        } else {
            quad(buf, v(x0, y0, z), v(x1, y0, z), v(x1, y1, z), v(x0, y1, z), sp);
        }
    }

    /** A vertical face in the ZY plane at constant x. */
    private static void faceZY(BufferBuilder buf, double x, double y0, double y1,
                               double z0, double z1, TextureAtlasSprite sp, boolean flip) {
        if (flip) {
            quad(buf, v(x, y0, z1), v(x, y0, z0), v(x, y1, z0), v(x, y1, z1), sp);
        } else {
            quad(buf, v(x, y0, z0), v(x, y0, z1), v(x, y1, z1), v(x, y1, z0), sp);
        }
    }

    /** Atlas sprite by name; null only if the texture is genuinely missing. */
    private static TextureAtlasSprite sprite(String name) {
        return Minecraft.getMinecraft().getTextureMapBlocks().getAtlasSprite(name);
    }
}
