/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Portions of the render structure and the offscreen-canvas pipeline are derived
 * from JiezhiMod by Shushang de Jiezhi, used under written permission to license
 * them under GPL-3.0. See AUTHORIZATION.md.
 * See NOTICE.md for third-party provenance.
 */

package com.hbmzz.tile;

import com.hbmzz.block.BlockConsolePanel;
import com.hbmzz.dfc.ConsoleRig;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.AxisAlignedBB;

/**
 * 吊装式工业显示器的公共方块实体：只回答「这台机器现在倾到第几档」。
 *
 * <p>倾角是机器自己的属性，不是格子的属性：一块 2x2 的面板挂在原点格上，四格共用同一个
 * 铰链角度。所以它必须存在方块实体里、跟着存档走、跟着更新包走——存在客户端渲染器里就会
 * 出现"走进区块时面板先立起来再慢慢倒下去"，而存在方块状态里则要为每个朝向乘上五档倾角，
 * 方块状态爆炸成二十个变体，只为了记一个纯外观的数字。</p>
 *
 * <p>倾角只影响渲染，所以它走 {@code SPacketUpdateTileEntity} 这条慢通道就够：放下去那一刻
 * 同步一次，之后不再变。</p>
 */
public abstract class TileEntityPanelScreen extends TileEntity implements ITickable {

    /** 吊装默认 30 度；贴墙放时会被改成 {@link ConsoleRig#TILT_WALL}。 */
    protected int tilt = ConsoleRig.TILT_CEILING;

    /**
     * 屏幕尺寸（占多少格）。和倾角一样是机器自己的属性，存方块实体、跟存档走、
     * 跟更新包走。潜行右键循环修改，即时生效。渲染器读这两个值决定面板大小。
     */
    protected int screenCols = 2;
    protected int screenRows = 2;

    /** 子类覆盖：这块屏的初始尺寸（来自 config）。 */
    protected int defaultCols() {
        return 2;
    }

    protected int defaultRows() {
        return 2;
    }

    /** 构造后调用一次，把 config 默认值灌进来（config 在 TE 创建前已加载）。 */
    protected void initScreenSize() {
        this.screenCols = clampCols(defaultCols());
        this.screenRows = clampRows(defaultRows());
    }

    private static int clampCols(int c) {
        return Math.max(1, Math.min(6, c));
    }

    private static int clampRows(int r) {
        return Math.max(1, Math.min(6, r));
    }

    public int getScreenCols() {
        return this.screenCols;
    }

    public int getScreenRows() {
        return this.screenRows;
    }

    /** 设置尺寸并同步。保持宽高在 1..6。 */
    public void setScreenSize(int cols, int rows) {
        int c = clampCols(cols);
        int r = clampRows(rows);
        if (c == this.screenCols && r == this.screenRows) {
            return;
        }
        this.screenCols = c;
        this.screenRows = r;
        markDirty();
        sync();
    }

    /** 潜行右键循环：2x2 -> 3x2 -> 4x3 -> 1x1 -> 2x2 ...，返回新尺寸描述。 */
    public String cycleSize() {
        int c = this.screenCols + 1;
        int r = this.screenRows;
        if (c > 6) {
            c = 1;
            r = this.screenRows + 1;
            if (r > 6) {
                r = 1;
            }
        }
        setScreenSize(c, r);
        return this.screenCols + "\u00d7" + this.screenRows;
    }

    public int getTilt() {
        return this.tilt;
    }

    public void setTilt(int tilt) {
        int clamped = ConsoleRig.clampTilt(tilt);
        if (clamped == this.tilt) {
            return;
        }
        this.tilt = clamped;
        markDirty();
        sync();
    }

    /**
     * 包围盒按整台面板放大。
     *
     * <p>不放大就会被剔除掉：方块实体渲染器的可见性跟着原点格那一个方块走，而面板向上、
     * 向右各多占一格，玩家站在侧面看时原点格在视锥外、屏幕却还在视野里，于是整台机器
     * 凭空消失又凭空出现。DFC 监视器早就是这么做的。</p>
     */
    @Override
    public AxisAlignedBB getRenderBoundingBox() {
        return new AxisAlignedBB(getPos()).grow(
                this.screenCols + 1.0D,
                this.screenRows + 1.0D,
                this.screenCols + 1.0D);
    }

    protected void sync() {
        if (this.world != null && !this.world.isRemote) {
            this.world.notifyBlockUpdate(this.pos, this.world.getBlockState(this.pos),
                    this.world.getBlockState(this.pos), 3);
        }
    }

    // ------------------------------------------------------------------- nbt

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger("tilt", this.tilt);
        compound.setInteger("screenCols", this.screenCols);
        compound.setInteger("screenRows", this.screenRows);
        return compound;
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.tilt = ConsoleRig.clampTilt(compound.getInteger("tilt"));
        if (compound.hasKey("screenCols")) {
            this.screenCols = clampCols(compound.getInteger("screenCols"));
        } else {
            this.screenCols = clampCols(defaultCols());
        }
        if (compound.hasKey("screenRows")) {
            this.screenRows = clampRows(compound.getInteger("screenRows"));
        } else {
            this.screenRows = clampRows(defaultRows());
        }
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        return writeToNBT(new NBTTagCompound());
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(this.pos, 3, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity packet) {
        readFromNBT(packet.getNbtCompound());
    }

    @Override
    public boolean shouldRefresh(net.minecraft.world.World world, net.minecraft.util.math.BlockPos pos,
                                 net.minecraft.block.state.IBlockState oldState,
                                 net.minecraft.block.state.IBlockState newState) {
        return oldState.getBlock() != newState.getBlock();
    }
}
