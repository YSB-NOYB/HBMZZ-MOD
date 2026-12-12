package com.rsaudio.client;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.util.List;
import java.util.Locale;

/**
 * 给本模组所有物品的介绍文字末尾统一追加作者署名。
 *
 * <h3>为什么用事件而不是逐个改 lang</h3>
 * 模组物品的介绍文字有三个来源：语言文件里的 {@code *.desc} / {@code tooltip.*} 条目、
 * 以及各个 {@code addInformation()} 里直接 {@code tooltip.add(...)} 的硬编码行（例如
 * {@code BlockHuangPoster.addInformation}）。逐个改语言文件既会漏掉硬编码行，也会漏掉
 * 以后新增的物品。这里挂客户端的 {@link ItemTooltipEvent}，在提示生成完毕、渲染之前
 * 统一往列表末尾追加一行，一处代码覆盖全部物品，且天然对新物品生效。
 *
 * <h3>去重</h3>
 * 事件在同一帧可能对同一 stack 触发多次（例如按住 Shift 刷新提示），追加前先扫一遍，
 * 已经有署名就不重复加；这样也兼容将来某条 lang 里已经自带署名的情况。
 */
public final class LoreSignature {

    /** 统一署名文本 */
    public static final String SIGNATURE = "——Flex金戈 著";

    public LoreSignature() {
    }

    @SubscribeEvent
    public void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        List<String> tip = event.getToolTip();
        if (tip == null) {
            return;
        }
        // 只给本模组（rsaudio / hbmzz）的物品署名，不涉及原版或其它模组的物品
        ResourceLocation id = stack.getItem().getRegistryName();
        if (id == null) {
            return;
        }
        String domain = id.getResourceDomain().toLowerCase(Locale.ROOT);
        if (!"rsaudio".equals(domain) && !"hbmzz".equals(domain)) {
            return;
        }
        for (String line : tip) {
            if (SIGNATURE.equals(line)) {
                return;
            }
        }
        tip.add(SIGNATURE);
    }
}
