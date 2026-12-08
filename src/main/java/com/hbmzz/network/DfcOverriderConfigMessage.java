/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * See NOTICE.md for third-party provenance.
 */

package com.hbmzz.network;

import com.hbmzz.tile.TileEntityDfcOverrider;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;

/**
 * 霸屏器的内容 / 颜色 / 时长配置（客户端 -> 服务端，服务端权威校验）。
 * 存进方块实体后走 update tag 同步回来，所以没有专门的下行包。
 */
public class DfcOverriderConfigMessage implements IMessage {

    private BlockPos pos = BlockPos.ORIGIN;
    private String text = "";
    private int color;
    private int ticks;

    public DfcOverriderConfigMessage() {
    }

    public DfcOverriderConfigMessage(BlockPos pos, String text, int color, int ticks) {
        this.pos = pos == null ? BlockPos.ORIGIN : pos;
        this.text = text == null ? "" : text;
        this.color = color;
        this.ticks = ticks;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.pos = BlockPos.fromLong(buf.readLong());
        this.text = ByteBufUtils.readUTF8String(buf);
        this.color = buf.readInt();
        this.ticks = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeLong(pos.toLong());
        ByteBufUtils.writeUTF8String(buf, text == null ? "" : text);
        buf.writeInt(color);
        buf.writeInt(ticks);
    }

    public static class Handler implements IMessageHandler<DfcOverriderConfigMessage, IMessage> {

        @Override
        public IMessage onMessage(final DfcOverriderConfigMessage message, MessageContext ctx) {
            if (!ctx.side.isServer()) {
                return null;
            }
            final EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (player.getDistanceSqToCenter(message.pos) > 64.0D * 64.0D) {
                    return;
                }
                TileEntity te = player.world.getTileEntity(message.pos);
                if (te instanceof TileEntityDfcOverrider) {
                    ((TileEntityDfcOverrider) te).apply(message.text, message.color, message.ticks);
                }
            });
            return null;
        }
    }
}
