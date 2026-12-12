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
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.MobEffects;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 服务端：催吐（N 键）与睡觉暴毙。
 *
 * <p><b>催吐流程</b>：客户端按 N → 发包 → 这里登记一个"0.5 秒后"的定时任务
 * （10 tick，世界时间为准，不随帧率漂移）→ 到点施加 10 秒恶心 + 反胃、
 * 清掉辐射 debuff、按最近 10 顿判定吐出什么；背包有水桶就消耗一个换成呕吐物桶，
 * 再把吐出来的东西（普通呕吐物 / 放射性熔毁物）塞回背包。</p>
 *
 * <p><b>睡觉暴毙</b>：参考愚人节辐射床——今天吃的放射性餐数 ≥ {@link #DEATH_MEALS}
 * 时，上床有 {@link #DEATH_CHANCE} 概率直接暴毙；否则正常睡。计数按游戏日清零，
 * 写在 NBT 里，跨重进存档保留。</p>
 */
public class VomitHandler {

    /** 催吐从按键到生效的延迟：0.5 秒 = 10 tick。 */
    private static final int VOMIT_DELAY_TICKS = 10;
    /** 恶心持续：10 秒。 */
    private static final int NAUSEA_TICKS = 10 * 20;
    /** 睡觉暴毙门槛：今天吃下 ≥ 5 顿放射性食物。 */
    private static final int DEATH_MEALS = 5;
    /** 睡觉暴毙概率：25%。 */
    private static final float DEATH_CHANCE = 0.25F;

    private static final String KEY_RAD_TODAY = "hbmzzRadToday";
    private static final String KEY_RAD_DAY = "hbmzzRadDay";

    /** 待催吐的玩家 → 生效的世界 tick。 */
    private static final Map<UUID, Long> PENDING = new HashMap<>();

    /** 客户端按 N 发包后，服务端这里登记定时任务。 */
    public static void requestVomit(EntityPlayerMP player) {
        PENDING.put(player.getUniqueID(), player.world.getTotalWorldTime() + VOMIT_DELAY_TICKS);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.world.isRemote) {
            return;
        }
        EntityPlayer player = event.player;
        Long target = PENDING.get(player.getUniqueID());
        if (target == null || player.world.getTotalWorldTime() < target) {
            return;
        }
        PENDING.remove(player.getUniqueID());
        doVomit(player);
    }

    /** 到点真正执行催吐。 */
    private static void doVomit(EntityPlayer player) {
        // 10 秒恶心 + 反胃（饥饿）
        player.addPotionEffect(new net.minecraft.potion.PotionEffect(MobEffects.NAUSEA, NAUSEA_TICKS, 0));
        player.addPotionEffect(new net.minecraft.potion.PotionEffect(MobEffects.HUNGER, NAUSEA_TICKS, 0));

        // 催吐快速清除辐射效果
        for (Potion p : new Potion[]{MobEffects.WITHER, MobEffects.WEAKNESS, MobEffects.SLOWNESS,
                MobEffects.POISON}) {
            player.removePotionEffect(p);
        }

        // 判定吐出什么：最近 10 顿有放射性 → 熔毁物，否则普通呕吐物
        ItemStack content = FoodEffects.decideVomit(player);
        boolean rad = content.getItem() == ModFoods.ITEM_RAD_MELTDOWN;

        // 有水桶 → 消耗一个，换成呕吐物桶（桶里记住吐出的是不是放射性）
        if (FoodEffects.consumeBucket(player)) {
            ItemStack bucket = new ItemStack(ModFoods.ITEM_VOMIT_BUCKET);
            NBTTagCompound tag = new NBTTagCompound();
            tag.setBoolean("rad", rad);
            bucket.setTagCompound(tag);
            FoodEffects.give(player, bucket);
            player.sendStatusMessage(new TextComponentString(
                    TextFormatting.AQUA + "你用一个水桶接住了呕吐物。"), false);
        }

        FoodEffects.give(player, content);
        player.sendStatusMessage(new TextComponentString(
                TextFormatting.GOLD + (rad ? "你吐出了放射性熔毁物。" : "你吐出了呕吐物。")), false);
    }

    /** 任何食物吃完都记账；顺带把放射性餐数按游戏日累计。 */
    @SubscribeEvent
    public void onFoodEaten(net.minecraftforge.event.entity.living.LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof EntityPlayer)) {
            return;
        }
        EntityPlayer player = (EntityPlayer) event.getEntity();
        if (player.world.isRemote) {
            return;
        }
        ItemStack stack = event.getItem();
        FoodEffects.recordMeal(player, stack);
        if (FoodEffects.isRadioactive(stack)) {
            bumpRadToday(player);
        }
    }

    /** 今天吃的放射性餐 +1，跨游戏日清零。 */
    private static void bumpRadToday(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        long day = player.world.getTotalWorldTime() / 24000L;
        if (data.getLong(KEY_RAD_DAY) != day) {
            data.setLong(KEY_RAD_DAY, day);
            data.setInteger(KEY_RAD_TODAY, 0);
        }
        data.setInteger(KEY_RAD_TODAY, data.getInteger(KEY_RAD_TODAY) + 1);
    }

    private static int radToday(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        long day = player.world.getTotalWorldTime() / 24000L;
        if (data.getLong(KEY_RAD_DAY) != day) {
            return 0;
        }
        return data.getInteger(KEY_RAD_TODAY);
    }

    /** 睡觉：吃了一天辐射物后，有概率暴毙（愚人节辐射床式）。 */
    @SubscribeEvent
    public void onSleep(PlayerSleepInBedEvent event) {
        EntityPlayer player = event.getEntityPlayer();
        if (player.world.isRemote) {
            return;
        }
        if (radToday(player) >= DEATH_MEALS && player.world.rand.nextFloat() < DEATH_CHANCE) {
            player.world.newExplosion(player, player.posX, player.posY, player.posZ,
                    0.0F, false, false);
            player.attackEntityFrom(net.minecraft.util.DamageSource.OUT_OF_WORLD, 1000.0F);
            player.sendStatusMessage(new TextComponentString(
                    TextFormatting.DARK_RED + "你在睡梦中暴毙了——一天的辐照终于发作了。"), false);
        }
    }

    /** 退出世界时清掉待催吐表，避免换存档后旧玩家 id 残留。 */
    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.player.getUniqueID());
    }
}
