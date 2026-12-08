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

import com.hbmzz.block.BlockDfcResetter;
import com.hbmzz.dfc.DfcGlobalControl;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;

/**
 * DFC 监视器强制复位器的方块实体。
 *
 * <p>红石上升沿（每 2 tick 采样）触发 {@link DfcGlobalControl#resetAll}，把全图
 * 每台 DFC 监视器的强制显示和普通警报都清掉，回到默认页面。普通右键也能手动触发。</p>
 */
public class TileEntityDfcResetter extends TileEntity implements ITickable {

    private boolean lastPowered;
    private int triggers;

    public int getTriggers() {
        return triggers;
    }

    /** 立即复位全图，返回被复位的台数。 */
    public int fire() {
        this.triggers++;
        markDirty();
        int n = DfcGlobalControl.resetAll();
        if (world != null) {
            String msg = "\u00a7a[DFC \u590d\u4f4d] \u5df2\u6062\u590d " + n + " \u53f0\u76d1\u89c6\u5668\u3002";
            for (net.minecraft.entity.player.EntityPlayer p : world.playerEntities) {
                if (p instanceof net.minecraft.entity.player.EntityPlayerMP
                        && p.getDistanceSqToCenter(pos) <= 64.0D * 64.0D) {
                    p.sendMessage(new TextComponentString(msg));
                }
            }
        }
        return n;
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
        if (state.getBlock() instanceof BlockDfcResetter
                && state.getValue(BlockDfcResetter.POWERED) != powered) {
            world.setBlockState(pos, state.withProperty(BlockDfcResetter.POWERED, powered), 3);
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger("triggers", triggers);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.triggers = compound.getInteger("triggers");
    }

    @Override
    public boolean shouldRefresh(World world, BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }
}
