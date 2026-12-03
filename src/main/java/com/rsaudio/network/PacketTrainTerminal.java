package com.rsaudio.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 服务端 -> 客户端：打开车厢控制终端，并带上界面要显示的那一份数据。
 *
 * <h3>★ 为什么要专门一个"开界面"的包</h3>
 * 别的机器都是方块：客户端右键时自己就能 {@code getTileEntity} 读到数据，
 * 于是界面可以直接 {@code new GuiXxx(pos)}。列车不是方块 —— 车厢是纯渲染的，
 * 只有车头一个实体，而"这台车现在有哪些站、叫了哪一站、在放什么歌"
 * 全在<b>服务端的内核</b>里（客户端那份内核不 tick、也不扫轨道）。
 * 所以界面必须等服务端把这份快照送过来才能开。
 *
 * <h3>★ 站名是字符串数组，不是"让客户端自己扫"</h3>
 * 客户端如果自己扫站台，得到的顺序会和内核的时刻表（沿轨道排的 route）不一致 ——
 * 那正是历史上出过 {@code ABAABA} 站序的那个坑。站序只有一个权威：内核的 route。
 */
public class PacketTrainTerminal implements IMessage {

    private int entityId;
    private String[] stations = new String[0];
    private int requested = -1;
    private String music = "";
    private boolean loop = true;
    private boolean reasim;
    private int passengers;
    private int capacity;
    private int phase;
    private int fail;
    private double speed;

    public PacketTrainTerminal() {
    }

    public PacketTrainTerminal(int entityId, String[] stations, int requested, String music,
                               boolean loop, boolean reasim, int passengers, int capacity,
                               int phase, int fail, double speed) {
        this.entityId = entityId;
        this.stations = stations == null ? new String[0] : stations;
        this.requested = requested;
        this.music = music == null ? "" : music;
        this.loop = loop;
        this.reasim = reasim;
        this.passengers = passengers;
        this.capacity = capacity;
        this.phase = phase;
        this.fail = fail;
        this.speed = speed;
    }

    public int getEntityId() {
        return entityId;
    }

    public String[] getStations() {
        return stations;
    }

    public int getRequested() {
        return requested;
    }

    public String getMusic() {
        return music;
    }

    public boolean isLoop() {
        return loop;
    }

    public boolean isReasim() {
        return reasim;
    }

    public int getPassengers() {
        return passengers;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getPhase() {
        return phase;
    }

    public int getFail() {
        return fail;
    }

    public double getSpeed() {
        return speed;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.entityId = buf.readInt();
        int n = buf.readShort();
        if (n < 0 || n > 4096) {
            n = 0;
        }
        this.stations = new String[n];
        for (int i = 0; i < n; i++) {
            this.stations[i] = ByteBufUtils.readUTF8String(buf);
        }
        this.requested = buf.readInt();
        this.music = ByteBufUtils.readUTF8String(buf);
        this.loop = buf.readBoolean();
        this.reasim = buf.readBoolean();
        this.passengers = buf.readInt();
        this.capacity = buf.readInt();
        this.phase = buf.readByte();
        this.fail = buf.readByte();
        this.speed = buf.readFloat();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeShort(stations == null ? 0 : stations.length);
        if (stations != null) {
            for (String s : stations) {
                ByteBufUtils.writeUTF8String(buf, s == null ? "" : s);
            }
        }
        buf.writeInt(requested);
        ByteBufUtils.writeUTF8String(buf, music == null ? "" : music);
        buf.writeBoolean(loop);
        buf.writeBoolean(reasim);
        buf.writeInt(passengers);
        buf.writeInt(capacity);
        buf.writeByte(phase);
        buf.writeByte(fail);
        buf.writeFloat((float) speed);
    }

    public static class Handler implements IMessageHandler<PacketTrainTerminal, IMessage> {

        @Override
        public IMessage onMessage(final PacketTrainTerminal message, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    Minecraft mc = Minecraft.getMinecraft();
                    if (mc.world == null) {
                        return;
                    }
                    // 已经在终端界面里：不要用同一份快照重开一次（会丢掉玩家正在输入的内容）。
                    // 双击、两种右键事件同时到达时都可能触发第二条快照。
                    if (mc.currentScreen instanceof com.rsaudio.client.GuiTrainTerminal) {
                        return;
                    }
                    mc.displayGuiScreen(new com.rsaudio.client.GuiTrainTerminal(message));
                }
            });
            return null;
        }
    }
}
