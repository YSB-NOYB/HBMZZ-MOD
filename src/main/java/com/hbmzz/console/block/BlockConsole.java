package com.hbmzz.console.block;

import com.hbmzz.console.tile.TileConsole;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.internal.FMLNetworkHandler;

/**
 * 自定义控制台面板：<b>一台能自由排布的操作台</b>。
 *
 * <h3>两种右键</h3>
 * <ul>
 *   <li><b>空手右键</b> → 打开操作界面：看仪表、扳开关、推推杆、拉滑块；</li>
 *   <li><b>潜行右键</b> → 打开编辑界面：拖元件、增删元件、改面板尺寸和配色。</li>
 * </ul>
 *
 * <h3>★ 面板本身不发红石</h3>
 * 面板本体只是"一块有内容的板"。要发信号，玩家自己在旁边摆
 * {@link BlockPanelTorch} 面板火把，告诉它"我跟着哪条通道"。
 * 理由：一块 16×10 的面板若自己就是信号源，贴着机器放就会到处干扰。
 *
 * <h3>★ 整块面板由方块实体渲染器画</h3>
 * 面板是"贴面上的内容"，不是普通方块模型：所以渲染类型是
 * {@code ENTITYBLOCK_ANIMATED}，模型不画，全部交给
 * {@link com.hbmzz.console.client.RenderConsole} 逐帧画。
 */
public class BlockConsole extends BlockContainer {

    /**
     * 斜板朝上还是朝下。
     * <p>
     * ★ 照 CCP：控制台是"一个柜体 + 柜体顶面（或底面）上的一块斜板"。
     *   贴顶面 = 站在地上用的操作台；贴底面 = 吊在天花板上、朝下操作。
     */
    public static final PropertyBool UP = PropertyBool.create("up");

    public BlockConsole() {
        super(Material.IRON);
        // ★ 注册名必须在构造时给：不设就是 null，ForgeRegistry.add 直接抛
        //   "Can't use a null-name for the registry" —— 整个游戏起不来。
        setRegistryName(com.hbmzz.HBMZZ.MODID, "console_panel");
        setUnlocalizedName(com.hbmzz.HBMZZ.MODID + ".console_panel");
        setDefaultState(this.blockState.getBaseState().withProperty(UP, Boolean.TRUE));
        setHardness(2.5F);
        setResistance(12.0F);
        // ★ 不设创造栏 = 物品在创造模式背包里根本不出现（注册了但没地方放）
        setCreativeTab(net.minecraft.creativetab.CreativeTabs.REDSTONE);
    }

    @Override
    protected BlockStateContainer createBlockState() {
        return new BlockStateContainer(this, UP);
    }

    @Override
    public int getMetaFromState(IBlockState state) {
        return state.getValue(UP) ? 0 : 1;
    }

    @Override
    public IBlockState getStateFromMeta(int meta) {
        return getDefaultState().withProperty(UP, Boolean.valueOf((meta & 1) == 0));
    }

    @Override
    public IBlockState getStateForPlacement(World world, BlockPos pos, EnumFacing facing,
                                           float hitX, float hitY, float hitZ, int meta,
                                           EntityLivingBase placer, EnumHand hand) {
        // 点顶面 → 板朝上；点底面 → 板朝下；点侧面 → 跟玩家的朝向（默认朝上）
        boolean up = facing == EnumFacing.UP ? true : (facing == EnumFacing.DOWN ? false : true);
        return getDefaultState().withProperty(UP, Boolean.valueOf(up));
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return new TileConsole();
    }

    /** ★ 整块面板由渲染器画，不用方块模型 */
    @Override
    public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return net.minecraft.util.EnumBlockRenderType.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state,
                                    EntityPlayer player, EnumHand hand, EnumFacing facing,
                                    float hitX, float hitY, float hitZ) {
        ItemStack held = player.getHeldItem(hand);
        // ★ 手持方块时不要吞掉这次点击 —— 否则玩家拿着轨道砖右键面板，砖头放不下去。
        if (!held.isEmpty() && held.getItem() instanceof ItemBlock) {
            return false;
        }
        if (!world.isRemote) {
            boolean editing = player.isSneaking();
            FMLNetworkHandler.openGui(player, com.hbmzz.HBMZZ.instance,
                    editing ? com.hbmzz.console.net.ConsoleGuiHandler.GUI_EDITOR
                            : com.hbmzz.console.net.ConsoleGuiHandler.GUI_OPERATE,
                    world, pos.getX(), pos.getY(), pos.getZ());
        }
        return true;
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        super.breakBlock(world, pos, state);
        world.removeTileEntity(pos);
        com.hbmzz.console.api.ConsoleApi.unregisterPanel(pos);
    }
}
