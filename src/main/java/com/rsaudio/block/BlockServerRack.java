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
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.Random;

/**
 * 服务器机柜（装饰）。
 *
 * <h3>为什么是"不完整方块"</h3>
 * 机柜真实厚度只有一格的三分之二，前面还要塞进一盏状态灯。做成整格立方体的话，
 * 贴着机柜放别的设备就会顶出一截，机房看起来像堆砖。所以碰撞盒收进去，
 * 模型也只有 12/16 厚。</i>
 *
 * <h3>状态灯怎么闪</h3>
 * 客户端 {@link #randomDisplayTick} 里按方块状态的 {@link LIT} 切换 —— 两套贴图
 * （亮/灭）交替，节拍由位置哈希决定，于是同一排机柜不会齐刷刷同步闪，
 * 看起来像各自在跑负载。不写方块实体：这种纯装饰不值一个 TE。
 */
public class BlockServerRack extends Block {

    public static final PropertyDirection FACING = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    /** 状态灯亮/灭。用方块状态而不是随机 tick 换贴图，是为了让它能被 GSV 影射到同一套模型 */
    public static final PropertyBool LIT = PropertyBool.create("lit");

    /** 柜体厚度 12/16，背靠背放置时才不会互相穿插 */
    protected static final AxisAlignedBB BOX =
            new AxisAlignedBB(0.0D, 0.0D, 0.0625D, 1.0D, 1.0D, 0.9375D);

    public BlockServerRack() {
        super(Material.IRON);
        setRegistryName(RsAudio.MODID, "server_rack");
        setUnlocalizedName(RsAudio.MODID + ".server_rack");
        setCreativeTab(RsAudioTab.INSTANCE);
        setHardness(3.0F);
        setResistance(12.0F);
        setSoundType(SoundType.METAL);
        setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(LIT, Boolean.FALSE));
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
        // 正面朝向放置者（面朝玩家），和机房里"柜门对着走道"一致
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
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

    @Override
    public void randomDisplayTick(IBlockState state, World world, BlockPos pos, Random rand) {
        // 每个柜子自己的节拍：位置哈希 + 随机，避免整排同频
        int seed = (pos.getX() * 73856093) ^ (pos.getY() * 19349663) ^ (pos.getZ() * 83492791);
        if ((rand.nextInt(100) + (Math.abs(seed) % 100)) % 100 < 6) {
            world.setBlockState(pos, state.withProperty(LIT, !state.getValue(LIT)), 2);
        }
    }

}
