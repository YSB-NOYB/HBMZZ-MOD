package com.rsaudio.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 服务端 -> 客户端：这台车现在该放哪首歌（空名 = 停）。
 *
 * <h3>★ 为什么"放什么歌"要由服务端广播，而不是各客户端自己记</h3>
 * 音乐是<b>这台车</b>的属性（谁上车都听同一首），不是某个玩家的偏好 ——
 * 和音频播放器的音源挂在方块实体上同一个道理。服务端记一份，玩家进出视距
 * 时靠实体生成数据（{@code EntityTrain.writeSpawnData}）补，改歌时靠这个包推。
 * <p>
 * ★ 这个包<b>不带位置</b>：客户端从实体 id 找车，音量由"人在不在车厢里"现算。
 * 带位置的话，车一动就得每 tick 重发一遍 —— 而车厢音乐的听感本来就不该跟着
 * 车头坐标做距离衰减（人在车里，永远"就在声源上"）。
 */
public class PacketTrainAudio implements IMessage {

    private int entityId;
    private String soundName = "";
    private boolean loop = true;
    private boolean reasim;

    public PacketTrainAudio() {
    }

    public PacketTrainAudio(int entityId, String soundName, boolean loop, boolean reasim) {
        this.entityId = entityId;
        this.soundName = soundName == null ? "" : soundName;
        this.loop = loop;
        this.reasim = reasim;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.entityId = buf.readInt();
        this.soundName = ByteBufUtils.readUTF8String(buf);
        this.loop = buf.readBoolean();
        this.reasim = buf.readBoolean();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(entityId);
        ByteBufUtils.writeUTF8String(buf, soundName == null ? "" : soundName);
        buf.writeBoolean(loop);
        buf.writeBoolean(reasim);
    }

    public static class Handler implements IMessageHandler<PacketTrainAudio, IMessage> {

        @Override
        public IMessage onMessage(final PacketTrainAudio message, MessageContext ctx) {
            Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                @Override
                public void run() {
                    com.rsaudio.client.TrainCabinAudio.play(message.entityId,
                            message.soundName, message.loop, message.reasim);
                }
            });
            return null;
        }
    }
}
