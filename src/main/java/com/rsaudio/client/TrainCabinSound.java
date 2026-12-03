package com.rsaudio.client;

import com.rsaudio.entity.EntityTrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSound;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;

/**
 * 车厢里放的、<b>只在车厢里听得见</b>的那一路背景音乐。
 *
 * <h3>★ 为什么不用 {@code PositionedSoundRecord}</h3>
 * 普通的定位音源用"距声源多远"做线性衰减。列车音乐不能这么做：
 * <ul>
 *   <li>车头在动，声源跟着动 —— 每 tick 都要重算位置；</li>
 *   <li>更要命的是它在<b>车厢外</b>也该是安静的，而"离车头 6 节"正好落在衰减区间里，
 *       站在月台上也会听到半截。</li>
 * </ul>
 * 所以这里把衰减类型设成 {@link ISound.AttenuationType#NONE}，
 * 再把音量交给"人在不在车厢里"这一条判据（{@link #getVolume()}）。
 *
 * <h3>★ 音量为什么必须每帧现算</h3>
 * 1.12.2 的 {@code SoundManager.updateAllSounds()} 每 tick 会对每个在播的声音
 * 调一次 {@code getClampedVolume(isound)} → {@code isound.getVolume()}，
 * 然后写回声卡。所以只要 {@link #getVolume()} 是现算的，玩家走出车门的那一刻
 * 声音就会静下来 —— 不需要停掉/重开音源（那会把歌打回开头）。
 * <p>
 * ★ 判据和"能不能上车""终端算不算在车上"用的是同一个
 * {@link EntityTrain#isInsideCabin}，两边各写一套几何的话，
 * 会出现"人明明站在车厢里却听不见"这种只能靠肉眼发现的故障。
 */
public class TrainCabinSound extends PositionedSound {

    private final EntityTrain train;

    public TrainCabinSound(EntityTrain train, ResourceLocation location, boolean repeat) {
        super(location, SoundCategory.RECORDS);
        this.train = train;
        this.repeat = repeat;
        this.repeatDelay = 0;
        this.attenuationType = ISound.AttenuationType.NONE;
        this.volume = 1.0F;
        this.pitch = 1.0F;
    }

    @Override
    public float getVolume() {
        Minecraft mc = Minecraft.getMinecraft();
        if (train == null || train.isDead || mc.player == null) {
            return 0.0F;
        }
        return train.isInsideCabin(mc.player) ? 1.0F : 0.0F;
    }

    /** 车厢音乐的声源就取听者自己：位置衰减已经关掉，坐标只影响声像 */
    @Override
    public float getXPosF() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.player == null ? 0.0F : (float) mc.player.posX;
    }

    @Override
    public float getYPosF() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.player == null ? 0.0F : (float) mc.player.posY;
    }

    @Override
    public float getZPosF() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.player == null ? 0.0F : (float) mc.player.posZ;
    }
}
