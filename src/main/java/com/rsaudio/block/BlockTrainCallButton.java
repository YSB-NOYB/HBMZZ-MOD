package com.rsaudio.block;

import com.rsaudio.RsAudio;
import com.rsaudio.RsAudioTab;
import com.rsaudio.entity.EntityTrain;
import com.rsaudio.block.BlockTrainStation;
import com.rsaudio.train.TrainSpec;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.List;
import java.util.Random;

/**
 * 站台呼叫按钮：钉在月台上，按一下就把这条线上<b>最近的那台车</b>叫过来。
 *
 * <h3>按下去之后发生什么</h3>
 * <ol>
 *   <li>先在 {@link TrainSpec#CALL_TRAIN_RADIUS} 范围内找列车实体，优先找
 *       "时刻表里真有我这一站"的那台（否则会把隔壁线路的车叫来）；</li>
 *   <li>把"我这一站"翻译成时刻表里的序号（{@code TrainCore.findStationNear}）；</li>
 *   <li>发停靠请求（{@code TrainCore.requestStation}）：列车会把限速放大
 *       {@link TrainSpec#CALL_SPEED_BOOST} 倍、<b>跳过沿途其它站</b>直奔这一站，
 *       到站后自动恢复时刻表。</li>
 * </ol>
 *
 * <h3>★ 为什么不自己 tick</h3>
 * 这个方块只有一个状态位（指示灯亮不亮）。按下去时点亮、{@link TrainSpec#CALL_LAMP_TICKS}
 * 刻后由一次 {@code scheduleBlockUpdate} 熄灭，和站台的"放下一格、下一 tick 继承"
 * 是同一种用法 —— 不需要方块实体，也不会每 tick 扫世界。
 */
public class BlockTrainCallButton extends Block {

    /** 按钮面朝哪边（朝玩家） */
    public static final PropertyEnum<EnumFacing> FACING =
            PropertyEnum.create("facing", EnumFacing.class, EnumFacing.Plane.HORIZONTAL);
    /** 刚被按过（指示灯亮） */
    public static final PropertyBool LIT = PropertyBool.create("lit");

    /** 面板厚度：4/16 格（模型里那块底板）。碰撞盒跟着朝向走，玩家不会撞到一格空气墙 */
    private static final double PLATE = 0.25D;

    public BlockTrainCallButton() {
        super(Material.IRON);
        setRegistryName(RsAudio.MODID, "train_call_button");
        setUnlocalizedName(RsAudio.MODID + ".train_call_button");
        setCreativeTab(RsAudioTab.INSTANCE);
        setHardness(3.0F);
        setResistance(30.0F);
        setSoundType(SoundType.METAL);
        setDefaultState(this.blockState.getBaseState()
                .withProperty(FACING, EnumFacing.NORTH)
                .withProperty(LIT, Boolean.FALSE));
    }

    // ------------------------------------------------------------------ 状态

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, FACING, LIT);
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState()
                .withProperty(FACING, EnumFacing.getHorizontal(meta & 3))
                .withProperty(LIT, (meta & 4) != 0);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        int meta = state.getValue(FACING).getHorizontalIndex();
        if (state.getValue(LIT)) {
            meta |= 4;
        }
        return meta;
    }

    @Override
    public IBlockState getStateForPlacement(World worldIn, BlockPos pos, EnumFacing facing, float hitX,
                                            float hitY, float hitZ, int meta, EntityLivingBase placer) {
        return getDefaultState().withProperty(FACING, placer.getHorizontalFacing().getOpposite());
    }

    // ------------------------------------------------------------------ 几何

    @Override
    public boolean isFullCube(IBlockState state) {
        return false;
    }

    @Override
    public boolean isOpaqueCube(IBlockState state) {
        return false;
    }

    @Override
    public EnumBlockRenderType getRenderType(IBlockState state) {
        return EnumBlockRenderType.MODEL;
    }

    private static AxisAlignedBB box(EnumFacing facing) {
        switch (facing) {
            case SOUTH:
                return new AxisAlignedBB(0.0D, 0.0D, 1.0D - PLATE, 1.0D, 1.0D, 1.0D);
            case WEST:
                return new AxisAlignedBB(0.0D, 0.0D, 0.0D, PLATE, 1.0D, 1.0D);
            case EAST:
                return new AxisAlignedBB(1.0D - PLATE, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
            case NORTH:
            default:
                return new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, PLATE);
        }
    }

    /** ★ 碰撞盒必须返回<b>绝对坐标</b>（本项目在防爆门上踩过一次） */
    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess worldIn, BlockPos pos) {
        return box(state.getValue(FACING)).offset(pos);
    }

    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        return box(state.getValue(FACING));
    }

    // ------------------------------------------------------------------ 按下

    @Override
    public boolean onBlockActivated(World worldIn, BlockPos pos, IBlockState state, EntityPlayer playerIn,
                                    EnumHand hand, EnumFacing facing, float hitX, float hitY, float hitZ) {
        if (worldIn.isRemote) {
            return true;
        }
        EntityTrain train = findTrain(worldIn, pos);
        if (train == null) {
            playerIn.sendStatusMessage(new TextComponentString(
                    I18n.translateToLocalFormatted("chat.rsaudio.train.call_no_train",
                            TrainSpec.CALL_TRAIN_RADIUS)), true);
            return true;
        }
        int idx = stationIndexFor(worldIn, pos, train);
        if (idx < 0) {
            playerIn.sendStatusMessage(new TextComponentString(
                    I18n.translateToLocal("chat.rsaudio.train.call_no_station")), true);
            return true;
        }
        if (!train.getCore().requestStation(idx)) {
            // 走到这里只有一个原因：这座站台没有贴到轨道上（内核那边拒绝的原因就只有它）
            playerIn.sendStatusMessage(new TextComponentString(
                    I18n.translateToLocalFormatted("chat.rsaudio.train.call_failed",
                            train.getCore().stationName(idx),
                            I18n.translateToLocal("chat.rsaudio.train.call_off_rail"))), true);
            return true;
        }
        String name = train.getCore().stationName(idx);
        playerIn.sendStatusMessage(new TextComponentString(
                I18n.translateToLocalFormatted("chat.rsaudio.train.call_ok", name)), true);
        // 音效 + 指示灯：给玩家一个"确实按到了"的即时反馈
        worldIn.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK, SoundCategory.BLOCKS, 1.0F, 1.0F);
        setLit(worldIn, pos, state, true);
        worldIn.scheduleBlockUpdate(pos, this, TrainSpec.CALL_LAMP_TICKS, 0);
        return true;
    }

    /** 灯亮着的时候到点熄灭 */
    @Override
    public void updateTick(World worldIn, BlockPos pos, IBlockState state, Random rand) {
        if (state.getValue(LIT)) {
            setLit(worldIn, pos, state, false);
        }
    }

    private static void setLit(World world, BlockPos pos, IBlockState state, boolean lit) {
        if (world == null || state == null || state.getValue(LIT) == lit) {
            return;
        }
        world.setBlockState(pos, state.withProperty(LIT, lit), 3);
    }

    /**
     * 找"这台按钮该叫的车"。
     * <p>
     * 两轮：<b>先找时刻表里真有我这一站的</b>（按距离由近到远），
     * 一个都没有才退回"范围内最近的一台"。第二轮只是为了让按钮能明确报出
     * "这附近没有属于我的站台"，而不是干脆没反应。
     * <p>
     * ★ 只遍历 {@code world.loadedEntityList}：未加载区块里的车不参与，
     * 也不会为了找它去强加载区块（那会在玩家按按钮时卡一下）。
     */
    private static EntityTrain findTrain(World world, BlockPos pos) {
        EntityTrain nearest = null;
        double nearestSq = Double.MAX_VALUE;
        EntityTrain nearestAny = null;
        double nearestAnySq = Double.MAX_VALUE;
        double limit = (double) TrainSpec.CALL_TRAIN_RADIUS * (double) TrainSpec.CALL_TRAIN_RADIUS;
        for (Entity entity : world.loadedEntityList) {
            if (!(entity instanceof EntityTrain) || entity.isDead) {
                continue;
            }
            double d = entity.getDistanceSq(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
            if (d > limit) {
                continue;
            }
            if (d < nearestAnySq) {
                nearestAnySq = d;
                nearestAny = (EntityTrain) entity;
            }
            EntityTrain train = (EntityTrain) entity;
            if (stationIndexFor(world, pos, train) >= 0 && d < nearestSq) {
                nearestSq = d;
                nearest = train;
            }
        }
        return nearest != null ? nearest : nearestAny;
    }

    /**
     * 这个按钮所在的站台，在这台车的时刻表里是第几站。-1 = 不是它的一站。
     * <p>
     * ★ 必须先<b>归一到身份证格</b>再查：一条十几格长的月台只有一个锚点，
     * 按钮钉在月台另一头时，"按距离找最近的锚点"会因为太远而找不到本站。
     * 归一是 {@link BlockTrainStation#identityOf}，和列车扫描站台用的是同一个函数 ——
     * 两边各算一次身份的话，会出现"扫描认为是一座长月台、按钮认为是一堆小站"。
     */
    private static int stationIndexFor(World world, BlockPos pos, EntityTrain train) {
        if (world == null || train == null) {
            return -1;
        }
        java.util.Map<Long, BlockPos> cache = new java.util.HashMap<Long, BlockPos>();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos p = pos.add(dx, dy, dz);
                    if (!world.isBlockLoaded(p) || !BlockTrainStation.isStation(world, p)) {
                        continue;
                    }
                    BlockPos identity = BlockTrainStation.identityOf(world, p, cache);
                    int idx = train.getCore().findStationIndexAt(identity.getX(),
                            identity.getY(), identity.getZ());
                    if (idx >= 0) {
                        return idx;
                    }
                }
            }
        }
        // 兜底：按钮装在月台正上方的墙上等位置，用距离找（半径见 TrainSpec）
        return train.getCore().findStationNear(pos.getX(), pos.getY(), pos.getZ(),
                TrainSpec.CALL_STATION_RADIUS);
    }

    // ------------------------------------------------------------------ 提示

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip, ITooltipFlag flagIn) {
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_call_button.1"));
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_call_button.2"));
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_call_button.3"));
    }
}
