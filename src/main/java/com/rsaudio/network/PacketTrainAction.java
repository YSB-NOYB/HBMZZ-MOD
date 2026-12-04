package com.rsaudio.network;

import com.rsaudio.entity.EntityTrain;
import com.rsaudio.train.TrainCore;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 客户端 -> 服务端：车厢控制终端上的每一次操作。
 *
 * <h3>★ 一个包管五件事，但每条都带"我是哪台车的"</h3>
 * 终端不是一个方块（车厢是纯渲染的），所以它没有坐标可用作身份 ——
 * 唯一稳定的身份就是<b>车头实体 id</b>。所有动作都带这个 id，
 * 服务端第一件事就是"这个玩家真的在这台车上吗"，否则任何人都能远程
 * 把别人园区里的车叫走、或者塞一首歌进去。
 *
 * <h3>★ 音乐只发"一个音源名"，不放文件</h3>
 * 曲目名（本地 ogg 的名字，或网易云的 {@code nmc_<id>}）是 rsaudio 现成的音源标识。
 * 服务端把它记在车头上并广播给周围客户端，客户端各放各的 ——
 * 和音频播放器 {@code PacketPlaySound} 同一个模型，只是"播放位置"从方块换成了车。
 */
public class PacketTrainAction implements IMessage {

    /** 请求列车在时刻表里的第 arg 站停靠（站台呼叫按钮的等价物） */
    public static final int ACT_STATION = 1;
    /** 打开终端界面（服务端回一份时刻表数据） */
    public static final int ACT_OPEN = 2;
    /** 下车 */
    public static final int ACT_DISMOUNT = 3;
    /** 播放音乐（soundName 为空 = 停止） */
    public static final int ACT_MUSIC = 4;
    /** 停止音乐 */
    public static final int ACT_STOP_MUSIC = 5;
    /** 调车厢尺寸：arg = 0 车长 / 1 车宽，amount = 变化量（格） */
    public static final int ACT_SIZE = 6;
    /** 手动开门/关门 */
    public static final int ACT_DOOR = 7;

    private int entityId;
    private int action;
    private int arg;
    private String soundName = "";
    private boolean loop;
    private boolean reasim;
    /** 尺寸调整量（只对 ACT_SIZE 有效） */
    private float amount;

    public PacketTrainAction() {
    }

    public PacketTrainAction(int entityId, int action, int arg) {
        this(entityId, action, arg, "", true, false);
    }

    public PacketTrainAction(int entityId, int action, int arg, String soundName,
                             boolean loop, boolean reasim) {
        this.entityId = entityId;
        this.action = action;
        this.arg = arg;
        this.soundName = soundName == null ? "" : soundName;
        this.loop = loop;
        this.reasim = reasim;
    }

    public PacketTrainAction(int entityId, int action, int arg, float amount) {
        this(entityId, action, arg, "", true, false);
        this.amount = amount;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.entityId = buf.readInt();
        this.action = buf.readByte();
        this.arg = buf.readInt();
        this.soundName = ByteBufUtils.readUTF8String(buf);
        this.loop = buf.readBoolean();
        this.reasim = buf.readBoolean();
        this.amount = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeByte(action);
        buf.writeInt(arg);
        ByteBufUtils.writeUTF8String(buf, soundName == null ? "" : soundName);
        buf.writeBoolean(loop);
        buf.writeBoolean(reasim);
        buf.writeFloat(amount);
    }

    public static class Handler implements IMessageHandler<PacketTrainAction, IMessage> {

        @Override
        public IMessage onMessage(final PacketTrainAction message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    World world = player.world;
                    if (world == null) {
                        return;
                    }
                    Entity e = world.getEntityByID(message.entityId);
                    if (!(e instanceof EntityTrain) || e.isDead) {
                        return;
                    }
                    EntityTrain train = (EntityTrain) e;
                    // ★ 权限判据只有一条：你人在车上。
                    //   不要求"正在骑"，因为"走进车厢"在服务端是靠包围盒判的
                    //   （见 EntityTrain.isInsideCabin），而骑乘只是它的一种姿态。
                    if (!train.isPlayerAboard(player)) {
                        return;
                    }
                    switch (message.action) {
                        case ACT_STATION: {
                            TrainCore core = train.getCore();
                            core.requestStation(message.arg);
                            break;
                        }
                        case ACT_OPEN:
                            train.sendTerminalData(player);
                            break;
                        case ACT_DISMOUNT:
                            train.leaveTrain(player);
                            break;
                        case ACT_MUSIC:
                            train.setMusic(message.soundName, message.loop, message.reasim);
                            break;
                        case ACT_DOOR:
                            train.requestDoorToggle();
                            break;
                        case ACT_SIZE:
                            train.adjustSize(message.arg, message.amount);
                            break;
                        case ACT_STOP_MUSIC:
                            train.setMusic("", message.loop, message.reasim);
                            break;
                        default:
                            break;
                    }
                }
            });
            return null;
        }
    }
}
