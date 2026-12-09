package com.rsaudio.client;

import com.rsaudio.entity.EntityTrain;
import com.rsaudio.train.TrainSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * 列车实体的渲染器：<b>车头 + 后面拖着的一串车厢</b>。
 *
 * <h3>★ 现在的车体是"极简版"（用户 2026-12-09 定的）</h3>
 * 一节车只有四样东西：<b>一块底板、一块天花板、一个骨架、一块终端屏</b>。
 * 没有侧板、没有车窗玻璃、没有车门、没有车内灯光、没有弧顶、没有转向架装饰、
 * 没有大灯尾灯。车头和车厢长得一模一样 —— 车头不再单独画风挡。
 * <p>
 * 早先那套"细节"（车窗带 / drawDoorLeaf / drawCabinGlow / roofShoulder /
 * drawRunningGear / drawLamps）全部删掉了。理由：玩家实测门永远打不开、
 * 那块绿色内饰板被误认成车门、车厢穿模；与其继续修这些细节，不如砍干净，
 * 留个空框比留一堆打不开的门和认错的板子强。
 * <p>
 * ★ 保留的东西都是<b>玩法骨架</b>，不是装饰：
 * <ul>
 *   <li>车厢节数读 {@link ClientTrainState#cars(int[])}（内核存档槽 12）—— 渲染层不持有独立状态；</li>
 *   <li>位置/朝向用 {@code partialTicks} 插值 —— 不插值就是"一格一格跳"；</li>
 *   <li>几何"局部坐标 + 一次 translate/rotate"，绕 Y 用 {@code -yaw}；</li>
 *   <li>画之前 {@code disableCull()} —— 手写顶点的绕序写反一面就会整块消失。</li>
 * </ul>
 */
public class TrainRenderer extends Render<EntityTrain> {

    /** 超出这个距离不画 */
    private static final double VIEW_RANGE = 128.0D;

    // ---------------------------------------------------------------- 亮度
    // ★ 全部 ≤ 1.0：BufferBuilder.color(float) 会 (int)(v*255) 后截断成 byte，
    //   超 1.0 会变成接近全黑（旧版车头风挡写 1.06 就是这么黑掉的）。
    private static final float LIT_TOP = 1.00F;
    private static final float LIT_FRAME = 0.80F;
    private static final float LIT_BOTTOM = 0.62F;

    public TrainRenderer(RenderManager renderManager) {
        super(renderManager);
        this.shadowSize = 1.4F;
    }

    /** 返回 null = 不绑框架贴图；车体贴图是自己手工绑的图集。 */
    @Override
    protected ResourceLocation getEntityTexture(EntityTrain entity) {
        return null;
    }

    // ================================================================ 主入口

    @Override
    public void doRender(EntityTrain entity, double x, double y, double z,
                         float entityYaw, float partialTicks) {
        if (entity == null || entity.isDead) {
            return;
        }
        // 离屏（监控摄像机把世界重画一遍）那一趟要挡掉，否则列车画第二次。
        if (CameraFeedRenderer.isRenderingOffscreen()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null || this.renderManager == null) {
            return;
        }
        if (this.renderManager.getDistanceToCamera(entity.posX, entity.posY, entity.posZ)
                > VIEW_RANGE) {
            return;
        }

        // ---- 插值出"这一刻"的车头位置与朝向
        // 刚生成那一帧 prevPos 可能是 0：插值结果离实体超过一整格就判定 prev 是脏的，直接用 pos。
        double dxp = entity.posX - entity.prevPosX;
        double dyp = entity.posY - entity.prevPosY;
        double dzp = entity.posZ - entity.prevPosZ;
        boolean prevSane = (dxp * dxp + dyp * dyp + dzp * dzp) <= 1.0D;
        double ix = prevSane ? entity.prevPosX + dxp * partialTicks : entity.posX;
        double iy = prevSane ? entity.prevPosY + dyp * partialTicks : entity.posY;
        double iz = prevSane ? entity.prevPosZ + dzp * partialTicks : entity.posZ;
        float dyaw = normalizeDeg(entity.rotationYaw - entity.prevRotationYaw);
        float iyaw = prevSane ? entity.prevRotationYaw + dyaw * partialTicks : entity.rotationYaw;

        // ---- 读数（客户端可能还没收到包，全部有兜底）
        int[] st = ClientTrainState.get(entity.getEntityId());
        int cars = ClientTrainState.cars(st);
        if (st == null) {
            cars = entity.getCore().cars();
        }

        // ---- 画
        GlStateManager.pushMatrix();
        GlStateManager.translate(ix, iy, iz);
        // 车体几何按"车头朝 +Z"写，MC 朝向是 (-sin yaw, cos yaw)，所以这里必须是 -iyaw。
        GlStateManager.rotate(-iyaw, 0.0F, 1.0F, 0.0F);

        GlStateManager.enableTexture2D();
        GlStateManager.enableRescaleNormal();
        GlStateManager.disableBlend();
        GlStateManager.disableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);

        TextureAtlasSprite floor = sprite(mc, TrainTextures.BODY_SIDE);
        TextureAtlasSprite ceiling = sprite(mc, TrainTextures.BODY_ROOF);
        TextureAtlasSprite frame = sprite(mc, TrainTextures.BOGIE);
        TextureAtlasSprite terminal = sprite(mc, TrainTextures.TERMINAL);
        diagnose(entity, st, cars, floor, ceiling, frame, terminal);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();

        // ---- ① 车头：以原点为中心（原点 = 车头所在的那一格轨道的中心）
        double halfHead = TrainSpec.CAR_LEN * 0.5D;
        drawCar(buf, floor, ceiling, frame, terminal, -halfHead, halfHead);

        // ---- ② 车厢：一节一节往后排
        for (int i = 1; i <= cars; i++) {
            double center = -i * TrainSpec.CELLS_PER_CAR;
            drawCar(buf, floor, ceiling, frame, terminal,
                    center - halfHead, center + halfHead);
        }

        GlStateManager.enableCull();
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
    }

    // ================================================================ 一节车（极简四部件）

    /**
     * 画一节车 —— 车头和车厢都是这一个函数，长得一模一样。
     * <p>
     * 四样东西，没别的：底板、天花板、骨架（四角立柱 + 上下纵梁）、终端屏。
     * 侧板/玻璃/门/灯光/弧顶/转向架全部没有。
     *
     * @param z0 车体在局部坐标里的起始 z（车尾端）
     * @param z1 车体结束 z（车头端）
     */
    private void drawCar(BufferBuilder buf, TextureAtlasSprite floor,
                         TextureAtlasSprite ceiling, TextureAtlasSprite frame,
                         TextureAtlasSprite terminal, double z0, double z1) {
        double hw = TrainSpec.CAR_W * 0.5D;
        double y0 = TrainSpec.CAR_Y0;
        double y1 = y0 + TrainSpec.CAR_H;

        // ---- ① 底板：一层水平板，正好是乘客脚下的车厢地板高度
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        faceQuad(buf, floor, -hw, y0, z0, hw, y0, z0, hw, y0, z1, -hw, y0, z1, LIT_BOTTOM);
        Tessellator.getInstance().draw();

        // ---- ② 天花板：一层水平板
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        faceQuad(buf, ceiling, -hw, y1, z1, hw, y1, z1, hw, y1, z0, -hw, y1, z0, LIT_TOP);
        Tessellator.getInstance().draw();

        // ---- ③ 骨架：四角立柱 + 两侧上下纵梁。敞开的框，不封侧板。
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        double p = 0.09D;                 // 立柱半宽
        double beam = 0.14D;              // 纵梁高
        for (int sx = -1; sx <= 1; sx += 2) {
            double x = sx * (hw - p);
            // 前后两根角柱
            box(buf, frame, x - p, x + p, y0, y1, z0 + p, z0 + p + 0.18D, LIT_FRAME);
            box(buf, frame, x - p, x + p, y0, y1, z1 - p - 0.18D, z1 - p, LIT_FRAME);
            // 下纵梁 / 上纵梁，把两根角柱连起来
            box(buf, frame, x - p, x + p, y0, y0 + beam, z0, z1, LIT_FRAME);
            box(buf, frame, x - p, x + p, y1 - beam, y1, z0, z1, LIT_FRAME);
        }
        Tessellator.getInstance().draw();

        // ---- ④ 终端：车头端内壁挂一块小屏幕
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        double tw = 0.42D;
        double tb = y0 + 0.75D;
        double tt = y0 + 1.75D;
        double tz = z1 - 0.22D;
        faceQuad(buf, terminal, -tw, tb, tz, tw, tb, tz, tw, tt, tz, -tw, tt, tz, LIT_TOP);
        Tessellator.getInstance().draw();
    }

    // ================================================================ 画一个方盒 / 四边形

    /** 一个轴对齐的方盒（六个面），关了剔除所以绕序无所谓。 */
    private void box(BufferBuilder buf, TextureAtlasSprite tex,
                     double x0, double x1, double y0, double y1, double z0, double z1, float lit) {
        faceQuad(buf, tex, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, lit);
        faceQuad(buf, tex, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, lit);
        faceQuad(buf, tex, x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0, lit);
        faceQuad(buf, tex, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, lit);
        faceQuad(buf, tex, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, lit);
        faceQuad(buf, tex, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, lit);
    }

    /** 四边形整面用同一档亮度，UV 取贴图整幅。 */
    private static void faceQuad(BufferBuilder buf, TextureAtlasSprite tex,
                                 double ax, double ay, double az,
                                 double bx, double by, double bz,
                                 double cx, double cy, double cz,
                                 double dx, double dy, double dz,
                                 float lit) {
        double u0 = tex.getMinU(), u1 = tex.getMaxU();
        double v0 = tex.getMinV(), v1 = tex.getMaxV();
        buf.pos(ax, ay, az).tex(u0, v1).color(lit, lit, lit, 1.0F).endVertex();
        buf.pos(bx, by, bz).tex(u1, v1).color(lit, lit, lit, 1.0F).endVertex();
        buf.pos(cx, cy, cz).tex(u1, v0).color(lit, lit, lit, 1.0F).endVertex();
        buf.pos(dx, dy, dz).tex(u0, v0).color(lit, lit, lit, 1.0F).endVertex();
    }

    // ================================================================ 小工具

    private static TextureAtlasSprite sprite(Minecraft mc, String name) {
        return mc.getTextureMapBlocks().getAtlasSprite(name);
    }

    /**
     * 静默渲染故障自检：只在确认出问题时出声，每个实体 id 各闸门只判一次。
     * 保留三条出口（贴图没进图集 / 读数包没到 / 编组是 0 节）——
     * 简化几何不该把这些可观测性一起砍掉。
     */
    private static final java.util.Set<Integer> TEX_DIAGNOSED = new java.util.HashSet<Integer>();
    private static final java.util.Set<Integer> NO_PACKET_REPORTED = new java.util.HashSet<Integer>();
    private static final java.util.Set<Integer> ZERO_CARS_REPORTED = new java.util.HashSet<Integer>();

    private static void diagnose(EntityTrain entity, int[] st, int cars,
                                 TextureAtlasSprite floor, TextureAtlasSprite ceiling,
                                 TextureAtlasSprite frame, TextureAtlasSprite terminal) {
        Integer id = Integer.valueOf(entity.getEntityId());

        // ② 读数包没到：每帧重判，直到真收到为止。
        if (st == null) {
            if (entity.ticksExisted > 60 && NO_PACKET_REPORTED.add(id)) {
                com.rsaudio.RsAudio.warn("[列车] 实体 %d 已活 %d tick 仍未收到读数包"
                                + " —— 车厢会按 0 节画。查 RsAudio.preInit 的 registerModEntity"
                                + " 与 PacketHandler 里 PacketTrainSync 的注册",
                        id, Integer.valueOf(entity.ticksExisted));
            }
        } else if (cars == 0 && ZERO_CARS_REPORTED.add(id)) {
            com.rsaudio.RsAudio.warn("[列车] 读数包说实体 %d 的编组是 0 节（相位 %d、乘客 %d）"
                            + " —— 车厢一节都不会画。这不是渲染问题：内核槽 12 就是 0",
                    id, Integer.valueOf(ClientTrainState.phase(st)),
                    Integer.valueOf(ClientTrainState.passengers(st)),
                    Integer.valueOf(TrainSpec.USABLE_CARS));
        }

        // ① 贴图：图集在资源重载那一刻就定了，按实体判一次就够。
        if (!TEX_DIAGNOSED.add(id)) {
            return;
        }
        String[] names = {TrainTextures.BODY_SIDE, TrainTextures.BODY_ROOF,
                TrainTextures.BOGIE, TrainTextures.TERMINAL};
        TextureAtlasSprite[] sprites = {floor, ceiling, frame, terminal};
        StringBuilder bad = new StringBuilder();
        for (int i = 0; i < sprites.length; i++) {
            String how = describe(sprites[i]);
            if (!"OK".equals(how)) {
                if (bad.length() > 0) {
                    bad.append(' ');
                }
                bad.append(names[i]).append('=').append(how);
            }
        }
        if (bad.length() > 0) {
            com.rsaudio.RsAudio.warn("[列车] 贴图没进方块图集：%s"
                            + " —— 把这几张加进 ClientModelRegistry.onTextureStitch 的缝合清单",
                    bad.toString());
        }
    }

    private static String describe(TextureAtlasSprite s) {
        if (s == null) {
            return "★null(查不到这张)";
        }
        String cls = s.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        if (cls.contains("missing")) {
            return "★missingno(没进图集)";
        }
        return "OK";
    }

    /** 角度差归一化到 (-180, 180]，避免 yaw 359→1 时插值绕一圈。 */
    private static float normalizeDeg(float deg) {
        while (deg > 180.0F) {
            deg -= 360.0F;
        }
        while (deg <= -180.0F) {
            deg += 360.0F;
        }
        return deg;
    }
}
