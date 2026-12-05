package com.hbmzz.console.net;

import com.hbmzz.console.tile.TileConsole;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 服务端 → 客户端：面板的完整状态。
 *
 * <p>★ 传的是<b>整份</b>（尺寸、配色、元件、通道值），不是增量。
 * 面板一屏就那么点数据，整份传反而简单：客户端不用维护"我这份和服务器差在哪"，
 * 也不会出现"改了一半没同步"的中间态。
 */
public class PacketConsoleSync implements IMessage {

    private BlockPos pos = BlockPos.ORIGIN;
    private NBTTagCompound data = new NBTTagCompound();

    public PacketConsoleSync() {
    }

    public PacketConsoleSync(BlockPos pos, NBTTagCompound data) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        this.data = data == null ? new NBTTagCompound() : data;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.pos = BlockPos.fromLong(buf.readLong());
        NBTTagCompound tag = ByteBufUtils.readTag(buf);
        this.data = tag == null ? new NBTTagCompound() : tag;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(pos.toLong());
        ByteBufUtils.writeTag(buf, data);
    }

    public BlockPos pos() {
        return pos;
    }

    public NBTTagCompound data() {
        return data;
    }

    /** 发给附近所有能看到这块面板的客户端 */
    public static void sendToTracking(TileConsole tile) {
        if (tile == null || tile.getWorld() == null || tile.getWorld().isRemote) {
            return;
        }
        World world = tile.getWorld();
        PacketConsoleSync msg = new PacketConsoleSync(tile.getPos(), tile.getUpdateTag());
        NetworkRegistry.TargetPoint tp = new NetworkRegistry.TargetPoint(
                world.provider.getDimension(), tile.getPos().getX() + 0.5D,
                tile.getPos().getY() + 0.5D, tile.getPos().getZ() + 0.5D, 64.0D);
        com.hbmzz.network.NetworkHandler.INSTANCE.sendToAllAround(msg, tp);
    }

    /** 发给某一个玩家 */
    public static void sendTo(EntityPlayerMP player, TileConsole tile) {
        if (player == null || tile == null) {
            return;
        }
        com.hbmzz.network.NetworkHandler.INSTANCE.sendTo(
                new PacketConsoleSync(tile.getPos(), tile.getUpdateTag()), player);
    }

    public static class Handler implements IMessageHandler<PacketConsoleSync, IMessage> {

        @Override
        public IMessage onMessage(final PacketConsoleSync message, MessageContext ctx) {
            // 客户端侧由方块实体的更新包负责（TileConsole#onDataPacket），
            // 这个包只用于"界面刚打开时补一份完整状态"。
            com.hbmzz.HBMZZ.logger.info("[控制台] 收到同步包 @ %s", message.pos());
            return null;
        }
    }
}
