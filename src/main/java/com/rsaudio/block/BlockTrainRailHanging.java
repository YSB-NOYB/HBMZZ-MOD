package com.rsaudio.block;

import com.rsaudio.RsAudio;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 倒挂式单轨：梁贴在天花板上，列车挂在梁下面。
 *
 * <h3>★ 为什么是另一种方块，而不是同一个方块多加一个属性</h3>
 * 1.12 的方块元数据只有 4 位（meta 0..15）。单轨的形状（四个方向接没接上）
 * 已经把这 4 位吃满了，再塞一个"倒挂"位，{@code getMetaFromState} 就会返回 16，
 * Forge 在注册时遍历方块状态、拿 meta 当数组下标，直接
 * {@code ArrayIndexOutOfBoundsException: 16} —— 整个客户端起不来。
 * 所以倒挂单独成一个方块类，形状属性照旧 16 个值。
 * <p>
 * 两种梁<b>互不连接</b>（见 {@link BlockTrainRail#connectsTo}）：走行面差一格多，
 * 接上就是列车在接缝处瞬移。
 */
public class BlockTrainRailHanging extends BlockTrainRail {

    /** 梁体占的上半格（0.625..1.0），碰撞盒也在这里 */
    private static final AxisAlignedBB HANG_BB =
            new AxisAlignedBB(0.0D, com.rsaudio.train.TrainSpec.HANG_BEAM_BOTTOM, 0.0D, 1.0D, 1.0D, 1.0D);

    public BlockTrainRailHanging() {
        // ★ 父类构造不碰注册名，这里设一次；Forge 不允许二次 setRegistryName。
        super(Material.IRON);
        setRegistryName(RsAudio.MODID, "train_rail_hanging");
        setUnlocalizedName(RsAudio.MODID + ".train_rail_hanging");
    }

    @Override
    public IBlockState getStateForPlacement(World worldIn, BlockPos pos, EnumFacing facing, float hitX,
                                            float hitY, float hitZ, int meta, EntityLivingBase placer) {
        return getDefaultState();
    }

    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess worldIn, BlockPos pos) {
        return HANG_BB.offset(pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return HANG_BB;
    }
}
