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

package com.hbmzz.tile;

import com.hbmzz.block.BlockDfcOverrider;
import com.hbmzz.dfc.DfcGlobalControl;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

/**
 * DFC 监视器强制霸屏器的方块实体。
 *
 * <p>存一份"要显示什么 + 什么颜色 + 持续多久"。红石上升沿（每 2 tick 采样一次，
 * 和代码广播器一致）触发 {@link DfcGlobalControl#forceAll}，把这份配置推给全图每台
 * DFC 监视器。潜行右键开配置窗口，普通右键也能直接触发一次（方便没接红石时测试）。</p>
 */
public class TileEntityDfcOverrider extends TileEntity implements ITickable {

    /** 默认显示内容（"黑客入侵"直接可用）。 */
    public static final String DEFAULT_TEXT = "HACKED";
    /** 默认红色。 */
    public static final int DEFAULT_COLOR = 0xFFFF3B30;
    /** 默认持续 200 tick（10 秒），0 = 一直显示。 */
    public static final int DEFAULT_TICKS = 200;

    private String text = DEFAULT_TEXT;
    private int color = DEFAULT_COLOR;
    private int ticks = DEFAULT_TICKS;
    private boolean lastPowered;
    private int triggers;

    public String getText() {
        return text == null ? "" : text;
    }

    public int getColor() {
        return color;
    }

    public int getTicks() {
        return ticks;
    }

    public int getTriggers() {
        return triggers;
    }

    /** 配置窗口保存：清洗后写进来，返回是否真的变了。 */
    public boolean apply(String newText, int newColor, int newTicks) {
        String safe = clean(newText, 64);
        int c = newColor;
        if ((c & 0x00FFFFFF) == 0) {
            c = (c & 0xFF000000) | DEFAULT_COLOR;   // 纯黑看不清，回退默认红
        }
        int t = Math.max(0, Math.min(20 * 60 * 10, newTicks));   // 最长 10 分钟
        boolean changed = !safe.equals(this.text) || c != this.color || t != this.ticks;
        this.text = safe.isEmpty() ? DEFAULT_TEXT : safe;
        this.color = c;
        this.ticks = t;
        if (changed) {
            markDirty();
            sync();
        }
        return changed;
    }

    private static String clean(String s, int limit) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < limit; i++) {
            char ch = s.charAt(i);
            if (ch >= 0x20 && ch != 0x7F) {
                sb.append(ch);
            }
        }
        return sb.toString().trim();
    }

    /** 立即向全图广播一次，返回被强制的台数。 */
    public int fire() {
        this.triggers++;
        markDirty();
        int n = DfcGlobalControl.forceAll(getText(), getColor(), getTicks());
        notifyNearby(n);
        return n;
    }

    private void notifyNearby(int n) {
        if (world == null) {
            return;
        }
        String msg = "\u00a7c[DFC \u9738\u5c4f] \u5df2\u63a5\u7ba1 " + n + " \u53f0\u76d1\u89c6\u5668\u3002";
        for (net.minecraft.entity.player.EntityPlayer p : world.playerEntities) {
            if (p instanceof net.minecraft.entity.player.EntityPlayerMP
                    && p.getDistanceSqToCenter(pos) <= 64.0D * 64.0D) {
                p.sendMessage(new TextComponentString(msg));
            }
        }
    }

    @Override
    public void update() {
        if (world == null || world.isRemote) {
            return;
        }
        if ((world.getTotalWorldTime() & 1L) != 0L) {
            return;
        }
        boolean powered = world.isBlockPowered(pos);
        if (powered && !lastPowered) {
            fire();
        }
        lastPowered = powered;
        setPoweredState(powered);
    }

    private void setPoweredState(boolean powered) {
        net.minecraft.block.state.IBlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof BlockDfcOverrider
                && state.getValue(BlockDfcOverrider.POWERED) != powered) {
            world.setBlockState(pos, state.withProperty(BlockDfcOverrider.POWERED, powered), 3);
        }
    }

    private void sync() {
        if (world != null && !world.isRemote) {
            world.notifyBlockUpdate(pos, world.getBlockState(pos), world.getBlockState(pos), 3);
        }
    }

    // ------------------------------------------------------------------- nbt

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setString("text", getText());
        compound.setInteger("color", color);
        compound.setInteger("ticks", ticks);
        compound.setInteger("triggers", triggers);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.text = compound.hasKey("text") ? clean(compound.getString("text"), 64) : DEFAULT_TEXT;
        this.color = compound.hasKey("color") ? compound.getInteger("color") : DEFAULT_COLOR;
        this.ticks = compound.hasKey("ticks") ? compound.getInteger("ticks") : DEFAULT_TICKS;
        this.triggers = compound.getInteger("triggers");
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        return writeToNBT(new NBTTagCompound());
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 3, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity packet) {
        readFromNBT(packet.getNbtCompound());
    }

    @Override
    public boolean shouldRefresh(World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }
}
