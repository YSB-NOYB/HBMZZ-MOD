package com.hbmzz.console.net;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;

/**
 * 控制台界面的路由：两个界面共用一个 handler，用 id 区分。
 *
 * <p>★ 服务端不返回容器：这个界面没有物品栏，纯粹是"看面板 / 改面板"。
 * 面板的状态本来就是世界状态（方块实体），不需要再开一个容器同步一遍。
 */
public class ConsoleGuiHandler implements IGuiHandler {

    /** 操作界面：看仪表、扳开关 */
    public static final int GUI_OPERATE = 0;
    /** 编辑界面：拖元件、增删、改尺寸和配色 */
    public static final int GUI_EDITOR = 1;

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        return null;
    }

    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        TileEntity te = world.getTileEntity(new BlockPos(x, y, z));
        if (!(te instanceof com.hbmzz.console.tile.TileConsole)) {
            return null;
        }
        com.hbmzz.console.tile.TileConsole tile = (com.hbmzz.console.tile.TileConsole) te;
        if (id == GUI_EDITOR) {
            return new com.hbmzz.console.client.GuiConsoleEditor(tile);
        }
        return new com.hbmzz.console.client.GuiConsole(tile);
    }
}
