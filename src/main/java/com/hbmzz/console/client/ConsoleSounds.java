package com.hbmzz.console.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundEvent;

/**
 * 控制台的音效。
 *
 * <p>★ 默认用<b>原版音效事件</b>（{@code block.lever.click} 之类），
 * 不新增音频资源：这样社区只要出一个资源包，把这些 .ogg 换掉，
 * 整套控制台的手感就变了；不用改模组，也不用发数据包。
 * <p>
 * 控件包（{@code pack.json}）里的 {@code "click"} 字段可以直接写别的
 * 原版事件名，或者写 {@code hbmzz.console.*} 这种自定义事件（需要在代码里注册）。
 */
public final class ConsoleSounds {

    private ConsoleSounds() {
    }

    /**
     * 放一个音效（按事件名）。
     *
     * @param name  音效事件名，例如 {@code block.lever.click}
     * @param pitch 音高（1.0 = 原样）
     * @return 有没有真的放出来
     */
    public static boolean play(String name, float pitch) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.world == null) {
            return false;
        }
        SoundEvent ev = SoundEvent.REGISTRY.getObject(new ResourceLocation(name));
        if (ev == null) {
            // 事件不存在：多半是资源包把名字改了，或者写错了 —— 不刷屏，只记一次
            return false;
        }
        // ★ 这个版本的 SoundHandler 只有 playSound(ISound)，
        //   所以自己造一条定位好的声音记录放出去。
        mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(ev, pitch));
        return true;
    }
}
