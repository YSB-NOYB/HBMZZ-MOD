/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 */

package com.hbmzz.food;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.common.util.Constants;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 枣糕系列的"吃下去之后"：药效、进食历史、呕吐物判定、吐血。
 *
 * <p>全部只依赖原版 API（不引用 HBM 本体类），因此不碰贴图、不吃外部依赖。
 * 辐射/恶心这两样原版没有同名效果，用原版药水等价表达：
 * 辐射 = 凋零 + 虚弱 + 缓慢；恶心反胃 = 原版 NAUSEA（confusion）+ HUNGER。
 * 用户若要换成 HBM 真实辐射系统，只需替换 {@link #radiation(EntityPlayer, int)} 一处。</p>
 *
 * <p><b>进食历史</b>存在玩家 NBT 的 {@code hbmzzMeals} 里，只留最近 10 条（字符串 = 物品
 * registry name）。任何食物吃完都会由 {@link FoodEvents#onUseFinish} 记一笔，
 * 所以"10 顿内吃过放射性物品"这种跨食物的判定才成立。呕吐物类型、吐血概率都从这张表读，
 * 换存档/掉线不丢。</p>
 */
public final class FoodEffects {

    private static final String KEY_MEALS = "hbmzzMeals";
    private static final int MEAL_WINDOW = 10;

    private FoodEffects() {
    }

    /** 吃下去：只上药效 + 吐血判定；记账交给 {@link FoodEvents#onUseFinish} 统一做。 */
    public static void onEaten(ItemStack stack, ItemJujubeFood.Type type, EntityPlayer player) {
        switch (type) {
            case DATE_CAKE:
                // 普通枣糕：30 秒回血，10 点饱食度（饱食度在 ItemFood 构造里）
                player.addPotionEffect(new PotionEffect(MobEffects.REGENERATION, 30 * 20, 1));
                break;
            case RAD_DATE_CAKE:
                // 辐射枣糕：20 秒辐射 + 5 秒中毒，5 点饱食度
                radiation(player, 20 * 20);
                player.addPotionEffect(new PotionEffect(MobEffects.POISON, 5 * 20, 0));
                break;
            case RAD_MILK:
                // 辐射牛奶：30 秒辐射，同辐射枣糕 debuff
                radiation(player, 30 * 20);
                break;
            case RAD_VOMIT:
                // 辐射呕吐物：同辐射牛奶 + 恶心反胃，不提供饱食度
                radiation(player, 30 * 20);
                nausea(player, 10 * 20);
                break;
            case VOMIT:
                // 普通呕吐物：恶心反胃，不提供饱食度
                nausea(player, 10 * 20);
                break;
            case RAD_MELTDOWN:
                // 放射性熔毁物：强辐射 + 恶心
                radiation(player, 30 * 20);
                nausea(player, 10 * 20);
                break;
            case VOMIT_BUCKET:
                // 桶装呕吐物：按桶里存的类型重放效果
                NBTTagCompound tag = stack.getTagCompound();
                boolean bucketRad = tag != null && tag.getBoolean("rad");
                if (bucketRad) {
                    radiation(player, 30 * 20);
                }
                nausea(player, 10 * 20);
                break;
            default:
                break;
        }

        // 吐血：吃下辐射类东西有概率吐血（另一种后果）
        if (isRadioactive(stack) && player.world.rand.nextFloat() < 0.25F) {
            coughBlood(player);
        }
    }

    /** 辐射等价效果：凋零（掉血）+ 虚弱 + 缓慢，限时。 */
    private static void radiation(EntityPlayer player, int ticks) {
        player.addPotionEffect(new PotionEffect(MobEffects.WITHER, ticks, 0));
        player.addPotionEffect(new PotionEffect(MobEffects.WEAKNESS, ticks, 0));
        player.addPotionEffect(new PotionEffect(MobEffects.SLOWNESS, ticks, 0));
    }

    /** 恶心反胃：原版 NAUSEA（画面翻滚）+ 饥饿。 */
    private static void nausea(EntityPlayer player, int ticks) {
        player.addPotionEffect(new PotionEffect(MobEffects.NAUSEA, ticks, 0));
        player.addPotionEffect(new PotionEffect(MobEffects.HUNGER, ticks, 0));
    }

    /** 吐血：掉 2 颗心 + 红色粒子 + 聊天提示。 */
    private static void coughBlood(EntityPlayer player) {
        player.attackEntityFrom(net.minecraft.util.DamageSource.GENERIC, 2.0F);
        for (int i = 0; i < 12; i++) {
            player.world.spawnParticle(EnumParticleTypes.REDSTONE,
                    player.posX + (player.world.rand.nextDouble() - 0.5D) * 0.6D,
                    player.posY + 1.2D + player.world.rand.nextDouble() * 0.4D,
                    player.posZ + (player.world.rand.nextDouble() - 0.5D) * 0.6D,
                    0.0D, -0.2D, 0.0D, 1, 0, 0);
        }
        player.sendStatusMessage(new TextComponentString(
                TextFormatting.RED + "你吐血了——辐照伤了内脏。"), false);
    }

    /** 是否属于"带辐射类的物品"——用于呕吐物判定与吐血。 */
    public static boolean isRadioactive(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        String name = stack.getItem().getRegistryName() == null
                ? "" : stack.getItem().getRegistryName().getResourcePath();
        if (containsAny(name, "rad", "meltdown", "uranium", "plutonium", "fuel", "rod",
                "zircon", "rbmk", "pwr")) {
            return true;
        }
        return stack.getItem() instanceof ItemJujubeFood
                && ((ItemJujubeFood) stack.getItem()).type != ItemJujubeFood.Type.DATE_CAKE
                && ((ItemJujubeFood) stack.getItem()).type != ItemJujubeFood.Type.VOMIT;
    }

    private static boolean containsAny(String text, String... keys) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String k : keys) {
            if (lower.contains(k)) {
                return true;
            }
        }
        return false;
    }

    /** 记账：任何食物吃完都记一笔，只留最近 10 顿。 */
    public static void recordMeal(EntityPlayer player, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        NBTTagCompound data = player.getEntityData();
        NBTTagList meals = data.getTagList(KEY_MEALS, Constants.NBT.TAG_STRING);
        String name = stack.getItem().getRegistryName() == null
                ? "unknown" : stack.getItem().getRegistryName().toString();
        meals.appendTag(new NBTTagString(name));
        while (meals.tagCount() > MEAL_WINDOW) {
            meals.removeTag(0);
        }
        data.setTag(KEY_MEALS, meals);
    }

    /** 取最近 10 顿的 registry name。 */
    public static List<String> recentMeals(EntityPlayer player) {
        NBTTagList meals = player.getEntityData().getTagList(KEY_MEALS, Constants.NBT.TAG_STRING);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < meals.tagCount(); i++) {
            out.add(meals.getStringTagAt(i));
        }
        return out;
    }

    /**
     * 催吐判定：10 顿内吃过放射性物品 → 吐放射性熔毁物；否则普通呕吐物。
     * 正常一餐也有概率吐——概率本身在 {@link VomitHandler} 里 roll。
     */
    public static ItemStack decideVomit(EntityPlayer player) {
        for (String name : recentMeals(player)) {
            if (containsAny(name, "rad", "meltdown", "uranium", "plutonium", "fuel", "rod",
                    "zircon", "rbmk", "pwr")) {
                return new ItemStack(ModFoods.ITEM_RAD_MELTDOWN);
            }
        }
        return new ItemStack(ModFoods.ITEM_VOMIT);
    }

    /** 消耗玩家背包里一个水桶（优先主手）。返回是否消耗成功。 */
    public static boolean consumeBucket(EntityPlayer player) {
        ItemStack held = player.getHeldItemMainhand();
        if (!held.isEmpty() && held.getItem() == Items.BUCKET) {
            held.shrink(1);
            return true;
        }
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack s = player.inventory.getStackInSlot(i);
            if (!s.isEmpty() && s.getItem() == Items.BUCKET) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    /** 把催吐产物塞回背包，满了就掉地上。 */
    public static void give(EntityPlayer player, ItemStack stack) {
        if (!player.inventory.addItemStackToInventory(stack)) {
            player.dropItem(stack, false);
        }
    }
}
