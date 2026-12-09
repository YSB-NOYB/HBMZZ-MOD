package com.rsaudio.client;

import com.rsaudio.RsAudio;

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
 * <h3>★ 它只画"内核说存在的东西"</h3>
 * 车厢节数不是这里决定的，是读 {@link ClientTrainState#cars(int[])}（内核存档的槽 12）。
 * 玩家在游戏里摘一节车厢，内核的编组数减一，下一次 {@code PacketTrainSync} 到了之后
 * 这里自然就少画一节 —— <b>渲染层不持有任何"列车有多长"的独立状态</b>。
 * 两边各存一份的话，摘车厢之后会出现"车厢还在画、但已经不能坐了"的鬼影。
 *
 * <h3>★ 位置从哪来</h3>
 * <b>只有车头有实体。</b>车厢不是实体，是渲染器按车头的位置、朝向和
 * {@link TrainSpec#CELLS_PER_CAR} 往后推出来的。<b>这条设计是刻意的</b>：
 * <ul>
 *   <li>车厢要是实体，每一节都要自己的同步包、自己的 tick、自己的存档；
 *       6 节车厢的列车 = 7 个实体在跑物理，而物理其实只有车头一处；</li>
 *   <li>更糟的是"车厢是实体"会带来一堆能出 bug 的交互：玩家右键车厢算不算上车、
 *       车厢会不会被推走、车厢和车头不同步时会不会撕成两截。
 *       全部规避 —— 车厢是纯视觉的。</li>
 * </ul>
 * 代价是车厢"穿不过拐角"（它们沿着车头的朝向直线排开）。对园区内一段一段的
 * 通勤线路来说这个近似完全够用，而且车厢的朝向本来就跟着车头转。
 *
 * <h3>★ 插值用 partialTicks，不用内核的 progress</h3>
 * 车头的 {@code posX/Y/Z} 是服务端每 {@code updateFrequency} 刻推一次的离散快照，
 * 两次之间必须靠 {@code partialTicks} 插值，否则车是"一格一格跳"的。
 * 这里对<b>位置</b>做插值（{@code prevPos ↔ pos}），对<b>朝向</b>同样做
 * （{@code prevRotationYaw ↔ rotationYaw}）。
 * <p>
 * 车厢的偏移则用<b>插值后</b>的位置加<b>插值后</b>的 yaw 去算 ——
 * 用未插值的 yaw 算车厢偏移，会让整列车在拐弯时"拧麻花"。
 *
 * <h3>★ 几何一律用"局部坐标 + 一次 translate/rotate"</h3>
 * 不要在每个顶点上自己算世界坐标。这里先把 GL 平移到车头，再绕 Y 转 yaw，
 * 之后所有几何都按"车头朝 +Z、车宽沿 X、车高沿 Y"来写 ——
 * 换朝向不用改任何顶点。这也是 TESR 那边一贯的路子。
 *
 * <h3>★★ 绕 Y 的那个角必须是 {@code -yaw}，不是 {@code yaw}</h3>
 * {@code GlStateManager.rotate(θ, 0,1,0)} 把局部 {@code +Z} 转到 {@code (sinθ, 0, cosθ)}，
 * 而 MC 的 yaw 约定是"朝向 = {@code (-sin yaw, 0, cos yaw)}"（0=+Z 南、90=-X 西）。
 * 两者对不上符号 —— 要局部 +Z 指向 yaw 方向，θ 必须取 {@code -yaw}。
 * 同一件事在 {@code MonitorConsoleRenderer.textAngle} 里也写过一遍
 * （那里是"原版告示牌用的 {@code -getHorizontalAngle()}"）。
 * <p>
 * <b>漏这个负号的症状很有欺骗性</b>：yaw=0（沿 +Z）和 yaw=180（沿 -Z）时
 * 结果碰巧一样，所以<b>南北向的线看起来完全正常</b>；只有沿 X 的线会把整列车
 * 转 180° —— 车头朝后、车厢跑到行进方向的前面。玩家第一反应是"车厢装反了"。
 *
 * <h3>★★ 画之前必须关掉背面剔除</h3>
 * 世界渲染的其余部分（地形、实体）是在 {@code GL_CULL_FACE} <b>开着</b>的状态下画的
 * （{@code CameraFeedRenderer} 离屏渲染结束后专门 {@code enableCull()} 恢复的正是它）。
 * 本渲染器的四边形是手写顶点序的，绕序只要写反一面，那一面就<b>整个消失</b>：
 * 车厢左右两块侧板一旦被剔除，玩家看到的是"一只透空的壳"，
 * 第一反应就是"列车没有贴图"（2026-09-21 实测）。
 * <p>
 * 本项目的其它手写几何渲染器（塔塔鲁斯 / DMR 堆芯 / 防爆门 / 监控屏幕）
 * 无一例外都是先 {@code disableCull()} 再画、画完 {@code enableCull()} ——
 * {@code MonitorConsoleRenderer} 的注释把理由写得很直白：
 * "这样三角形的绕序也不重要了"。本类以前是<b>唯一</b>漏了这一步的。
 */
public class TrainRenderer extends Render<EntityTrain> {

    /** 超出这个距离不画（车厢要画好几节，没必要算太远） */
    private static final double VIEW_RANGE = 128.0D;

    /** 首帧渲染只打一条日志（诊断"渲染器到底有没有被调用"） */
    private static boolean firstFrameLogged;

    // ---------------------------------------------------------------- 车体尺寸
    // ★ 尺寸全部读 TrainSpec —— 座位偏移（EntityTrain.updatePassenger）用的是同一组数。
    //   这里再写一份数字的话，改一处就会出现"乘客飘在车厢外面"。

    /** 车顶的弧面：顶面比侧面顶边再高出来的量 */
    private static final double ROOF_RISE = TrainSpec.ROOF_RISE;

    /** 转向架：一节车厢两端各一个 */
    private static final double BOGIE_LEN = 1.10D;
    private static final double BOGIE_W = 1.62D;
    /** 转向架底（= 轮子贴着单轨走行面的高度）。原点就在走行面上，所以是 0 */
    private static final double BOGIE_BOTTOM = 0.0D;
    /** 转向架顶 = 轮子上方那道侧架的上沿（车底在 0.5625） */
    private static final double BOGIE_TOP = 0.46D;
    /** 轮盘半径：0.20 格。轮顶 0.40，仍低于车底 0.5625，不会插进车体 */
    private static final double WHEEL_R = 0.20D;
    /** 下裙（车底到转向架顶之间的机器层），比车厢略窄 */
    private static final double SKIRT_INSET = 0.16D;

    /** 车窗带：相对车底的高度（车厢加高到 3.0 之后窗带跟着上移） */
    private static final double WIN_BOT = 1.30D;
    private static final double WIN_TOP = 2.20D;

    /** 车门在车体侧面上占的纵向宽度（视觉上门的开合靠这片的显隐） */
    private static final double DOOR_LEN = 1.30D;

    // ---------------------------------------------------------------- 亮度
    /**
     * 各面的亮度档位（顶点色 × 贴图采样）。
     * <p>
     * ★★ <b>一个都不能超过 1.0。</b>
     * {@code BufferBuilder.color(float...)} 是 {@code (int)(v * 255)} 之后
     * <b>截断成 byte</b>（实测字节码：{@code f2i} → {@code i2b}），所以
     * 1.06 会变成 {@code (byte)270 = 14}（= 0.055），1.18 会变成 44（= 0.17）——
     * 想画"更亮"的面，实际画出来是<b>几乎全黑</b>。
     * 车头正面当初写的就是 1.06，于是整个风挡是黑的；窗带写的 1.18，于是车窗是黑的。
     * 要"更亮"只能把别的面压暗（下面的 LIT_SIDE / LIT_BOTTOM 就是干这个的）。
     */
    private static final float LIT_TOP = 1.00F;
    private static final float LIT_SIDE = 0.86F;
    private static final float LIT_FRONT = 1.00F;
    /** 车底压暗 */
    private static final float LIT_BOTTOM = 0.62F;
    /** 窗带：比侧板亮一档，让窗"浮"出来 */
    private static final float LIT_WINDOW = 1.00F;
    /** 下裙 / 转向架（车底的机器件，压得最暗） */
    private static final float LIT_GEAR = 0.66F;

    /** 前照灯 / 尾灯的颜色 */
    private static final float[] LAMP_HEAD = {1.00F, 0.97F, 0.78F};
    private static final float[] LAMP_TAIL = {0.92F, 0.18F, 0.14F};
    /** 车厢内灯（门开着时透出来） */
    private static final float[] LAMP_CABIN = {0.94F, 0.90F, 0.74F};

    public TrainRenderer(RenderManager renderManager) {
        super(renderManager);
        // 影子大小跟着实体包围盒走；这里设一个差不多匹配车头的值
        this.shadowSize = 1.4F;
    }

    /**
     * ★ 返回 null 表示"不绑定贴图"。
     * <p>
     * 这个渲染器<b>全程不绑纹理图集</b>吗？不是 —— 车体确实走
     * {@code POSITION_TEX_COLOR} 并且绑了 {@code LOCATION_BLOCKS_TEXTURE}
     * （因为贴图就是方块图集里的那几张）。但那是<b>手里自己绑</b>的，
     * 不是 {@code Render} 框架事先绑好的，所以这里返回 null 是正确的。
     * <p>
     * 如果这里返回一张真实路径，框架会在 {@code doRender} 之前多绑一次、
     * 而我们进去第一件事又是绑图集 —— 多一次无用切换，且容易看错"到底哪张生效"。
     */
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
        // ★ 离屏（监控摄像机的画面是"把世界重画一遍"）那一趟要挡掉，
        //   否则列车会在监控画面里画第二次，出现重影/闪烁。
        //   这个坑 DMR 堆芯和塔塔鲁斯都踩过，是新渲染器的标配第一行。
        if (CameraFeedRenderer.isRenderingOffscreen()) {
            return;
        }
        TrainDebug.renderFrames++;
        Minecraft mc = Minecraft.getMinecraft();
        TrainDebug.lastRenderTick = mc.world == null ? -1L : mc.world.getTotalWorldTime();
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (this.renderManager == null) {
            return;
        }
        // 距离剔除：车厢要画好几节，太远就别算了
        if (this.renderManager.getDistanceToCamera(entity.posX, entity.posY, entity.posZ)
                > VIEW_RANGE) {
            return;
        }

        // ---- 插值出"这一刻"的车头位置与朝向
        // ★ 刚生成的那一帧 prevPosX/Y/Z 可能还是 0（setPosition 只写 pos*，
        //   不写 prevPos*），此时插值会把车从世界原点"飞"过来。
        //   判据：插值结果离实体当前位置超过一整格，就说明 prev 是脏的，直接用 pos。
        //   用"整格"当阈值而不是"很小一个数"：正常移动每 tick 不到 1 格
        //   （SPEED_MAX = 0.72），所以超过 1 格必然是刚生成/刚传送。
        double dxp = entity.posX - entity.prevPosX;
        double dyp = entity.posY - entity.prevPosY;
        double dzp = entity.posZ - entity.prevPosZ;
        boolean prevSane = (dxp * dxp + dyp * dyp + dzp * dzp) <= 1.0D;
        float dyaw = normalizeDeg(entity.rotationYaw - entity.prevRotationYaw);
        float iyaw = prevSane ? entity.prevRotationYaw + dyaw * partialTicks : entity.rotationYaw;

        // ★★★ 坐标系：原版把实体位置<b>减去摄像机位置</b>之后交给渲染器
        //   （RenderManager 里 {@code x - renderPosX}），也就是传进来的 x/y/z
        //   已经是"相对摄像机"的坐标。
        //   以前这里用 entity.posX（绝对世界坐标）再 translate 一次 ——
        //   等于把车画到了"摄像机旁边 1080 格"的地方：玩家站在车厢里，
        //   眼前是空的（车厢内饰全在远处），碰撞箱却在脚下 —— 全对不上。
        //   现在车头直接用传进来的 x/y/z，摄像机位置由它们反推，
        //   车厢位姿（世界坐标）也用同一个摄像机位置换算，两边就对得上了。
        double camX = entity.posX - x;
        double camY = entity.posY - y;
        double camZ = entity.posZ - z;

        // ---- 读数（客户端可能还没收到包，全部有兜底）
        int[] st = ClientTrainState.get(entity.getEntityId());
        int cars = ClientTrainState.cars(st);
        int phase = ClientTrainState.phase(st);
        // ★★ 读数包还没到的那一小段（服务端最多 20 刻才推一次）：退回用<b>生成数据</b>里的编组数。
        //   实体自带 {@code IEntityAdditionalSpawnData}，服务端在实体出现在客户端之前就把
        //   整份内核存档塞进去了（EntityTrain.writeSpawnData/readSpawnData）——
        //   和读数包是<b>同一个真值来源</b>，所以这不是"猜一个数"，只是换了条已经到货的通道。
        //   ★ 不做这个兜底的话：新放的 / 刚进视距的车，头 1 秒是"只有车头没有车厢"，
        //     而少于 60 刻又够不着 diagnose() 的超时判据 —— 又是一次"静默地画错"。
        //   两条通道都指望不上时才是真的按 0 节画，那种情况 diagnose() ② 会出声。
        if (st == null) {
            cars = entity.getCore().cars();
            phase = entity.getCore().getPhase();
        }
        // 倒挂式单轨：车挂在梁下面（车体不变，只是原点挪到梁下沿）
        boolean hanging = ClientTrainState.hanging(st);
        // 门正在开/关的过程中，给一个 0..1 的开度，让门扇连续滑动而不是突然出现
        // 手动开门（半路故障停车时的出路）也要把门画开
        float doorAjar = com.rsaudio.train.TrainGeometry.doorAjar(phase, ClientTrainState.manualDoor(st));

        // ---- 画
        GlStateManager.pushMatrix();
        // ★ 位置用**插值后**的 ix/iy/iz，不是渲染器拿到的 x/y/z。
        //   实体坐标是服务端每 3 刻推一次的离散快照，直接用 x/y/z 的话车是
        //   "一格一格跳"的；iy 尤其重要 —— 漏掉它车会在坡道上上下抽动。
        GlStateManager.translate(x, y, z);
        // 车体几何按"车头朝 +Z"写，而 MC 的朝向是 (-sin yaw, cos yaw)，
        // 所以这里必须是 -iyaw（详见类注释里那一段）。
        GlStateManager.rotate(-iyaw, 0.0F, 1.0F, 0.0F);
        // ★ 车厢尺寸可调：默认模型按 4.6×2.6 画，这里按当前尺寸做 x/z 缩放。
        //   y 不缩放：车底板必须永远贴着月台面（0.9375），拉高会把人埋进车里。
        double sizeX = Math.max(0.2D, entity.getCarW() / TrainSpec.CAR_W);
        double sizeZ = Math.max(0.2D, entity.getCarLen() / TrainSpec.CAR_LEN);
        GlStateManager.scale(sizeX, 1.0D, sizeZ);

        // ★ 车厢是手写顶点 + 固定顶点色，不受世界光照影响；但光图（lightmap）还是上一次
        //   实体的，夜里会整列车发黑。这里把光图钉在"全亮"，车身亮度由顶点色控制。
        net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(
                net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, 240.0F, 240.0F);
        GlStateManager.enableTexture2D();
        GlStateManager.enableRescaleNormal();
        GlStateManager.disableBlend();
        // ★★ 关掉光照：手写顶点<b>没有法线</b>，开着光照时法线取默认值，
        //   算出来几乎是黑的 —— 车皮在游戏里暗得看不出结构（"不亮"）。
        //   画完在下面成对恢复。
        GlStateManager.disableLighting();
        // ★★ 关掉背面剔除：手写顶点的绕序写反了那一面就会整块消失。
        //   画完在下面成对恢复（世界渲染的其余部分都指望它是开着的）。
        GlStateManager.disableCull();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);

        if (!firstFrameLogged) {
            firstFrameLogged = true;
            RsAudio.log("[列车] 首帧渲染：实体 #%d @ %.2f,%.2f,%.2f，cars=%d，尺寸 %.2f×%.2f，位姿 %d 个",
                    Integer.valueOf(entity.getEntityId()), Double.valueOf(entity.posX),
                    Double.valueOf(entity.posY), Double.valueOf(entity.posZ),
                    Integer.valueOf(cars), Float.valueOf(entity.getCarLen()),
                    Float.valueOf(entity.getCarW()),
                    Integer.valueOf(ClientTrainState.poses(entity.getEntityId()) == null ? 0
                            : ClientTrainState.poses(entity.getEntityId()).length / 4));
        }
        TextureAtlasSprite side = sprite(mc, TrainTextures.BODY_SIDE);
        TextureAtlasSprite roof = sprite(mc, TrainTextures.BODY_ROOF);
        TextureAtlasSprite nose = sprite(mc, TrainTextures.BODY_NOSE);
        TextureAtlasSprite end = sprite(mc, TrainTextures.BODY_END);
        TextureAtlasSprite bogie = sprite(mc, TrainTextures.BOGIE);
        TextureAtlasSprite door = sprite(mc, TrainTextures.DOOR);
        TextureAtlasSprite metal = sprite(mc, TrainTextures.METAL);
        TextureAtlasSprite glass = sprite(mc, TrainTextures.WINDOW);
        TextureAtlasSprite interior = sprite(mc, TrainTextures.INTERIOR);
        TextureAtlasSprite terminal = sprite(mc, TrainTextures.TERMINAL);
        // ★ 一次性自检：静默渲染故障（没异常、日志干净、玩家只看到"全白/车厢是空气"）
        //   只能靠把关键读数打出来取证。见 diagnose() 的注释。
        diagnose(entity, st, cars, side, roof, nose, end, bogie, door,
                metal, glass, interior, terminal);

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();

        // ---- ① 车头：以原点为中心（原点 = 车头所在的那一格轨道的中心）
        //   ★ 早先车头是画在 [0, CAR_LEN]（整体偏在原点前方），于是车头与第一节
        //     车厢之间空出一格多的缝，看起来像"两截不相连的车厢"。
        //     以原点为中心之后，相邻两节的间隙就只剩 CELLS_PER_CAR - CAR_LEN。
        double halfHead = TrainSpec.CAR_LEN * 0.5D;
        drawCar(buf, side, roof, nose, end, door, bogie, metal, glass, interior, terminal,
                -halfHead, halfHead, true, cars <= 0, hanging, doorAjar, phase);
        // ★ 车头的矩阵到这里结束：车厢用的是世界坐标位姿，不能挂在"车头局部坐标系"下面。
        GlStateManager.popMatrix();

        // ---- ② 车厢：按<b>各自的轨道位姿</b>摆，而不是"车头朝向往后退"
        //   ★ 这是"列车会拐弯"的关键：车头过弯时，后面几节车还在弯前的直道上，
        //     每节都必须用自己脚下那段轨道的坐标/朝向（服务端 TrainCore.poseBehind 算好，
        //     随 PacketTrainSync 发过来）。用"车头朝向 + 直线后退"的话，过弯时整列车
        //     会像一根棍子一样横穿弯道。
        float[] poses = ClientTrainState.poses(entity.getEntityId());
        for (int i = 1; i <= cars; i++) {
            int o = (i - 1) * 4;
            if (poses != null && poses.length >= o + 4) {
                double cx = poses[o];
                double cy = poses[o + 1];
                double cz = poses[o + 2];
                float cyaw = poses[o + 3];
                // ★ 不做插值：碰撞解算用的是同一份原始位姿，两边插值规则不同
                //   就会出现"箱子在动、人被推着走"的漂移。位姿每 tick 推一次，
                //   已经是逐帧更新，不需要再插。
                // ★ 车厢位姿是<b>世界坐标</b>，渲染矩阵是"相对摄像机"的：
                //   直接 translate(cx,cy,cz) 会把车厢画到摄像机前方几十格外（等于看不见）。
                //   必须减掉 viewerPos。2026-12-04 的"连车都没有"就是这个：
                //   车头正常画出来了，三节车厢全被送到屏幕外。
                GlStateManager.pushMatrix();
                GlStateManager.translate(cx - camX, cy - camY, cz - camZ);
                GlStateManager.rotate(-cyaw, 0.0F, 1.0F, 0.0F);
                GlStateManager.scale(sizeX, 1.0D, sizeZ);
                drawCar(buf, side, roof, nose, end, door, bogie, metal, glass, interior, terminal,
                        -halfHead, halfHead, false, i == cars, hanging, doorAjar, phase);
                GlStateManager.popMatrix();
            } else {
                // 还没收到位姿（刚生成的头几 tick）：退回"车头直线往后挂"，
                // 但仍然用<b>摄像机相对坐标</b>（原来这里用的是绝对世界坐标 ix/iy/iz，
                // 等于把车厢画到摄像机旁边一千多格的地方 —— 就是"车厢全没了"）。
                double center = -i * TrainSpec.CELLS_PER_CAR;
                double rad0 = Math.toRadians(iyaw);
                double bx = entity.posX + Math.sin(rad0) * -center;
                double bz = entity.posZ + Math.cos(rad0) * -center;
                GlStateManager.pushMatrix();
                GlStateManager.translate(bx - camX, entity.posY - camY, bz - camZ);
                GlStateManager.rotate(-iyaw, 0.0F, 1.0F, 0.0F);
                GlStateManager.scale(sizeX, 1.0D, sizeZ);
                drawCar(buf, side, roof, nose, end, door, bogie, metal, glass, interior, terminal,
                        center - halfHead, center + halfHead, false, i == cars, hanging,
                        doorAjar, phase);
                GlStateManager.popMatrix();
            }
        }

        // ★ 状态复原：进来时关掉的剔除与开的 RescaleNormal 都必须成对还原。
        //   不要在这里"顺手 enableBlend" —— 那是下一个渲染器的默认之一，
        //   替别人改状态会让后续的绘制莫名变半透明（本项目踩过一次类似的状态泄漏）。
        GlStateManager.enableCull();
        GlStateManager.enableLighting();
        GlStateManager.disableRescaleNormal();
    }

    // ================================================================ 一节车

    /**
     * 画一节车。车头、车厢、末节都走这一个函数，靠三个布尔量区分：
     * {@code isHead}（鼻锥 + 风挡 + 前照灯）、{@code isTail}（尾灯）、
     * 以及车厢才有的车门 / 内饰。
     *
     * <h3>★ 旧版为什么像"集装箱"</h3>
     * 旧版是"一个长方体 + 一张贴图糊满四个面"，侧窗只是贴在壳外的一条亮带，
     * 底下两个方盒子算转向架。现在：
     * <ul>
     *   <li>截面是<b>下窄上宽的梯形</b>，侧面真的是斜的；</li>
     *   <li>车顶有<b>弧肩 + 平顶 + 走道 + 空调机组 + 通风口</b>；</li>
     *   <li>侧窗是<b>凹进去的窗框 + 玻璃</b>（4 扇/侧），车门有门框与踏板；</li>
     *   <li>车头有<b>前伸的鼻锥、目的地牌、前照灯</b>，末节有尾灯；</li>
     *   <li>车底有<b>设备箱、车钩、贯通道风挡</b>；</li>
     *   <li>转向架有<b>侧架 + 8 个轮盘 + 轴箱</b>；</li>
     *   <li>车厢内部有地板 / 内壁 / 隔墙 / 座椅 / 扶手 / 顶灯 / 墙上终端。</li>
     * </ul>
     * <p>
     * 尺寸仍全部来自 {@link TrainSpec}（车宽 / 车高 / 车长 / 座位 / 节距）——
     * 渲染器和 {@code EntityTrain.updatePassenger} / {@code isInsideCabin}
     * 是同一把尺子，任何一处另写数字都会让人"坐在车厢外面"。
     */
    private void drawCar(BufferBuilder buf, TextureAtlasSprite side, TextureAtlasSprite roof,
                         TextureAtlasSprite front, TextureAtlasSprite end,
                         TextureAtlasSprite door, TextureAtlasSprite bogie,
                         TextureAtlasSprite metal, TextureAtlasSprite glass,
                         TextureAtlasSprite interior, TextureAtlasSprite terminal,
                         double z0, double z1, boolean isHead, boolean isTail,
                         boolean hanging, float ajar, int phase) {
        double hw = TrainSpec.CAR_W * 0.5D;
        double hwBot = hw - 0.05D;
        double y0 = TrainSpec.CAR_Y0;
        double y1 = TrainSpec.CAR_Y0 + TrainSpec.CAR_H;
        double roofTop = y1 + ROOF_RISE;
        double roofHalf = hw - 0.34D;
        double zc = (z0 + z1) * 0.5D;

        // ---- ① 壳体：梯形截面 + 弧肩车顶
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        // ★ 车厢的侧墙要<b>真的挖出门口</b>。以前侧墙是一整张，车门只是画在墙上的
        //   一片叶子；门"开"的时候叶子不画了，墙还在 —— 看上去就是"门永远不开"。
        //   现在侧墙分成三块（上带 + 门口两侧），门洞是真的洞。
        if (isHead) {
            faceQuad(buf, side, hwBot, y0, z1, hw, y1, z1, hw, y1, z0, hwBot, y0, z0, LIT_SIDE);
            faceQuad(buf, side, -hwBot, y0, z0, -hw, y1, z0, -hw, y1, z1, -hwBot, y0, z1, LIT_SIDE);
        } else {
            // 门洞宽度和碰撞箱一致（1.44），否则"看着开着却撞在门框上"
            // ★ 门洞位置来自 TrainGeometry（纯函数，测试覆盖）——
            //   外壳、内饰、碰撞三处必须用同一个洞。
            double[] gap = com.rsaudio.train.TrainGeometry.doorGap(zc);
            double gap0 = gap[0];
            double gap1 = gap[1];
            double doorTop = y0 + com.rsaudio.train.TrainGeometry.DOOR_TOP;
            // 上带（门洞以上）
            faceQuad(buf, side, hwBot, doorTop, z1, hw, y1, z1, hw, y1, z0, hwBot, doorTop, z0, LIT_SIDE);
            faceQuad(buf, side, -hwBot, doorTop, z0, -hw, y1, z0, -hw, y1, z1, -hwBot, doorTop, z1, LIT_SIDE);
            // 门洞两侧的下墙
            faceQuad(buf, side, hwBot, y0, gap1, hwBot, doorTop, gap1, hwBot, doorTop, gap0, hwBot, y0, gap0, LIT_SIDE);
            faceQuad(buf, side, -hwBot, y0, gap0, -hwBot, doorTop, gap0, -hwBot, doorTop, gap1, -hwBot, y0, gap1, LIT_SIDE);
        }
        faceQuad(buf, roof, -roofHalf, roofTop, z0, roofHalf, roofTop, z0,
                roofHalf, roofTop, z1, -roofHalf, roofTop, z1, LIT_TOP);
        faceQuad(buf, roof, hw, y1, z1, hw, y1, z0, roofHalf, roofTop, z0,
                roofHalf, roofTop, z1, 0.94F);
        faceQuad(buf, roof, -hw, y1, z0, -hw, y1, z1, -roofHalf, roofTop, z1,
                -roofHalf, roofTop, z0, 0.94F);
        faceQuad(buf, metal, -hwBot, y0, z0, hwBot, y0, z0, hwBot, y0, z1,
                -hwBot, y0, z1, LIT_BOTTOM);
        // 后端面（贯通道那一头）
        faceQuad(buf, end, -hwBot, y0, z0, -hw, y1, z0, hw, y1, z0,
                hwBot, y0, z0, LIT_SIDE);
        Tessellator.getInstance().draw();

        // ---- ② 车头鼻锥 / 车厢前端面
        if (isHead) {
            drawNose(buf, front, metal, hw, y0, y1, z1, phase);
        } else {
            buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            faceQuad(buf, end, -hwBot, y0, z1, hwBot, y0, z1, hw, y1, z1,
                    -hw, y1, z1, LIT_FRONT);
            Tessellator.getInstance().draw();
        }

        // ---- ③ 侧窗（真实窗框 + 玻璃）
        drawSideWindows(buf, metal, glass, hw, y0, z0, z1, isHead);

        // ---- ④ 车门 / 门框 / 踏板（车厢才有）+ 车厢内部
        if (!isHead) {
            drawDoorFrame(buf, metal, hw, y0, y1, zc);
            // ★ 门叶彻底不画了（2026-12-09 按玩家要求）。
            //   那两片滑门和内饰的绿板叠在一起，玩家一直以为绿板才是门；
            //   真开的时候又和内饰互相遮挡，看着就是"门被内饰堵着"。
            //   现在门洞是<b>通透的洞</b>：外壳侧墙、内饰侧墙、碰撞箱三处都挖同一个
            //   1.44 宽的洞，人从洞里直接走进去 —— 比原来那块贴上去的绿门板干净得多。
            //   保留门楣（doorTop 以上那一小条）和门框，洞还在，但有框。
            if (ajar > 0.05F) {
                drawCabinGlow(buf, door, hw, y0, y1, z0, z1, ajar);
            }
            drawInterior(buf, interior, roof, terminal, metal, hw, y0, y1, z0, z1);
        }

        // ---- ⑤ 车顶设备 / 车底设备
        //   ★ 倒挂时不画车顶设备：车顶正好贴着梁，空调机组会插进梁里；
        //     那些设备改成画在车底（drawUnderframe 的镜像），读起来才像"吊舱"。
        if (!hanging) {
            drawRoofGear(buf, metal, roofTop, zc);
        }
        drawUnderframe(buf, metal, hw, y0, z0, z1, hanging);

        // ---- ⑥ 走行部（下裙 + 转向架 + 轮对）
        //   倒挂时整套走行部镜像到车顶：轮子贴着梁的下翼缘，这才是悬挂式单轨。
        drawBogies(buf, bogie, metal, hw, z0, z1, hanging);

        // ---- ⑦ 贯通道 + 灯
        drawGangway(buf, metal, hw, y0, y1, z0);
        if (isTail) {
            drawGangway(buf, metal, hw, y0, y1, z1);
            drawTailLights(buf, glass, hw, y0, z1);
        }
        if (!isHead) {
            drawMarkerLights(buf, glass, hw, y0, z1);
        }
    }

    // ---------------------------------------------------------------- 车头

    /**
     * 车头鼻锥：向前伸出 0.42 格的一截驾驶室。
     * <p>
     * ★ 前照灯必须画在<b>鼻锥正面</b>（{@code z1 + 0.42}）——画在车身端面上会被
     * 鼻锥整个挡住，夜里就是"车头前面一片黑"。
     */
    private void drawNose(BufferBuilder buf, TextureAtlasSprite front, TextureAtlasSprite metal,
                          double hw, double y0, double y1, double z1, int phase) {
        double noseLen = 0.42D;
        double fz = z1 + noseLen;
        double nhw = hw - 0.10D;
        double ny0 = y0 + 0.02D;
        double ny1 = y1 - 0.06D;

        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        // 正面（风挡 / 目的地牌 / 前照灯都画在这张贴图上）
        faceQuad(buf, front, -nhw, ny0, fz, nhw, ny0, fz, nhw, ny1, fz, -nhw, ny1, fz, LIT_FRONT);
        // 两侧过渡面（车宽收到鼻锥宽）
        faceQuad(buf, front, -hw, y1, z1, -nhw, ny1, fz, nhw, ny1, fz, hw, y1, z1, 0.86F);
        faceQuad(buf, metal, hw, y0, z1, -hw, y0, z1, -nhw, ny0, fz, nhw, ny0, fz, LIT_BOTTOM);
        // 鼻锥两侧的封闭面（不补的话从侧面能直接看进驾驶室里）
        faceQuad(buf, metal, hw, y0, z1, hw, y1, z1, nhw, ny1, fz, nhw, ny0, fz, LIT_SIDE);
        faceQuad(buf, metal, -hw, y0, z1, -nhw, ny0, fz, -nhw, ny1, fz, -hw, y1, z1, LIT_SIDE);
        // 前缘整流罩 + 排障器
        box(buf, metal, -nhw + 0.05D, nhw - 0.05D, ny1, ny1 + 0.10D, z1 - 0.10D, fz, 0.72F);
        box(buf, metal, -0.30D, 0.30D, y0 - 0.16D, y0 + 0.30D, fz, fz + 0.30D, LIT_GEAR);
        Tessellator.getInstance().draw();

        // 前照灯：两盏，贴在鼻锥正面外 6 毫米
        float[] c = (phase == TrainSpec.PH_DWELL || phase == TrainSpec.PH_DOOR_OPENING
                || phase == TrainSpec.PH_DOOR_CLOSING) ? LAMP_TAIL : LAMP_HEAD;
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        double u = (front.getMinU() + front.getMaxU()) * 0.5D;
        double v = (front.getMinV() + front.getMaxV()) * 0.5D;
        double ly = y0 + 0.62D;
        for (int sign = -1; sign <= 1; sign += 2) {
            double cx = sign * (hw * 0.58D);
            buf.pos(cx - 0.17D, ly - 0.13D, fz + 0.006D).tex(u, v).color(c[0], c[1], c[2], 1.0F).endVertex();
            buf.pos(cx + 0.17D, ly - 0.13D, fz + 0.006D).tex(u, v).color(c[0], c[1], c[2], 1.0F).endVertex();
            buf.pos(cx + 0.17D, ly + 0.13D, fz + 0.006D).tex(u, v).color(c[0], c[1], c[2], 1.0F).endVertex();
            buf.pos(cx - 0.17D, ly + 0.13D, fz + 0.006D).tex(u, v).color(c[0], c[1], c[2], 1.0F).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    // ---------------------------------------------------------------- 侧窗 / 车门

    /** 每侧 4 扇窗：金属窗框 + 凹进去 2 厘米的玻璃。 */
    private void drawSideWindows(BufferBuilder buf, TextureAtlasSprite metal,
                                 TextureAtlasSprite glass, double hw, double y0,
                                 double z0, double z1, boolean isHead) {
        double zc = (z0 + z1) * 0.5D;
        double wy = y0 + 1.50D;
        double halfH = 0.33D;
        double paneW = 0.46D;
        // 车长 4.6：门在中间（±0.65），两侧各两扇窗
        double[] offsets = isHead
                ? new double[] { -1.55D, -0.80D, 0.65D }
                : new double[] { -1.82D, -1.24D, 1.24D, 1.82D };
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int sign = -1; sign <= 1; sign += 2) {
            // ★ 窗框必须画成"一圈"，不能用一块金属板把整个窗洞盖住 ——
            //   那样玻璃会被压在板子内侧，从外面看就是一块没有窗的铁皮。
            double xf0 = hw + 0.006D;
            double xf1 = hw + 0.020D;
            double xg = hw + 0.003D;
            for (double off : offsets) {
                double za = zc + off - paneW * 0.5D;
                double zb = zc + off + paneW * 0.5D;
                double bar = 0.045D;
                // 上下横档
                box(buf, metal, sign * xf0, sign * xf1, wy + halfH, wy + halfH + bar,
                        za - bar, zb + bar, 0.62F);
                box(buf, metal, sign * xf0, sign * xf1, wy - halfH - bar, wy - halfH,
                        za - bar, zb + bar, 0.62F);
                // 左右立档
                box(buf, metal, sign * xf0, sign * xf1, wy - halfH, wy + halfH,
                        za - bar, za, 0.62F);
                box(buf, metal, sign * xf0, sign * xf1, wy - halfH, wy + halfH,
                        zb, zb + bar, 0.62F);
                // 玻璃（凹在窗框里 1.7 厘米）
                tintQuad(buf, glass, sign * xg, wy - halfH, za, sign * xg, wy + halfH, za,
                        sign * xg, wy + halfH, zb, sign * xg, wy - halfH, zb, 0.92F, 0.96F, 1.0F);
            }
        }
        Tessellator.getInstance().draw();
    }

    /** 门框 + 门楣 + 踏板（踏板往车外伸 0.22 格，和月台面齐平）。 */
    private void drawDoorFrame(BufferBuilder buf, TextureAtlasSprite metal,
                               double hw, double y0, double y1, double zc) {
        double halfW = DOOR_LEN * 0.5D + 0.07D;
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int sign = -1; sign <= 1; sign += 2) {
            double x0 = Math.min(sign * (hw - 0.02D), sign * (hw + 0.03D));
            double x1 = Math.max(sign * (hw - 0.02D), sign * (hw + 0.03D));
            // 两侧立柱 + 上梁：洞的轮廓还在，但压暗一档，不再抢过车身
            box(buf, metal, x0, x1, y0 + 0.04D, y1 - 0.08D, zc - halfW - 0.06D, zc - halfW, 0.58F);
            box(buf, metal, x0, x1, y0 + 0.04D, y1 - 0.08D, zc + halfW, zc + halfW + 0.06D, 0.58F);
            box(buf, metal, x0, x1, y1 - 0.12D, y1 - 0.02D, zc - halfW, zc + halfW, 0.58F);
            // ★ 踏板（向外伸出的那块矮板）删掉。它就是玩家说的"和门挤在一起的那块板"：
            //   向外伸出 0.22 格、颜色偏亮，站在站台上一眼看过去像门的下半截，
            //   真正走进去时又和内饰地板叠在一起。现在洞口直接落地，干净。
        }
        Tessellator.getInstance().draw();
    }

    // ---------------------------------------------------------------- 车顶 / 车底

    /** 车顶设备：走道、空调机组、通风口、天窗盖。 */
    private void drawRoofGear(BufferBuilder buf, TextureAtlasSprite metal,
                              double roofTop, double zc) {
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int sign = -1; sign <= 1; sign += 2) {
            box(buf, metal, sign * 0.22D - 0.06D, sign * 0.22D + 0.06D,
                    roofTop + 0.002D, roofTop + 0.014D, zc - 1.55D, zc + 1.55D, 0.58F);
        }
        box(buf, metal, -0.52D, 0.52D, roofTop, roofTop + 0.20D, zc - 0.55D, zc + 0.55D, 0.78F);
        for (int i = 0; i < 4; i++) {
            double z = zc - 0.40D + i * 0.26D;
            tintQuad(buf, metal, -0.44D, roofTop + 0.205D, z, -0.44D, roofTop + 0.205D, z + 0.10D,
                    0.44D, roofTop + 0.205D, z + 0.10D, 0.44D, roofTop + 0.205D, z,
                    0.34F, 0.36F, 0.38F);
        }
        for (int end = -1; end <= 1; end += 2) {
            double z = zc + end * 1.30D;
            box(buf, metal, -0.30D, 0.30D, roofTop, roofTop + 0.09D, z - 0.16D, z + 0.16D, 0.66F);
        }
        box(buf, metal, -0.12D, 0.12D, roofTop, roofTop + 0.03D, zc + 1.05D, zc + 1.35D, 0.72F);
        Tessellator.getInstance().draw();
    }

    /** 车底设备：设备箱、管路、两端车钩。 */
    private void drawUnderframe(BufferBuilder buf, TextureAtlasSprite metal,
                                double hw, double y0, double z0, double z1, boolean hanging) {
        double zc = (z0 + z1) * 0.5D;
        double roof = TrainSpec.carRoofOffset();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        // 倒挂：设备箱镜像到车顶（贴着梁），落地：挂在车底
        double a0 = y0 - 0.12D;
        double a1 = y0 - 0.02D;
        double b0 = y0 - 0.08D;
        double c0 = y0 - 0.05D;
        double c1 = y0 - 0.02D;
        double d0 = y0 - 0.08D;
        double d1 = y0 + 0.02D;
        box(buf, metal, -0.62D, 0.62D, my(a0, hanging, roof), my(a1, hanging, roof),
                zc - 1.05D, zc - 0.15D, LIT_GEAR);
        box(buf, metal, -0.52D, 0.52D, my(b0, hanging, roof), my(a1, hanging, roof),
                zc + 0.20D, zc + 0.95D, LIT_GEAR);
        box(buf, metal, -hw + 0.12D, hw - 0.12D, my(c0, hanging, roof), my(c1, hanging, roof),
                zc - 1.20D, zc - 1.12D, 0.46F);
        for (int end = 0; end < 2; end++) {
            double z = end == 0 ? z0 : z1;
            double dz = end == 0 ? -0.30D : 0.30D;
            box(buf, metal, -0.16D, 0.16D, my(d0, hanging, roof), my(d1, hanging, roof),
                    Math.min(z, z + dz), Math.max(z, z + dz), LIT_GEAR);
        }
        Tessellator.getInstance().draw();
    }

    /**
     * 把"以车底为基准的局部高度"映射到实际画的位置。
     * <p>
     * 落地时原样返回；倒挂时绕车顶镜像（{@code roof - y}），于是下裙、转向架、
     * 设备箱整套跑到车顶上、贴着单轨梁 —— 这就是悬挂式单轨的样子。
     * 车体本身（车身/车门/内饰/座椅）<b>不镜像</b>：乘客得是正的。
     */
    private static double my(double y, boolean hanging, double roof) {
        return hanging ? roof - y : y;
    }

    // ---------------------------------------------------------------- 走行部

    /**
     * 下裙 + 两端转向架 + 轮对。
     * <p>
     * ★ 轮子是<b>八边形盘</b>，不是方块：方块轮子从侧面看是方的，一眼露馅。
     */
    private void drawBogies(BufferBuilder buf, TextureAtlasSprite bogie, TextureAtlasSprite metal,
                            double hw, double z0, double z1, boolean hanging) {
        double bw = BOGIE_W * 0.5D;
        double half = BOGIE_LEN * 0.5D;
        double roof = TrainSpec.carRoofOffset();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        box(buf, metal, -(hw - SKIRT_INSET), hw - SKIRT_INSET,
                my(BOGIE_TOP, hanging, roof), my(TrainSpec.CAR_Y0, hanging, roof),
                z0 + 0.04D, z1 - 0.04D, LIT_GEAR);
        for (int end = 0; end < 2; end++) {
            double center = (end == 0 ? z0 : z1) + (end == 0 ? half + 0.08D : -half - 0.08D);
            box(buf, bogie, -bw, bw, my(BOGIE_TOP - 0.12D, hanging, roof),
                    my(BOGIE_TOP + 0.01D, hanging, roof),
                    center - half, center + half, LIT_GEAR);
            for (int sign = -1; sign <= 1; sign += 2) {
                double ax0 = Math.min(sign * bw, sign * (bw + 0.04D));
                double ax1 = Math.max(sign * bw, sign * (bw + 0.04D));
                box(buf, metal, ax0, ax1, my(BOGIE_BOTTOM + 0.08D, hanging, roof),
                        my(BOGIE_BOTTOM + 0.30D, hanging, roof),
                        center - 0.48D, center - 0.20D, 0.52F);
                box(buf, metal, ax0, ax1, my(BOGIE_BOTTOM + 0.08D, hanging, roof),
                        my(BOGIE_BOTTOM + 0.30D, hanging, roof),
                        center + 0.20D, center + 0.48D, 0.52F);
            }
        }
        Tessellator.getInstance().draw();

        buf.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int end = 0; end < 2; end++) {
            double center = (end == 0 ? z0 : z1) + (end == 0 ? half + 0.08D : -half - 0.08D);
            for (int sign = -1; sign <= 1; sign += 2) {
                double x = sign * (bw + 0.005D);
                for (int w = 0; w < 2; w++) {
                    double wz = center + (w == 0 ? -0.30D : 0.30D);
                    discX(buf, bogie, x, my(BOGIE_BOTTOM + WHEEL_R, hanging, roof),
                            wz, WHEEL_R, 0.18F);
                    discX(buf, bogie, x + sign * 0.012D,
                            my(BOGIE_BOTTOM + WHEEL_R, hanging, roof), wz, 0.08D, 0.62F);
                }
            }
        }
        Tessellator.getInstance().draw();
    }

    /** 朝向 ±X 的八边形圆盘（轮子 / 轮毂）。调用方必须先 begin(GL_TRIANGLES)。 */
    private void discX(BufferBuilder buf, TextureAtlasSprite tex, double x,
                       double cy, double cz, double r, float lit) {
        double u = (tex.getMinU() + tex.getMaxU()) * 0.5D;
        double v = (tex.getMinV() + tex.getMaxV()) * 0.5D;
        int seg = 8;
        for (int i = 0; i < seg; i++) {
            double a0 = Math.PI * 2.0D * i / seg;
            double a1 = Math.PI * 2.0D * (i + 1) / seg;
            buf.pos(x, cy + Math.sin(a0) * r, cz + Math.cos(a0) * r)
                    .tex(u, v).color(lit, lit, lit, 1.0F).endVertex();
            buf.pos(x, cy + Math.sin(a1) * r, cz + Math.cos(a1) * r)
                    .tex(u, v).color(lit, lit, lit, 1.0F).endVertex();
            buf.pos(x, cy, cz).tex(u, v).color(lit, lit, lit, 1.0F).endVertex();
        }
    }

    // ---------------------------------------------------------------- 贯通道 / 灯

    /** 贯通道风挡：三节套在一起的黑色波纹管。 */
    private void drawGangway(BufferBuilder buf, TextureAtlasSprite metal,
                             double hw, double y0, double y1, double z) {
        double w = 0.55D;
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int i = 0; i < 3; i++) {
            double d = 0.07D - i * 0.02D;
            double shrink = i * 0.05D;
            box(buf, metal, -w + shrink, w - shrink, y0 + 0.22D + shrink, y1 - 0.20D - shrink,
                    z - d, z + d, 0.28F);
        }
        Tessellator.getInstance().draw();
    }

    private void drawTailLights(BufferBuilder buf, TextureAtlasSprite glass,
                                double hw, double y0, double z1) {
        drawLampPair(buf, glass, hw, y0 + 0.72D, z1, 0.92F, 0.16F, 0.12F);
    }

    private void drawMarkerLights(BufferBuilder buf, TextureAtlasSprite glass,
                                  double hw, double y0, double z1) {
        drawLampPair(buf, glass, hw, y0 + 0.58D, z1, 1.0F, 0.93F, 0.72F);
    }

    /** 一对贴在 z 面上的小灯（尾灯 / 腰灯）。 */
    private void drawLampPair(BufferBuilder buf, TextureAtlasSprite tex, double hw,
                              double y, double z, float r, float g, float b) {
        double u = (tex.getMinU() + tex.getMaxU()) * 0.5D;
        double v = (tex.getMinV() + tex.getMaxV()) * 0.5D;
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int sign = -1; sign <= 1; sign += 2) {
            double cx = sign * hw * 0.55D;
            buf.pos(cx - 0.12D, y - 0.09D, z + 0.006D).tex(u, v).color(r, g, b, 1.0F).endVertex();
            buf.pos(cx + 0.12D, y - 0.09D, z + 0.006D).tex(u, v).color(r, g, b, 1.0F).endVertex();
            buf.pos(cx + 0.12D, y + 0.09D, z + 0.006D).tex(u, v).color(r, g, b, 1.0F).endVertex();
            buf.pos(cx - 0.12D, y + 0.09D, z + 0.006D).tex(u, v).color(r, g, b, 1.0F).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    // ================================================================ 车厢内部

    /**
     * 车厢内部：地板、内壁（带窗）、两端隔墙、座椅、扶手立柱、顶灯、墙上的控制终端。
     * <p>
     * 内壁贴图用 {@code train_interior}（浅色板 + 深色下裙），座椅用它、
     * 地板和立柱用金属，终端屏幕用 {@code train_terminal}。全部尺寸来自
     * {@link TrainSpec}，和乘客座位是同一组数。
     */
    private void drawInterior(BufferBuilder buf, TextureAtlasSprite wall, TextureAtlasSprite roof,
                             TextureAtlasSprite terminal, TextureAtlasSprite gear,
                             double hw, double y0, double y1, double z0, double z1) {
        double in = hw - 0.03D;
        double fy = y0 + 0.03D;
        double cy = y1 - 0.03D;
        double zA = z0 + 0.06D;
        double zB = z1 - 0.06D;
        double zc = (z0 + z1) * 0.5D;
        double wy0 = y0 + WIN_BOT;
        double wy1 = Math.min(y1 - 0.08D, y0 + WIN_TOP);

        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        faceQuad(buf, gear, -in, fy, zB, in, fy, zB, in, fy, zA, -in, fy, zA, 0.72F);
        faceQuad(buf, roof, -in, cy, zA, in, cy, zA, in, cy, zB, -in, cy, zB, 0.78F);
        // ★ 内侧的侧墙必须和外壳一样<b>留出门口</b>。
        //   以前内饰侧墙是一整面，外壳挖了门洞、门叶也滑开了，可门洞后面
        //   正好是内饰的墙 —— 于是"门永远关着"（外壳开了，里面堵着）。
        //   门洞宽度和碰撞箱一致（1.44），门楣 2.10。
        double[] gap = com.rsaudio.train.TrainGeometry.doorGap(zc);
        double gap0 = gap[0];
        double gap1 = gap[1];
        double doorTop = y0 + com.rsaudio.train.TrainGeometry.DOOR_TOP;
        for (int s = -1; s <= 1; s += 2) {
            double x = s * in;
            // 门洞两侧的整墙
            for (int seg = 0; seg < 2; seg++) {
                double za = seg == 0 ? zA : gap1;
                double zb = seg == 0 ? gap0 : zB;
                faceQuad(buf, wall, x, y0, za, x, wy0, za, x, wy0, zb, x, y0, zb, 1.0F);
                tintQuad(buf, wall, x, wy0, za, x, wy1, za, x, wy1, zb, x, wy0, zb,
                        0.30F, 0.36F, 0.44F);
            }
            // 窗上墙（整段）
            faceQuad(buf, wall, x, wy1, zA, x, y1, zA, x, y1, zB, x, wy1, zB, 1.0F);
            // 门楣：门洞正上方那一小条
            if (doorTop < wy1) {
                faceQuad(buf, wall, x, doorTop, gap0, x, wy1, gap0,
                        x, wy1, gap1, x, doorTop, gap1, 1.0F);
            }
        }
        for (int end = 0; end < 2; end++) {
            double z = end == 0 ? zA : zB;
            for (int s = -1; s <= 1; s += 2) {
                double xa = s * in;
                double xb = s * 0.45D;
                faceQuad(buf, wall, Math.min(xa, xb), y0, z, Math.max(xa, xb), y0, z,
                        Math.max(xa, xb), y1, z, Math.min(xa, xb), y1, z, 0.78F);
            }
            faceQuad(buf, wall, -0.45D, y1 - 0.42D, z, 0.45D, y1 - 0.42D, z,
                    0.45D, y1, z, -0.45D, y1, z, 0.78F);
            tintQuad(buf, gear, -0.44D, y0, z, -0.44D, y1 - 0.44D, z,
                    0.44D, y1 - 0.44D, z, 0.44D, y0, z, 0.16F, 0.18F, 0.22F);
        }
        // ★ 车厢加宽加长之后，座椅按"每侧 4 个、中间留过道"重排。
        //   这里不再用 TrainSpec.seatLocalZ（那是给"骑乘乘客"编号用的），
        //   而是按车厢实际长度均匀摆座位 —— 座位数 = SEATS_PER_CAR = 8。
        double[] seatZ = { -1.62D, -0.62D, 0.62D, 1.62D };
        for (int side = -1; side <= 1; side += 2) {
            double sx = side * 0.72D;
            for (double sz : seatZ) {
                // 坐垫
                box(buf, wall, sx - 0.30D, sx + 0.30D, y0 + 0.44D, y0 + 0.56D,
                        sz - 0.26D, sz + 0.26D, 1.0F);
                // 靠背（靠墙一侧）
                double b0 = side < 0 ? sx - 0.34D : sx + 0.24D;
                double b1 = side < 0 ? sx - 0.24D : sx + 0.34D;
                box(buf, wall, b0, b1, y0 + 0.56D, y0 + 1.18D, sz - 0.26D, sz + 0.26D, 1.0F);
                // 座椅腿
                box(buf, gear, sx - 0.20D, sx + 0.20D, y0 + 0.06D, y0 + 0.44D,
                        sz - 0.18D, sz + 0.18D, 0.55F);
            }
        }
        double poleZ0 = (zA + zB) * 0.5D + 0.85D;
        double poleZ1 = (zA + zB) * 0.5D - 0.85D;
        for (int s = -1; s <= 1; s += 2) {
            double x = s * (hw - 0.30D);
            for (int p = 0; p < 2; p++) {
                double z = p == 0 ? poleZ0 : poleZ1;
                box(buf, gear, x - 0.03D, x + 0.03D, y0 + 0.05D, y1 - 0.06D,
                        z - 0.03D, z + 0.03D, 0.75F);
            }
        }
        Tessellator.getInstance().draw();

        // 顶灯灯带：中间一条宽的主灯 + 两侧两条窄的（"够亮"）
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        double lz0 = zA + 0.30D;
        double lz1 = zB - 0.30D;
        for (double[] strip : new double[][] { { -0.42D, 0.42D }, { -1.02D, -0.86D }, { 0.86D, 1.02D } }) {
            tintQuad(buf, roof, strip[0], cy - 0.006D, lz0, strip[0], cy - 0.006D, lz1,
                    strip[1], cy - 0.006D, lz1, strip[1], cy - 0.006D, lz0,
                    LAMP_CABIN[0], LAMP_CABIN[1], LAMP_CABIN[2]);
        }
        Tessellator.getInstance().draw();

        drawWallTerminal(buf, gear, terminal, hw, y0, z0, z1);
    }

    /**
     * 贴在车厢内壁上的控制终端：外壳 + 屏幕（贴图自带标题条 / 线路折线 / 按键排）。
     * <p>
     * 它不是方块（车厢是纯渲染的），而是一块画在墙上的面板 ——
     * 玩家右键车体时服务端按"人在不在车厢里"决定能不能开界面。
     */
    private void drawWallTerminal(BufferBuilder buf, TextureAtlasSprite gear,
                                  TextureAtlasSprite screen, double hw, double y0,
                                  double z0, double z1) {
        double ty0 = y0 + 0.92D;
        double ty1 = y0 + 1.74D;
        double tz = (z0 + z1) * 0.5D + 1.45D;
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int s = -1; s <= 1; s += 2) {
            double xOuter = s * (hw - 0.02D);
            double xInner = s * (hw - 0.12D);
            // 外壳
            box(buf, gear, Math.min(xOuter, xInner), Math.max(xOuter, xInner),
                    ty0, ty1, tz - 0.46D, tz + 0.46D, 0.55F);
            // ★ 操作台面：从墙里伸出来一块，屏幕就装在上面 —— 光靠一块薄面板
            //   贴在墙上，玩家根本注意不到车厢里有终端（"根本没有终端"）。
            box(buf, gear, Math.min(xInner, s * (hw - 0.52D)), Math.max(xInner, s * (hw - 0.52D)),
                    y0 + 0.72D, ty0 + 0.04D, tz - 0.46D, tz + 0.46D, 0.62F);
            // 屏幕
            double xs = s * (hw - 0.125D);
            tintQuad(buf, screen, xs, ty0 + 0.06D, tz - 0.40D, xs, ty1 - 0.06D, tz - 0.40D,
                    xs, ty1 - 0.06D, tz + 0.40D, xs, ty0 + 0.06D, tz + 0.40D,
                    1.0F, 1.0F, 1.0F);
            // 屏幕边框（深色）
            box(buf, gear, Math.min(xOuter, xs), Math.max(xOuter, xs),
                    ty0, ty1, tz - 0.46D, tz - 0.40D, 0.30F);
            box(buf, gear, Math.min(xOuter, xs), Math.max(xOuter, xs),
                    ty0, ty1, tz + 0.40D, tz + 0.46D, 0.30F);
        }
        Tessellator.getInstance().draw();
    }

    // ================================================================ 零件

    /**
     * 一个轴对齐的方盒（六个面）。
     * <p>
     * ★ 只画四个侧面 + 底面 + 顶面，和 {@code faceQuad} 一样不区分内外 ——
     * 因为本渲染器开着 {@code disableCull}，绕序不影响可见性，
     * 而方盒是封闭的，深度测试会处理遮挡。
     */
    private void box(BufferBuilder buf, TextureAtlasSprite tex,
                     double x0, double x1, double y0, double y1, double z0, double z1, float lit) {
        // 前后（±Z）
        faceQuad(buf, tex, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, lit);
        faceQuad(buf, tex, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, lit);
        // 左右（±X）
        faceQuad(buf, tex, x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0, lit);
        faceQuad(buf, tex, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, lit);
        // 上 / 下
        faceQuad(buf, tex, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, lit);
        faceQuad(buf, tex, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, lit);
    }

    /**
     * 一片车门。<b>已停用</b>（2026-12-09）：门叶和内饰叠在一起，玩家从头到尾都以为
     * 内饰那块绿板才是门；门洞现在是通透的，不需要叶子。方法留着只为对照历史，
     * 不要再调用它。
     * <p>
     * 关门时两片在中间对拢（{@code ajar=0}），开门时各自向两端滑开。
     * <p>
     * ★ 用"滑动"而不是"透明度渐变"：列车门是塞拉门/滑门，滑动的观感才对；
     * 而且这里也不开混合，少一次状态切换。
     */
    private void drawDoorLeaf(BufferBuilder buf, TextureAtlasSprite tex, double hw,
                              double y0, double z0, double z1, float ajar, int sign) {
        double mid = (z0 + z1) * 0.5D;
        double half = DOOR_LEN * 0.5D;
        // 关：leaf 覆盖 [mid-sign*half*? ...]；开：整体向两端平移 DOOR_LEN
        double shift = ajar * DOOR_LEN;
        double a = mid + sign * shift;
        double b = a + sign * half;
        double lo = Math.min(a, b);
        double hi = Math.max(a, b);
        // 滑出车体范围就不再画（等价于"门缩进了车壁里"）
        if (hi < z0 || lo > z1) {
            return;
        }
        double eps = 0.012D;
        double yb = y0 + 0.05D;
        double yt = y0 + TrainSpec.CAR_H - 0.15D;
        faceQuad(buf, tex, sign * (hw + eps), yb, hi, sign * (hw + eps), yt, hi,
                sign * (hw + eps), yt, lo, sign * (hw + eps), yb, lo, 0.95F);
    }

    /**
     * 门洞里透出的车内暖光（一个贴在侧面的、略内陷的亮面）。
     * <p>
     * ★ 这一批要<b>开混合</b>：它是叠加在侧板上的半透明光，不是实体面。
     * 关着混合画的话它会把后面的车体色"顶掉"，看起来是一块贴上去的黄斑。
     * 画完立刻把混合关回去 —— 后面还有不透明的零件要画。
     * <p>
     * ★★ UV 必须取<b>一个确定的亮处</b>，不能随手写 {@code tex(0.5, 0.5)}：
     * {@code POSITION_TEX_COLOR} 的最终颜色是 {@code 顶点色 × 贴图采样值}，
     * 而 (0.5,0.5) 落在<b>图集里哪张图集块、那块是什么颜色</b>是不确定的
     * （取决于本版都注册了哪些贴图）。踩中一块暗贴图时"车内灯光"会变成一团黑 ——
     * 一个只在特定贴图集合下才出现的诡异现象。
     * 这里显式取门贴图的中心（门是中绿涂装，乘上去偏亮、不会把亮度吃掉）。
     */
    private void drawCabinGlow(BufferBuilder buf, TextureAtlasSprite tex,
                               double hw, double y0, double y1,
                               double z0, double z1, float ajar) {
        double mid = (z0 + z1) * 0.5D;
        double half = DOOR_LEN * 0.5D * Math.max(0.05F, ajar);
        double eps = 0.010D;
        float a = 0.55F * ajar;
        double u = (tex.getMinU() + tex.getMaxU()) * 0.5D;
        double v = (tex.getMinV() + tex.getMaxV()) * 0.5D;
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.depthMask(false);
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (int sign = -1; sign <= 1; sign += 2) {
            double x = sign * (hw - eps);
            double lo = mid - half;
            double hi = mid + half;
            // 手动上色（这一段要跟周围环境有明显亮度差，才读得出"里面亮着灯"）
            buf.pos(x, y0 + 0.05D, hi).tex(u, v)
                    .color(LAMP_CABIN[0], LAMP_CABIN[1], LAMP_CABIN[2], a).endVertex();
            buf.pos(x, y1 - 0.15D, hi).tex(u, v)
                    .color(LAMP_CABIN[0], LAMP_CABIN[1], LAMP_CABIN[2], a).endVertex();
            buf.pos(x, y1 - 0.15D, lo).tex(u, v)
                    .color(LAMP_CABIN[0], LAMP_CABIN[1], LAMP_CABIN[2], a).endVertex();
            buf.pos(x, y0 + 0.05D, lo).tex(u, v)
                    .color(LAMP_CABIN[0], LAMP_CABIN[1], LAMP_CABIN[2], a).endVertex();
        }
        Tessellator.getInstance().draw();
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
    }

    /** 带 RGB 三色的四边形（{@link #faceQuad} 只能给一个灰度亮度）。 */
    private static void tintQuad(BufferBuilder buf, TextureAtlasSprite tex,
                                 double ax, double ay, double az,
                                 double bx, double by, double bz,
                                 double cx, double cy, double cz,
                                 double dx, double dy, double dz,
                                 float r, float g, float b) {
        double u0 = tex.getMinU(), u1 = tex.getMaxU();
        double v0 = tex.getMinV(), v1 = tex.getMaxV();
        buf.pos(ax, ay, az).tex(u0, v1).color(r, g, b, 1.0F).endVertex();
        buf.pos(bx, by, bz).tex(u1, v1).color(r, g, b, 1.0F).endVertex();
        buf.pos(cx, cy, cz).tex(u1, v0).color(r, g, b, 1.0F).endVertex();
        buf.pos(dx, dy, dz).tex(u0, v0).color(r, g, b, 1.0F).endVertex();
    }

    // ================================================================ 画一个四边形

    /**
     * 画一个四边形（按给定顺序的四个角），整面用同一档亮度。
     * <p>
     * ★ UV 用 {@code tex} 的整幅（minU..maxU / minV..maxV）——
     * 因为这些贴图是"一块钢板"的自洽图案，铺在整个面上正好；
     * 按格重复的话要在车体这么小的面上平铺好几次，反而会糊成一团噪点。
     * <p>
     * ★ {@code lit} 必须落在 {@code 0..1}（见上面 LIT_* 的注释：超了会被截断成字节）。
     */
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
     * ★★★ 渲染自检：**只在确认出问题时出声**（每个实体 id 只判一次）。
     * <p>
     * 起因（2026-09-21）：玩家报「纯白车头 + 车厢是空气」，而 `latest.log` / `debug.log`
     * 全都干净 —— 这是个<b>静默</b>故障。当时的做法是把渲染器手里的读数全打出来取证，
     * 最后真凶另有其人（渲染器压根没被 RenderManager 收下，见
     * {@code ClientProxy.preInit} 那段时序注释）。这里把那次取证改造成三条
     * <b>长期</b>的静默故障出口，正常时一个字都不打：
     * <ol>
     *   <li><b>贴图没进方块图集</b> —— 拿到的是 {@code MissingTextureAtlasSprite}（不是 null），
     *       画出来是一片没有贴图的平面。修法：加进 {@code ClientModelRegistry.onTextureStitch}
     *       的缝合清单（1.12.2 的图集只收被模型 JSON 引用过的贴图）；</li>
     *   <li><b>读数包一直没到</b> —— {@code ClientTrainState.cars()} 兜底返回 0，
     *       于是<b>车厢一节都不画</b>（"人坐在空气上"），而聊天栏那句是<b>服务端</b>发的、
     *       照样写 2 节，两边不一致正是这条的特征。
     *       判据用 {@code ticksExisted}：读数包最多 20 刻推一次，
     *       车活过 60 刻还没收到就绝不可能是"路上还没到"；</li>
     *   <li><b>包到了、但说编组是 0 节</b> —— 和上一条是两回事（那边是网络、这边是内核状态），
     *       分开报才能一眼看出该查哪一头。</li>
     * </ol>
     * ★★★ <b>三个出口的"已报过"闸门各自独立，而且必须在判到结论的那一刻才记。</b>
     * 这里踩过一次很典型的坑：原先只有<b>一个</b> {@code DIAGNOSED} 集合，进函数先
     * {@code if (!add(id)) return;} —— 于是整套判断只在实体被渲染的<b>第一帧</b>跑。
     * 而第一帧几乎必然还没收到读数包（服务端最多 20 刻才推一次），
     * 那一刻 {@code ticksExisted} 又还没到 60 → <b>② 这条出口永远不可能响</b>，
     * 而它的沉默恰恰会被当成"读数包没问题"的证据。
     * <p>
     * 通式：<b>"判过一次就不再判"与"条件还没成熟就先别报"凑在一起 = 一条死代码。</b>
     * 闸门只能用来防止<b>已经成立</b>的结论重复上报，不能用来代替"时机"。
     */
    /** ① 贴图：图集在资源重载那一刻就定了，按实体判一次就够 */
    private static final java.util.Set<Integer> TEX_DIAGNOSED = new java.util.HashSet<Integer>();
    /** ② 读数包没到：只在真判到"超时仍没到"时才记，收到之后本条就再也不看了 */
    private static final java.util.Set<Integer> NO_PACKET_REPORTED = new java.util.HashSet<Integer>();
    /** ③ 包到了、但内核说编组是 0 节（和 ② 是两回事） */
    private static final java.util.Set<Integer> ZERO_CARS_REPORTED = new java.util.HashSet<Integer>();

    private static void diagnose(EntityTrain entity, int[] st, int cars,
                                 TextureAtlasSprite side, TextureAtlasSprite roof,
                                 TextureAtlasSprite nose, TextureAtlasSprite end,
                                 TextureAtlasSprite bogie, TextureAtlasSprite door,
                                 TextureAtlasSprite metal, TextureAtlasSprite glass,
                                 TextureAtlasSprite interior, TextureAtlasSprite terminal) {
        Integer id = Integer.valueOf(entity.getEntityId());

        // ---- ② 读数包还没到：★ 每帧都重判，直到真收到为止。
        //   必须在下面那个"每实体只看一次"的闸门<b>之前</b> —— 见上面那段通式：
        //   实体被渲染的第一帧几乎必然还没收到包（服务端最多 20 刻才推一次），
        //   把这条判断放进一次性闸门里 = 永远判不出来，而它的沉默又会被当成好消息。
        if (st == null) {
            if (entity.ticksExisted > 60 && NO_PACKET_REPORTED.add(id)) {
                com.rsaudio.RsAudio.warn("[列车] 实体 %d 已活 %d tick 仍未收到读数包"
                                + " —— 车厢会按 0 节画（人坐在空气上）。查 RsAudio.preInit 的 registerModEntity"
                                + " 与 PacketHandler 里 PacketTrainSync 的注册",
                        id, Integer.valueOf(entity.ticksExisted));
            }
        } else if (cars == 0 && ZERO_CARS_REPORTED.add(id)) {
            // ---- ③ 包到了，但内核说编组就是 0 节。和 ② 是两回事（一个是网络、一个是内核状态），
            //   分开报才能一眼看出该查哪一头。
            com.rsaudio.RsAudio.warn("[列车] 读数包说实体 %d 的编组是 0 节（相位 %d、乘客 %d）"
                            + " —— 车厢一节都不会画。这不是渲染问题：内核槽 12 就是 0，"
                            + "去查这车是不是被一节节摘光了（USABLE_CARS=%d 才算可运营）",
                    id, Integer.valueOf(ClientTrainState.phase(st)),
                    Integer.valueOf(ClientTrainState.passengers(st)),
                    Integer.valueOf(TrainSpec.USABLE_CARS));
        }

        // ---- ① 贴图：图集在资源重载那一刻就定了，所以按实体判一次就够
        if (!TEX_DIAGNOSED.add(id)) {
            return;
        }
        String[] names = {TrainTextures.BODY_SIDE, TrainTextures.BODY_ROOF, TrainTextures.BODY_NOSE,
                TrainTextures.BODY_END, TrainTextures.BOGIE, TrainTextures.DOOR,
                TrainTextures.METAL, TrainTextures.WINDOW, TrainTextures.INTERIOR,
                TrainTextures.TERMINAL};
        TextureAtlasSprite[] sprites = {side, roof, nose, end, bogie, door,
                metal, glass, interior, terminal};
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
                    + " —— 把这几张加进 ClientModelRegistry.onTextureStitch 的缝合清单"
                    + "（1.12.2 的图集只收被模型 JSON 引用过的贴图，渲染器直接引用的必须手工缝合）",
                    bad.toString());
        }
    }

    /** 贴图的三种状态：拿到真的 / 没进图集（missingno）/ 连对象都没有 */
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

    /**
     * 门的开度 0..1。
     * <p>
     * ★ 用相位近似，不追求精确的分段进度：真正逐 tick 的开门动画在
     * {@code TrainCore} 里有（{@code doorTimer}），但那个值<b>不在同步包里</b> ——
     * 为客户端的门动画专门多发一个字段不值得（每 20 刻才推一次，拿来做
     * 12 刻的动画本来也不够用）。
     * 所以这里是"分相位给开度"：开门段 0.5、停站 1.0、关门段 0.5、其它 0。
     * 观感上足够，而且<b>永远不会和内核的真实状态矛盾到"门开着却上不去"</b>，
     * 因为"能不能上车"是服务端判定的，跟这里画什么无关。
     */
    private static float doorAjar(int phase, boolean manual) {
        if (manual) {
            return 1.0F;
        }
        switch (phase) {
            case TrainSpec.PH_DWELL:
                return 1.0F;
            case TrainSpec.PH_DOOR_OPENING:
            case TrainSpec.PH_DOOR_CLOSING:
                return 0.55F;
            default:
                return 0.0F;
        }
    }

    /** 把角度差归一化到 (-180, 180]，避免 yaw 从 359 → 1 时插值绕一圈 */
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
