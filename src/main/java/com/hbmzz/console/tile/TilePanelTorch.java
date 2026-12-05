package com.hbmzz.console.tile;

import com.hbmzz.console.core.ConsoleSpec;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/**
 * 面板火把的方块实体：只存<b>跟着哪条通道</b>（0..15）。
 *
 * <h3>★ 为什么通道不放进方块状态</h3>
 * Forge 注册方块时会遍历所有状态，把 <code>getMetaFromState</code> 的返回值塞进一个
 * <b>boolean[16]</b> 的表（{@code GameData$BlockCallbacks.onAdd}）——
 * meta 一旦超过 15 就直接 {@code ArrayIndexOutOfBoundsException}，<b>游戏起不来</b>。
 * <p>
 * 所以：强度（0..15）留在方块状态里（红石查询要快，不能每次去查方块实体），
 * 通道放进方块实体（只有玩家切换通道和面板刷新时才动，频率低）。
 */
public class TilePanelTorch extends TileEntity {

    /** 跟着哪条通道 */
    private int channel;

    public TilePanelTorch() {
    }

    public int channel() {
        return channel;
    }

    /** 切到下一条通道（潜行右键） */
    public int nextChannel() {
        channel = (channel + 1) % ConsoleSpec.CHANNELS;
        markDirty();
        return channel;
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setInteger("Ch", channel);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        channel = ConsoleSpec.clampChannel(tag.getInteger("Ch"));
    }
}
