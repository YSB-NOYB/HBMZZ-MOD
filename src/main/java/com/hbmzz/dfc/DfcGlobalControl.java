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

package com.hbmzz.dfc;

import com.hbmzz.tile.TileEntityDFCMonitor;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

/**
 * 全图 DFC 监视器的强制控制入口（服务端专用）。
 *
 * <p>霸屏器 / 复位器触发时调这里，扫过<strong>所有已加载维度</strong>的方块实体表，
 * 对每台 DFC 监视器直接改状态。监视器自己走 update tag 把新状态同步给正在看它的
 * 客户端，所以不需要额外的广播包 —— 而且这样"全图"是真的跨维度，不是只管主世界。</p>
 *
 * <p>只操作已加载区块里的监视器：未加载区块的监视器在玩家过去时会从 NBT 读到
 * 刚存下的强制状态（forceText 跟着存档走），所以断区也不会漏。</p>
 */
public final class DfcGlobalControl {

    private DfcGlobalControl() {
    }

    /** 让全图所有 DFC 监视器显示同一段文字和颜色。返回被改的台数。 */
    public static int forceAll(String text, int color, int ticks) {
        int count = 0;
        for (World world : allWorlds()) {
            if (world == null) {
                continue;
            }
            // 复制一份索引遍历，避免同步时修改列表
            java.util.List<TileEntity> list = world.loadedTileEntityList;
            for (int i = 0; i < list.size(); i++) {
                TileEntity te = list.get(i);
                if (te instanceof TileEntityDFCMonitor && !te.isInvalid()) {
                    ((TileEntityDFCMonitor) te).forceDisplay(text, color, ticks);
                    count++;
                }
            }
        }
        return count;
    }

    /** 复位全图所有 DFC 监视器到默认状态。返回被改的台数。 */
    public static int resetAll() {
        int count = 0;
        for (World world : allWorlds()) {
            if (world == null) {
                continue;
            }
            java.util.List<TileEntity> list = world.loadedTileEntityList;
            for (int i = 0; i < list.size(); i++) {
                TileEntity te = list.get(i);
                if (te instanceof TileEntityDFCMonitor && !te.isInvalid()) {
                    ((TileEntityDFCMonitor) te).resetDisplay();
                    count++;
                }
            }
        }
        return count;
    }

    private static World[] allWorlds() {
        try {
            return DimensionManager.getWorlds();
        } catch (Throwable t) {
            return new World[0];
        }
    }
}
