package com.hbmzz.console.net;

import com.hbmzz.console.core.ConsoleCore;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.tile.TileConsole;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 客户端 → 服务端：面板上的一次操作。
 *
 * <h3>★ 全部输入都当作不可信</h3>
 * 客户端发来的是"我想把第几个元件改成多少值"这种话，服务器必须自己验：
 * <ul>
 *   <li>人是不是真的站在面板前（距离卡 {@link ConsoleSpec#MAX_DISTANCE} 格）；</li>
 *   <li>元件下标在不在范围内；</li>
 *   <li>类型 id 是不是注册过的；</li>
 *   <li>坐标 / 尺寸有没有越界。</li>
 * </ul>
 * 不验的话，改个包就能隔着半个地图改别人的面板，或者塞一个超大元件把面板撑爆。
 */
public class PacketConsoleAction implements IMessage {

    private BlockPos pos = BlockPos.ORIGIN;
    private int act;
    private int index;
    private int value;
    private int x;
    private int y;
    private int w;
    private int h;
    private int channel;
    private int mode;
    private String type = "";
    private String label = "";
    private int theme;
    // ---- 控件工作流
    private boolean invert;
    private int scaleMin;
    private int scaleMax;
    private int workMode;
    private int interlock;
    // ---- 面板几何（照 CCP）
    private float ga;
    private float gb;
    private float gc;
    private float gd;
    private float gh;
    private float gt;
    private boolean gup;

    public PacketConsoleAction() {
    }

    public PacketConsoleAction(BlockPos pos, int act) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        this.act = act;
    }

    // ---- 静态工厂：把参数填好再发 ----

    /** 操作元件（扳开关 / 推杆 / 滑块） */
    public static PacketConsoleAction setValue(BlockPos pos, int index, int value) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_SET_VALUE);
        p.index = index;
        p.value = value;
        return p;
    }

    /** 改元件：加 / 移 / 删 / 改属性 */
    public static PacketConsoleAction edit(BlockPos pos, int mode, int index,
                                           String type, int x, int y, int w, int h,
                                           int channel, int gaugeMode, String label) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_EDIT);
        p.mode = mode;
        p.index = index;
        p.type = type == null ? "" : type;
        p.x = x;
        p.y = y;
        p.w = w;
        p.h = h;
        p.channel = channel;
        p.value = gaugeMode;
        p.label = label == null ? "" : label;
        return p;
    }

    /** 改配色 */
    public static PacketConsoleAction theme(BlockPos pos, int palette) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_THEME);
        p.theme = palette;
        return p;
    }

    /** 改面板尺寸 */
    public static PacketConsoleAction size(BlockPos pos, int w, int h) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_EDIT);
        p.mode = 2;
        p.w = w;
        p.h = h;
        return p;
    }

    /**
     * 改面板几何：四边裁剪 a/b/c/d + 高端高度 + 倾角 + 朝上还是朝下。
     * <p>★ 与 CCP 一致：a/b/c/d 裁的是方块面上的矩形，height/angle 决定斜板怎么立起来。
     */
    public static PacketConsoleAction geometry(BlockPos pos, float a, float b, float c, float d,
                                               float height, float tilt, boolean up) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_EDIT);
        p.mode = 3;
        p.ga = a;
        p.gb = b;
        p.gc = c;
        p.gd = d;
        p.gh = height;
        p.gt = tilt;
        p.gup = up;
        return p;
    }

    /**
     * 改元件的工作流属性：通道 / 取反 / 量程 / 模式 / 互锁。
     */
    public static PacketConsoleAction widgetProps(BlockPos pos, int index, int channel,
                                                  boolean invert, int scaleMin, int scaleMax,
                                                  int workMode, int interlock, int gaugeMode,
                                                  String label) {
        PacketConsoleAction p = new PacketConsoleAction(pos, ConsoleSpec.ACT_EDIT);
        p.mode = 4;
        p.index = index;
        p.channel = channel;
        p.invert = invert;
        p.scaleMin = scaleMin;
        p.scaleMax = scaleMax;
        p.workMode = workMode;
        p.interlock = interlock;
        p.value = gaugeMode;
        p.label = label == null ? "" : label;
        return p;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.pos = BlockPos.fromLong(buf.readLong());
        this.act = buf.readByte();
        this.index = buf.readInt();
        this.value = buf.readInt();
        this.x = buf.readInt();
        this.y = buf.readInt();
        this.w = buf.readInt();
        this.h = buf.readInt();
        this.channel = buf.readInt();
        this.mode = buf.readInt();
        this.theme = buf.readInt();
        this.invert = buf.readBoolean();
        this.scaleMin = buf.readInt();
        this.scaleMax = buf.readInt();
        this.workMode = buf.readInt();
        this.interlock = buf.readInt();
        this.ga = buf.readFloat();
        this.gb = buf.readFloat();
        this.gc = buf.readFloat();
        this.gd = buf.readFloat();
        this.gh = buf.readFloat();
        this.gt = buf.readFloat();
        this.gup = buf.readBoolean();
        int tl = buf.readShort();
        if (tl < 0 || tl > 256) {
            tl = 0;
        }
        this.type = buf.readCharSequence(tl, java.nio.charset.StandardCharsets.UTF_8).toString();
        int ll = buf.readShort();
        if (ll < 0 || ll > 256) {
            ll = 0;
        }
        this.label = buf.readCharSequence(ll, java.nio.charset.StandardCharsets.UTF_8).toString();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(pos.toLong());
        buf.writeByte(act);
        buf.writeInt(index);
        buf.writeInt(value);
        buf.writeInt(x);
        buf.writeInt(y);
        buf.writeInt(w);
        buf.writeInt(h);
        buf.writeInt(channel);
        buf.writeInt(mode);
        buf.writeInt(theme);
        buf.writeBoolean(invert);
        buf.writeInt(scaleMin);
        buf.writeInt(scaleMax);
        buf.writeInt(workMode);
        buf.writeInt(interlock);
        buf.writeFloat(ga);
        buf.writeFloat(gb);
        buf.writeFloat(gc);
        buf.writeFloat(gd);
        buf.writeFloat(gh);
        buf.writeFloat(gt);
        buf.writeBoolean(gup);
        buf.writeCharSequence(type, java.nio.charset.StandardCharsets.UTF_8);
        buf.writeCharSequence(label, java.nio.charset.StandardCharsets.UTF_8);
    }

    public static class Handler implements IMessageHandler<PacketConsoleAction, IMessage> {

        @Override
        public IMessage onMessage(final PacketConsoleAction msg, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            if (player == null) {
                return null;
            }
            final World world = player.world;
            // ★ 网络线程不碰世界：整段挪到主线程
            net.minecraft.server.MinecraftServer server = player.getServer();
            if (server == null) {
                return null;
            }
            server.addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    apply(player, world, msg);
                }
            });
            return null;
        }

        private static void apply(EntityPlayerMP player, World world, PacketConsoleAction msg) {
            TileEntity te = world.getTileEntity(msg.pos);
            if (!(te instanceof TileConsole)) {
                return;
            }
            // ★ 距离校验：界面是站在面板前打开的
            if (player.getDistanceSq(msg.pos.getX() + 0.5D, msg.pos.getY() + 0.5D,
                    msg.pos.getZ() + 0.5D) > ConsoleSpec.MAX_DISTANCE * ConsoleSpec.MAX_DISTANCE) {
                return;
            }
            TileConsole tile = (TileConsole) te;
            ConsoleCore core = tile.core();
            switch (msg.act) {
                case ConsoleSpec.ACT_SET_VALUE:
                    core.setWidgetValue(msg.index, msg.value);
                    break;
                case ConsoleSpec.ACT_EDIT:
                    applyEdit(core, msg);
                    break;
                case ConsoleSpec.ACT_THEME:
                    core.state().theme().palette = msg.theme;
                    core.state().clampWidgets();
                    tile.markDirty();
                    com.hbmzz.console.api.ConsoleApi.fireLayout(tile.getPos());
                    tile.syncToClients();
                    break;
                default:
                    break;
            }
        }

        /** 编辑操作：0 加 / 1 改 / 2 改面板尺寸 / 3 删 */
        private static void applyEdit(ConsoleCore core, PacketConsoleAction msg) {
            com.hbmzz.console.core.ConsolePanelState s = core.state();
            switch (msg.mode) {
                case 0: {
                    // 加元件：类型必须是注册过的
                    if (com.hbmzz.console.api.ConsoleApi.type(msg.type) == null) {
                        return;
                    }
                    ConsoleWidgetState w = new ConsoleWidgetState(msg.type,
                            msg.x, msg.y, msg.w, msg.h, msg.channel);
                    w.gaugeMode = msg.value;
                    w.label = msg.label;
                    s.add(w);
                    break;
                }
                case 1: {
                    ConsoleWidgetState w = s.widget(msg.index);
                    if (w == null) {
                        return;
                    }
                    w.x = Math.max(0, Math.min(s.getWidth() - 1, msg.x));
                    w.y = Math.max(0, Math.min(s.getHeight() - 1, msg.y));
                    w.channel = ConsoleSpec.clampChannel(msg.channel);
                    w.gaugeMode = msg.value;
                    w.label = msg.label;
                    break;
                }
                case 2:
                    s.setSize(msg.w, msg.h);
                    break;
                case 3:
                    // 面板几何
                    s.setGeometry(msg.ga, msg.gb, msg.gc, msg.gd, msg.gh, msg.gt, msg.gup);
                    break;
                case 4: {
                    // 控件工作流属性
                    ConsoleWidgetState w = s.widget(msg.index);
                    if (w == null) {
                        return;
                    }
                    w.channel = ConsoleSpec.clampChannel(msg.channel);
                    w.invert = msg.invert;
                    w.scaleMin = msg.scaleMin < 0 ? -1 : msg.scaleMin;
                    w.scaleMax = msg.scaleMax < 0 ? -1 : msg.scaleMax;
                    w.mode = msg.workMode < 0 ? 0 : (msg.workMode > 2 ? 2 : msg.workMode);
                    w.interlock = msg.interlock < 0 ? -1 : ConsoleSpec.clampChannel(msg.interlock);
                    w.gaugeMode = msg.value;
                    w.label = msg.label;
                    break;
                }
                case 5:
                    s.remove(msg.index);
                    break;
                default:
                    return;
            }
            s.clampWidgets();
        }
    }
}
