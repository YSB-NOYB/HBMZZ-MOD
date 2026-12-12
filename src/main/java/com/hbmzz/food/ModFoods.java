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
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import java.util.Locale;

/**
 * 枣糕系列七种物品的集中定义。物品本体在 {@link ItemJujubeFood}，
 * 效果在 {@link FoodEffects}，催吐在 {@link VomitHandler}。
 *
 * <p>贴图由作者自行放置：物品模型 JSON 走标准路径
 * {@code assets/hbmzz/models/item/food_<类型>.json}，贴图放
 * {@code assets/hbmzz/textures/items/food_<类型>.png}，尺寸 16×16。</p>
 */
public final class ModFoods {

    public static final Item ITEM_DATE_CAKE = make(ItemJujubeFood.Type.DATE_CAKE);
    public static final Item ITEM_RAD_DATE_CAKE = make(ItemJujubeFood.Type.RAD_DATE_CAKE);
    public static final Item ITEM_RAD_MILK = make(ItemJujubeFood.Type.RAD_MILK);
    public static final Item ITEM_VOMIT = make(ItemJujubeFood.Type.VOMIT);
    public static final Item ITEM_RAD_VOMIT = make(ItemJujubeFood.Type.RAD_VOMIT);
    public static final Item ITEM_VOMIT_BUCKET = make(ItemJujubeFood.Type.VOMIT_BUCKET);
    public static final Item ITEM_RAD_MELTDOWN = make(ItemJujubeFood.Type.RAD_MELTDOWN);

    /** 供 ClientProxy 的模型表按固定顺序取，顺序必须与 metas() 一一对应。 */
    public static final Item[] ALL = {
            ITEM_DATE_CAKE, ITEM_RAD_DATE_CAKE, ITEM_RAD_MILK, ITEM_VOMIT,
            ITEM_RAD_VOMIT, ITEM_VOMIT_BUCKET, ITEM_RAD_MELTDOWN
    };

    /** 模型路径，index 与 {@link #ALL} 对应。 */
    public static final String[] MODEL_PATHS = {
            "food_date_cake", "food_rad_date_cake", "food_rad_milk", "food_vomit",
            "food_rad_vomit", "food_vomit_bucket", "food_rad_meltdown"
    };

    private static Item make(ItemJujubeFood.Type type) {
        return new ItemJujubeFood(type);
    }

    /** 注册到 RegistryEvent.Register&lt;Item&gt;；由 ModContent.registerItems 调用。 */
    public static void registerItems(net.minecraftforge.event.RegistryEvent.Register<Item> event) {
        for (Item item : ALL) {
            event.getRegistry().register(item);
        }
    }

    /**
     * 配方。
     * <ul>
     *   <li>辐射枣糕 = 枣糕 + 铀235燃料块（HBM 装了就有该 ore 名，没装则不合成，不影响启动）</li>
     *   <li>辐射牛奶 = 牛奶桶 + 铀235燃料块</li>
     *   <li>普通枣糕 = 小麦 + 糖 ×2（给个基础来源，否则玩家拿不到枣糕去合成辐射款）</li>
     * </ul>
     * 呕吐物/呕吐物桶/熔毁物都是催吐产物，不开放合成。
     */
    public static void registerRecipes(net.minecraftforge.event.RegistryEvent.Register<IRecipe> event) {
        event.getRegistry().register(new ShapelessOreRecipe(
                new ResourceLocation(HBMZZ.MODID, "food_date_cake"),
                new ItemStack(ITEM_DATE_CAKE),
                Items.WHEAT, "sugar", "sugar"
        ).setRegistryName(HBMZZ.MODID, "food_date_cake"));

        // 铀235的 ore 名在 HBM 各版本有出入，注册三条等价配方兜底。
        String[] uraniumOres = {"ingotUranium235", "fuelUranium235", "ingotUranium"};
        for (int i = 0; i < uraniumOres.length; i++) {
            event.getRegistry().register(new ShapelessOreRecipe(
                    new ResourceLocation(HBMZZ.MODID, "food_rad_date_cake_" + i),
                    new ItemStack(ITEM_RAD_DATE_CAKE),
                    new ItemStack(ITEM_DATE_CAKE), uraniumOres[i]
            ).setRegistryName(HBMZZ.MODID, "food_rad_date_cake_" + i));

            event.getRegistry().register(new ShapelessOreRecipe(
                    new ResourceLocation(HBMZZ.MODID, "food_rad_milk_" + i),
                    new ItemStack(ITEM_RAD_MILK),
                    new ItemStack(Items.MILK_BUCKET), uraniumOres[i]
            ).setRegistryName(HBMZZ.MODID, "food_rad_milk_" + i));
        }
    }

    private ModFoods() {
    }
}
