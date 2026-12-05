package com.hbmzz.console.block;

import com.hbmzz.console.core.ConsoleSpec;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 面板火把：把控制台的某条通道变成<b>真正的红石信号</b>。
 *
 * <h3>怎么用</h3>
 * <ol>
 *   <li>在控制台旁边（8 格内）放一个面板火把；</li>
 *   <li><b>潜行右键</b>火把：切换它跟着哪条通道（0..15）；</li>
 *   <li>面板上那条通道的值是多少，火把就发多强的红石信号。</li>
 * </ol>
 *
 * <h3>★ 火把自己不"找面板"</h3>
 * {@link com.hbmzz.console.tile.TileConsole#updateTorches()} 每 tick 扫一次 8 格内的火把，
 * 把通道值写进火把的方块状态；火把发信号时只读自己的状态 ——
 * 红石查询每 tick 要调用很多次，那条路上不能做扫描。
 */
public class BlockPanelTorch extends Block {

    /** 跟着哪条通道（0..15） */
    public static final PropertyInteger CHANNEL =
            PropertyInteger.create("channel", 0, ConsoleSpec.CHANNEL_MAX);
    /** 当前输出强度（0..15），由面板刷新 */
    public static final PropertyInteger POWER = PropertyInteger.create("power", 0, 15);

    public BlockPanelTorch() {
        super(Material.ROCK);
        // ★ 同上：注册名不给，game 直接起不来
        setRegistryName(com.hbmzz.HBMZZ.MODID, "panel_torch");
        setUnlocalizedName(com.hbmzz.HBMZZ.MODID + ".panel_torch");
        setDefaultState(this.blockState.getBaseState()
                .withProperty(CHANNEL, Integer.valueOf(0))
                .withProperty(POWER, Integer.valueOf(0)));
        setHardness(1.0F);
        setLightLevel(0.25F);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, CHANNEL, POWER);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState()
                .withProperty(CHANNEL, Integer.valueOf(meta & 15))
                .withProperty(POWER, Integer.valueOf((meta >> 4) & 15));
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(CHANNEL) | (state.getValue(POWER) << 4);
    }

    @Override
    public int damageDropped(IBlockState state) {
        return 0;
    }

    /** ★ 这才是它存在的意义：把通道值变成红石信号 */
    @Override
    public int getWeakPower(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        return state.getValue(POWER);
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        ItemStack held = player.getHeldItem(hand);
        if (!held.isEmpty() && held.getItem() instanceof ItemBlock) {
            return false;
        }
        if (!world.isRemote) {
            int ch = state.getValue(CHANNEL);
            if (player.isSneaking()) {
                // 潜行右键：切换它跟着哪条通道
                int next = (ch + 1) % ConsoleSpec.CHANNELS;
                world.setBlockState(pos, state
                        .withProperty(CHANNEL, Integer.valueOf(next))
                        .withProperty(POWER, Integer.valueOf(0)), 3);
                world.notifyNeighborsOfStateChange(pos, this, false);
                player.sendStatusMessage(new TextComponentTranslation(
                        "chat.hbmzz.console.torch_channel", Integer.valueOf(next)), true);
            } else {
                // 普通右键：报一下当前通道和强度
                player.sendStatusMessage(new TextComponentTranslation(
                        "chat.hbmzz.console.torch_info",
                        Integer.valueOf(ch), Integer.valueOf(state.getValue(POWER))), true);
            }
        }
        return true;
    }
}
