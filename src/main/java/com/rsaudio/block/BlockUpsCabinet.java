package com.rsaudio.block;

import com.rsaudio.RsAudio;
import com.rsaudio.RsAudioTab;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

/**
 * 电源柜 / UPS（装饰）：正面是一块小 LCD 加两排散热格栅。
 *
 * <p>整格方块 —— 它通常是立在机柜旁边当"供电"的，做成整格更稳，也不会和机柜之间留缝。
 * 亮/暗两套贴图由 {@link #LIT} 选择；右键（潜行）切换。
 */
public class BlockUpsCabinet extends Block {

    public static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    public static final PropertyBool LIT = PropertyBool.create("lit");

    public BlockUpsCabinet() {
        super(Material.IRON);
        setRegistryName(RsAudio.MODID, "ups_cabinet");
        setUnlocalizedName(RsAudio.MODID + ".ups_cabinet");
        setCreativeTab(RsAudioTab.INSTANCE);
        setHardness(3.4F);
        setResistance(16.0F);
        setSoundType(SoundType.METAL);
        setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(LIT, Boolean.TRUE));
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, LIT);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(FACING).getHorizontalIndex() | (state.getValue(LIT) ? 4 : 0);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState()
                .withProperty(FACING, EnumFacing.getHorizontal(meta & 3))
                .withProperty(LIT, (meta & 4) != 0);
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                            float hitX, float hitY, float hitZ, int meta,
                                            EntityLivingBase placer) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                     net.minecraft.entity.player.EntityPlayer player,
                                     net.minecraft.util.EnumHand hand, EnumFacing facing,
                                     float hitX, float hitY, float hitZ) {
        if (!player.isSneaking()) {
            return false;
        }
        if (!world.isRemote) {
            world.setBlockState(pos, state.cycleProperty(LIT), 2);
        }
        return true;
    }

    @Override
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return FULL_BLOCK_AABB;
    }
}
