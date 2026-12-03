package com.rsaudio.item;

import com.rsaudio.RsAudio;
import com.rsaudio.RsAudioTab;
import com.rsaudio.block.BlockTrainRail;
import com.rsaudio.entity.EntityTrain;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;

import java.util.List;

/**
 * 「列车」物品：右键轨道直接放出一列。
 *
 * <h3>★ 为什么要有这个物品</h3>
 * 原来唯一的放车方式是"潜行 + 右键轨道"，这个手势没有任何提示 ——
 * 玩家拿到轨道、铺好环线之后，最常见的下一句就是"列车在哪里"。
 * 轨道方块的 tooltip 里虽然写了，但 tooltip 只有把鼠标停在物品栏上才看得到。
 * 现在创造模式里有一个明明白白的「列车」物品：拿着它点轨道就行。
 * <p>
 * 它和轨道方块走的是<b>同一条</b> {@link BlockTrainRail#spawnTrain} 路径 ——
 * 查重、放置高度、日志、首次重扫全部一致。两条路径各写一份的话，
 * 迟早会出现"物品放出来的车不认站台、潜行右键放出来的认"这种半对半错。
 */
public class ItemTrainPlacer extends Item {

    public ItemTrainPlacer() {
        setRegistryName(RsAudio.MODID, "train_placer");
        setUnlocalizedName(RsAudio.MODID + ".train_placer");
        setCreativeTab(RsAudioTab.INSTANCE);
        setMaxStackSize(1);
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hitX, float hitY, float hitZ) {
        if (world == null || player == null) {
            return EnumActionResult.PASS;
        }
        BlockPos target = findRail(world, pos, facing);
        if (target == null) {
            if (!world.isRemote) {
                player.sendStatusMessage(new TextComponentString(
                        I18n.translateToLocal("chat.rsaudio.train.placer_need_rail")), true);
            }
            return EnumActionResult.FAIL;
        }
        if (world.isRemote) {
            return EnumActionResult.SUCCESS;
        }
        EntityTrain train = BlockTrainRail.spawnTrain(world, target, player.getName());
        if (train == null) {
            player.sendStatusMessage(new TextComponentString(
                    I18n.translateToLocal("chat.rsaudio.train.already_here")), true);
            return EnumActionResult.FAIL;
        }
        player.sendStatusMessage(new TextComponentString(
                I18n.translateToLocal("chat.rsaudio.train.spawned")), true);
        // 只放一列：物品不消耗（这是个"整备工具"，不是消耗品），
        // 但也不再继续传播这次右键。
        return EnumActionResult.SUCCESS;
    }

    /** 点到的这一格、它上面一格、或者朝向偏移一格，哪个是轨道就用哪个 */
    private static BlockPos findRail(World world, BlockPos pos, EnumFacing facing) {
        if (isRail(world, pos)) {
            return pos;
        }
        BlockPos above = pos.up();
        if (isRail(world, above)) {
            return above;
        }
        BlockPos offset = pos.offset(facing == null ? EnumFacing.UP : facing);
        if (isRail(world, offset)) {
            return offset;
        }
        return null;
    }

    private static boolean isRail(World world, BlockPos pos) {
        return world.isBlockLoaded(pos)
                && world.getBlockState(pos).getBlock() instanceof BlockTrainRail;
    }

    @Override
    public void addInformation(ItemStack stack, World worldIn, List<String> tooltip,
                               net.minecraft.client.util.ITooltipFlag flagIn) {
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_placer.1"));
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_placer.2"));
        tooltip.add(I18n.translateToLocal("tooltip.rsaudio.train_placer.3"));
    }
}
