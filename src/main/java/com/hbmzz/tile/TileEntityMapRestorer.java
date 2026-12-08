/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 */
package com.hbmzz.tile;

import com.hbmzz.HBMZZ;
import com.hbmzz.block.BlockMapRestorer;
import com.hbmzz.worldsave.WorldSnapshot;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

import java.util.List;

/**
 * 地图还原器的方块实体。
 *
 * <p><b>右键</b>（服务端）拍下整个存档的快照并存到存档目录；<b>红石上升沿</b>（每 2 tick 采样）
 * 立刻把世界还原到快照。两者都只在服务端做，主线程同步执行。</p>
 *
 * <h3>"不可被任何手段打断"怎么保证</h3>
 * <ol>
 *   <li>还原在收到上升沿的那一 tick 里<b>一次性同步跑完</b>（{@link WorldSnapshot#restore()}），
 *       中间不 yield、不排到下一 tick —— 没有可插入的窗口。</li>
 *   <li>静态闸门 {@link #RESTORING}：还原期间任何其它还原器的右键/红石触发一律拒绝，
 *       杜绝同一 tick 多个还原器重入、或还原回调里又触发还原。</li>
 *   <li>快照字节存在存档目录，不依赖网络；客户端断线、玩家退出、区块卸载都不影响这次还原。</li>
 * </ol>
 */
public class TileEntityMapRestorer extends TileEntity implements ITickable {

    /** 全局还原闸门：任意一台还原器在还原时，其它还原器一律不接活 */
    private static volatile boolean RESTORING = false;

    private boolean lastPowered;
    /** 累计触发次数（存档持久化） */
    private int triggers;
    /** 上次操作的反馈（给右键的人） */
    private String lastMessage = "";

    public int getTriggers() {
        return triggers;
    }

    public String getLastMessage() {
        return lastMessage;
    }

    /** 右键：拍快照。返回给玩家看的消息。 */
    public String captureSnapshot() {
        if (world == null || world.isRemote) {
            return "";
        }
        if (RESTORING) {
            return "\u00a7c[地图还原器] 正在还原中，无法拍照。";
        }
        WorldSnapshot snap = WorldSnapshot.capture();
        if (snap == null) {
            lastMessage = "\u00a7c[地图还原器] 快照失败（存档过大或采集出错，见服务器日志）。";
        } else if (snap.lastError != null) {
            lastMessage = "\u00a7c[地图还原器] " + snap.lastError;
        } else {
            WorldSnapshot.save(world, snap);
            lastMessage = String.format(
                    "\u00a7a[地图还原器] 已拍下整个存档：%d 个维度 / %d 区块 / %d 方块 / %d 方块实体（%d ms）",
                    snap.dims.size(), snap.chunkCount, snap.blockCount, snap.tileCount, snap.elapsedMs);
            HBMZZ.logger.info(lastMessage.replace("\u00a7a", ""));
        }
        markDirty();
        return lastMessage;
    }

    /** 立即还原整个存档。返回给玩家看的消息。 */
    public String restoreSnapshot() {
        if (world == null || world.isRemote) {
            return "";
        }
        if (RESTORING) {
            return "\u00a7c[地图还原器] 已有还原在进行中，忽略本次触发。";
        }
        WorldSnapshot snap = WorldSnapshot.load(world);
        if (snap == null) {
            lastMessage = "\u00a7c[地图还原器] 没有快照可还原，请先右键拍照。";
            markDirty();
            return lastMessage;
        }
        RESTORING = true;
        int placed;
        try {
            placed = snap.restore();
        } finally {
            RESTORING = false;
        }
        this.triggers++;
        if (placed < 0) {
            lastMessage = "\u00a7c[地图还原器] 还原出错，请看服务器日志。";
        } else {
            lastMessage = String.format(
                    "\u00a7a[地图还原器] 已还原整个存档：%d 个方块，耗时 %d ms（不可打断）",
                    placed, snap.elapsedMs);
            HBMZZ.logger.info(lastMessage.replace("\u00a7a", ""));
        }
        markDirty();
        return lastMessage;
    }

    @Override
    public void update() {
        if (world == null || world.isRemote) {
            return;
        }
        if ((world.getTotalWorldTime() & 1L) != 0L) {
            return;
        }
        if (RESTORING) {
            return;
        }
        boolean powered = world.isBlockPowered(pos);
        if (powered && !lastPowered) {
            restoreSnapshot();
        }
        lastPowered = powered;
        setPoweredState(powered);
    }

    private void setPoweredState(boolean powered) {
        net.minecraft.block.state.IBlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof BlockMapRestorer
                && state.getValue(BlockMapRestorer.POWERED) != powered) {
            world.setBlockState(pos, state.withProperty(BlockMapRestorer.POWERED, powered), 3);
        }
    }

    /** 把消息发给附近的玩家（右键/红石触发后调用） */
    public void notifyNearby(String msg) {
        if (world == null || msg == null || msg.isEmpty()) {
            return;
        }
        for (EntityPlayer p : world.playerEntities) {
            if (p instanceof EntityPlayerMP && p.getDistanceSqToCenter(pos) <= 64.0D * 64.0D) {
                p.sendMessage(new TextComponentString(msg));
            }
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger("triggers", triggers);
        if (lastMessage != null) {
            compound.setString("lastMessage", lastMessage);
        }
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.triggers = compound.getInteger("triggers");
        this.lastMessage = compound.hasKey("lastMessage") ? compound.getString("lastMessage") : "";
    }

    @Override
    public boolean shouldRefresh(World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }
}
