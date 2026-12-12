/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 */

package com.hbmzz.food;

import com.hbmzz.HBMZZ;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import java.util.Locale;

/**
 * 枣糕系列物品：一个 ItemFood 子类用 {@link Type} 区分七种食物，
 * 效果集中在 {@link FoodEffects}，这里只负责"吃完"这一下把事件转出去。
 *
 * <p>饱食度数值全部写在 {@link Type#hunger}：普通枣糕给 10 点、辐射枣糕 5 点，
 * 呕吐物类不提供饱食度（hunger = 0），仍然可以右键食用来触发副作用。</p>
 */
public class ItemJujubeFood extends ItemFood {

    public enum Type {
        DATE_CAKE(10),        // 普通枣糕：30 秒回血，10 点饱食度
        RAD_DATE_CAKE(5),     // 辐射枣糕：20 秒辐射 + 5 秒中毒，5 点饱食度
        RAD_MILK(5),          // 辐射牛奶：30 秒辐射，同辐射枣糕
        VOMIT(0),             // 普通呕吐物：恶心反胃，不提供饱食度
        RAD_VOMIT(0),         // 辐射呕吐物：同辐射牛奶 + 恶心反胃，不提供饱食度
        VOMIT_BUCKET(5),      // 呕吐物桶：催吐时消耗水桶生成，可饮用
        RAD_MELTDOWN(0);      // 放射性熔毁物：10 顿内吃过放射性物品时吐出

        public final int hunger;

        Type(int hunger) {
            this.hunger = hunger;
        }
    }

    public final Type type;

    public ItemJujubeFood(Type type) {
        super(type.hunger, 0.6F, false);
        this.type = type;
        String name = "food_" + type.name().toLowerCase(Locale.ROOT);
        setRegistryName(HBMZZ.MODID, name);
        setUnlocalizedName(HBMZZ.MODID + "." + name);
        setCreativeTab(CreativeTabs.FOOD);
        setMaxStackSize(type == Type.VOMIT_BUCKET ? 1 : 64);
    }

    @Override
    protected void onFoodEaten(ItemStack stack, World worldIn, EntityPlayer player) {
        super.onFoodEaten(stack, worldIn, player);
        if (!worldIn.isRemote) {
            FoodEffects.onEaten(stack, type, player);
        }
    }
}
