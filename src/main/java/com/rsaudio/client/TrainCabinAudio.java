package com.rsaudio.client;

import com.rsaudio.RsAudio;
import com.rsaudio.audio.ReasimParams;
import com.rsaudio.entity.EntityTrain;
import com.rsaudio.netease.NeteaseMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 车厢音乐：一台车一路音源，音量由"听者在不在车厢里"现算。
 *
 * <h3>★ 两条播放路径，和音频播放器一致</h3>
 * <ol>
 *   <li><b>reasim 链路</b>（{@link ReasimSession}）：能放 ogg，也是网易云 mp3 的<b>唯一</b>
 *       出路（原版引擎不认 mp3）。它由服务端下发的 {@code reasim} 开关决定要不要挂 DSP；
 *       "出车厢静音"靠向数据流里灌静音块实现（{@link ReasimSession#setMuted}），
 *       解码位置不前进 —— 玩家回到车厢时歌从原处继续，而不是从头开始。</li>
 *   <li><b>原版引擎</b>（{@link TrainCabinSound}）：重新进世界 / 没装 reasim 时的兜底，
 *       只认 ogg。它的音量每帧现算，所以人在月台上听不见。</li>
 * </ol>
 * <p>
 * ★ 两条路互斥：同一台车只会走其中一条，绝不叠着放两遍。
 *
 * <h3>★ 为什么按实体 id 而不是按坐标</h3>
 * 车会跑，坐标每 tick 都在变；而实体 id 在车的整个生命周期里稳定，
 * 也是服务端唯一用来指认"哪台车"的东西（见 {@code PacketTrainAudio}）。
 */
public final class TrainCabinAudio {

    private static final class Track {
        final int entityId;
        final String name;
        final boolean loop;
        final boolean reasim;
        boolean started;
        ReasimSession session;
        ISound sound;
        /** 上一次告诉 reasim 的声源位置（避免每 tick 都重设一次） */
        float lastX = Float.NaN;
        float lastY;
        float lastZ;

        Track(int entityId, String name, boolean loop, boolean reasim) {
            this.entityId = entityId;
            this.name = name;
            this.loop = loop;
            this.reasim = reasim;
        }
    }

    /**
     * 内置 OST 的静态声音事件（sounds.json 里注册好的）。
     * <p>
     * ★ 为什么要留这一手：曲库是"目录 + 运行时资源包"那套链路（{@link AudioLibrary} +
     *   {@link DynamicSoundPack}），任何一环没就位（资源包没重载、目录空、
     *   reasim/ffmpeg 没下载完）车厢就<b>一点声音都没有</b>。
     *   这三个事件是静态注册的，不依赖上面任何一环 —— 兜底保证车上有背景音乐。
     */
    private static final String DEFAULT_OST = "rsaudio:music.ost_survival";
    private static final String[] OST_FALLBACKS = {
            "rsaudio:music.ost_survival",
            "rsaudio:music.ost_meltdown",
            "rsaudio:music.ost_endless"
    };

    private static final Map<Integer, Track> TRACKS = new HashMap<Integer, Track>();
    /** 同一台车重复下发同一份"播放指令"时不必重开（服务端偶尔会连发两次） */
    private static final Map<Integer, String> LAST_REQUEST = new HashMap<Integer, String>();

    private TrainCabinAudio() {
    }

    /** 服务端说"这台车现在放这首"。空曲名 = 停。 */
    public static void play(int entityId, String soundName, boolean loop, boolean reasim) {
        String name = soundName == null ? "" : soundName.trim();
        if (name.isEmpty()) {
            stop(entityId);
            return;
        }
        String signature = name + "\u0000" + loop + "\u0000" + reasim;
        String last = LAST_REQUEST.get(Integer.valueOf(entityId));
        Track existing = TRACKS.get(Integer.valueOf(entityId));
        if (existing != null && signature.equals(last) && existing.started) {
            // ★ 同一个签名重复下发：保持当前播放位置，不要从头再来
            return;
        }
        stop(entityId);
        LAST_REQUEST.put(Integer.valueOf(entityId), signature);
        Track track = new Track(entityId, name, loop, reasim);
        TRACKS.put(Integer.valueOf(entityId), track);
        // 实体可能还没同步到客户端（刚进视距）。那不叫失败：tick() 会一直等它出现。
        EntityTrain train = findTrain(entityId);
        if (train != null) {
            start(track, train);
        }
    }

    public static void stop(int entityId) {
        Track track = TRACKS.remove(Integer.valueOf(entityId));
        LAST_REQUEST.remove(Integer.valueOf(entityId));
        if (track != null) {
            release(track);
        }
    }

    public static void stopAll() {
        for (Track track : TRACKS.values()) {
            release(track);
        }
        TRACKS.clear();
        LAST_REQUEST.clear();
    }

    /** 每个客户端 tick 调一次 */
    public static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) {
            stopAll();
            return;
        }
        // 视距里还没有任何曲目的车 → 放内置 OST（"车上一點声音都没有"是最刺眼的缺陷）
        for (Entity e : mc.world.loadedEntityList) {
            if (e instanceof EntityTrain) {
                ensureDefaultMusic((EntityTrain) e);
            }
        }
        if (TRACKS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, Track>> it = TRACKS.entrySet().iterator();
        while (it.hasNext()) {
            Track track = it.next().getValue();
            EntityTrain train = findTrain(track.entityId);
            if (train == null) {
                // 车不在视距内 / 被拆了：先把声音收掉。车再出现时曲目名还在服务端那边，
                // 会随实体生成数据一起回来（EntityTrain.writeSpawnData）。
                release(track);
                it.remove();
                continue;
            }
            if (!track.started) {
                start(track, train);
                if (!track.started) {
                    continue;
                }
            }
            boolean inside = mc.player != null && train.isInsideCabin(mc.player);
            if (track.session != null) {
                track.session.setMuted(!inside);
                // ★ 音源位置必须跟着走：ReasimSession 的声源是"有坐标的"，
                //   起步时定在车头，车开出去几格之后，就算人在车厢里，
                //   也会因为"离声源越来越远"而被线性衰减得听不见。
                //   人在车里时直接把声源贴在听者身上（车厢内本来就没有远近之分），
                //   人在车外时贴在车上（反正已经静音了）。
                float sx = (float) (inside ? mc.player.posX : train.posX);
                float sy = (float) (inside ? mc.player.posY : train.posY);
                float sz = (float) (inside ? mc.player.posZ : train.posZ);
                if (Float.isNaN(track.lastX)
                        || Math.abs(sx - track.lastX) > 0.5F
                        || Math.abs(sy - track.lastY) > 0.5F
                        || Math.abs(sz - track.lastZ) > 0.5F) {
                    track.lastX = sx;
                    track.lastY = sy;
                    track.lastZ = sz;
                    track.session.setPosition(sx, sy, sz);
                }
                if (track.session.consumeFinished() || track.session.isStopped()) {
                    track.session = null;
                    LAST_REQUEST.remove(Integer.valueOf(track.entityId));
                    it.remove();
                }
            }
            // 原版引擎那一路不需要这里做什么：音量由 TrainCabinSound.getVolume() 每帧现算
        }
    }

    /** 找一个真的能播的内置 OST 事件 */
    private static ResourceLocation findStaticOst(SoundHandler handler) {
        if (handler == null) {
            return null;
        }
        for (String name : OST_FALLBACKS) {
            ResourceLocation loc = new ResourceLocation(name);
            if (handler.getAccessor(loc) != null) {
                return loc;
            }
        }
        return null;
    }

    /** 车在视距里但还没有任何曲目 → 放内置 OST，保证车上有背景音乐 */
    public static void ensureDefaultMusic(EntityTrain train) {
        Integer key = Integer.valueOf(train.getEntityId());
        if (TRACKS.containsKey(key)) {
            return;
        }
        play(train.getEntityId(), "__builtin_ost__", true, false);
    }

    // ------------------------------------------------------------------ 内部

    private static void start(Track track, EntityTrain train) {
        Minecraft mc = Minecraft.getMinecraft();
        if ("__builtin_ost__".equals(track.name)) {
            SoundHandler handler = mc.getSoundHandler();
            ResourceLocation fallback = findStaticOst(handler);
            if (fallback == null) {
                track.started = true;
                return;
            }
            TrainCabinSound sound = new TrainCabinSound(train, fallback, track.loop);
            handler.playSound(sound);
            track.sound = sound;
            track.started = true;
            return;
        }
        boolean netease = NeteaseMusic.isNetease(track.name);
        if (netease || track.reasim) {
            ReasimParams params = new ReasimParams();
            params.enabled = track.reasim;
            ReasimSession session = ReasimSession.startDetached(train.getPosition(),
                    track.name, track.loop, params);
            if (session != null) {
                track.session = session;
                track.started = true;
                return;
            }
            if (netease) {
                // 原版引擎读不了 mp3，没有 reasim 就真的放不出来 —— 说清楚，别静默
                RsAudio.warn("车厢音乐 %s 是网易云音源，但 reasim 引擎不可用，本首放不出来",
                        track.name);
                track.started = true;
                return;
            }
        }
        SoundHandler handler = mc.getSoundHandler();
        ResourceLocation location = AudioLibrary.soundLocation(track.name);
        if (handler == null || handler.getAccessor(location) == null) {
            // ★ 曲库里没有（目录空 / 动态资源包没生效）：退回内置 OST，
            //   不然车厢就是一台哑车。找不到任何内置 OST 才算真失败。
            ResourceLocation fallback = findStaticOst(handler);
            if (fallback == null) {
                RsAudio.warn("车厢音乐找不到音频 %s —— 确认 config/rsaudio/audio 里有这个 ogg，"
                        + "或在界面里点「重新扫描」", track.name);
                track.started = true;
                return;
            }
            RsAudio.warn("车厢音乐 %s 不在曲库里，改放内置 OST %s", track.name, fallback);
            location = fallback;
        }
        TrainCabinSound sound = new TrainCabinSound(train, location, track.loop);
        handler.playSound(sound);
        track.sound = sound;
        track.started = true;
    }

    private static void release(Track track) {
        if (track.session != null) {
            track.session.stop();
            track.session = null;
        }
        if (track.sound != null) {
            SoundHandler handler = Minecraft.getMinecraft().getSoundHandler();
            if (handler != null) {
                handler.stopSound(track.sound);
            }
            track.sound = null;
        }
        track.started = false;
    }

    private static EntityTrain findTrain(int entityId) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null) {
            return null;
        }
        Entity e = mc.world.getEntityByID(entityId);
        return e instanceof EntityTrain && !e.isDead ? (EntityTrain) e : null;
    }
}
