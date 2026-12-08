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
 * 工作站（装饰）：显示器 + 键盘托盘。
 *
 * <p>和机柜一样是"薄"方块（10/16），前面留出键盘的进深；屏幕亮/暗两套贴图，
 * 由 {@link #LIT} 状态选择。亮着的时候像有人在用，机房才不像标本。
 */
public class BlockWorkstation extends Block {

    public static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    public static final PropertyBool LIT = PropertyBool.create("lit");

    /** 深度 10/16，靠"键盘托盘"那侧收进来 */
    protected static final AxisAlignedBB BOX =
            new AxisAlignedBB(0.0D, 0.0D, 0.1875D, 1.0D, 1.0D, 0.8125D);

    public BlockWorkstation() {
        super(Material.IRON);
        setRegistryName(RsAudio.MODID, "workstation");
        setUnlocalizedName(RsAudio.MODID + ".workstation");
        setCreativeTab(RsAudioTab.INSTANCE);
        setHardness(2.6F);
        setResistance(10.0F);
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

    /** 右键切换屏幕亮灭 —— 一点零成本的可玩性，也方便截图时挑状态 */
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
        return BOX;
    }

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }
}
