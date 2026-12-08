package com.rsaudio.network;

import com.rsaudio.tile.TileHuangPoster;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 客户端 -> 服务端：把一张自定义图片绑定到纪念挂画的某一页。
 *
 * <p>只传<strong>文件名</strong>，不传图片字节。服务端写进方块实体后走
 * {@code getUpdateTag} 把新状态同步给所有客户端，所以不需要专门的下行包。
 * fileName 传空串 = 取消绑定、恢复该页的内置画面。</p>
 */
public class PacketHuangPosterSet implements IMessage {

    private BlockPos pos = BlockPos.ORIGIN;
    private int page;
    private String fileName = "";

    public PacketHuangPosterSet() {
    }

    public PacketHuangPosterSet(BlockPos pos, int page, String fileName) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        this.page = page;
        this.fileName = fileName == null ? "" : fileName;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.pos = BlockPos.fromLong(buf.readLong());
        this.page = buf.readByte();
        this.fileName = ByteBufUtils.readUTF8String(buf);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(pos.toLong());
        buf.writeByte(page);
        ByteBufUtils.writeUTF8String(buf, fileName == null ? "" : fileName);
    }

    public static class Handler implements IMessageHandler<PacketHuangPosterSet, IMessage> {

        @Override
        public IMessage onMessage(final PacketHuangPosterSet message, MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                World world = player.world;
                if (world == null || !world.isBlockLoaded(message.pos)) {
                    return;
                }
                // 距离校验：防止改到很远处的别人的画
                if (player.getDistanceSq(message.pos.getX() + 0.5D, message.pos.getY() + 0.5D,
                        message.pos.getZ() + 0.5D) > 64.0D * 64.0D) {
                    return;
                }
                TileEntity te = world.getTileEntity(message.pos);
                if (!(te instanceof TileHuangPoster)) {
                    return;
                }
                TileHuangPoster poster = (TileHuangPoster) te;
                poster.setCustom(message.page, message.fileName);
                poster.syncToClient();
            });
            return null;
        }
    }
}
