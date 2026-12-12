package com.rsaudio.client;

import com.rsaudio.PosterIndex;
import com.rsaudio.RsAudio;
import com.rsaudio.block.BlockHuangPoster;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 {@link PosterIndex} 扫到的自定义图片加载成可被渲染器绑定的纹理。
 *
 * <h3>为什么用 DynamicTexture</h3>
 * 玩家上传的图片在 config 目录、不在 jar 资源里，没法用普通 {@link ResourceLocation}
 * 指到。这里用 {@link DynamicTexture} 把 BufferedImage 现成一个 GL 纹理并注册进
 * TextureManager，拿到的 ResourceLocation 就能像内置贴图一样 bindTexture。
 *
 * <h3>回退</h3>
 * 没有自定义图片时返回 jar 内置的 poster0..10，保证老行为不变。
 */
public final class PosterTextures {

    /** 页 -> 自定义纹理的 ResourceLocation */
    private static final Map<Integer, ResourceLocation> CUSTOM = new HashMap<Integer, ResourceLocation>();
    /** 已加载的目录签名，用于检测变化 */
    private static String loadedSignature = null;

    private PosterTextures() {
    }

    /**
     * 若目录内容变了就重建纹理。每客户端 tick 调一次，没变化时第一行就返回。
     */
    public static void reloadIfChanged() {
        String sig = PosterIndex.signature();
        if (sig.equals(loadedSignature)) {
            return;
        }
        loadedSignature = sig;
        // 只有目录真的变了才做完整扫描（解码图片读宽高）+ 重建纹理
        PosterIndex.rescan();
        clearTextures();

        List<PosterIndex.Entry> entries = PosterIndex.getEntries();
        for (int i = 0; i < entries.size(); i++) {
            PosterIndex.Entry e = entries.get(i);
            try {
                BufferedImage img = ImageIO.read(e.file);
                if (img == null) {
                    RsAudio.warn("[纪念挂画] 无法解码图片: " + e.file.getName());
                    continue;
                }
                DynamicTexture tex = new DynamicTexture(img);
                ResourceLocation loc = Minecraft.getMinecraft().getTextureManager()
                        .getDynamicTextureLocation("poster_" + i, tex);
                CUSTOM.put(i, loc);
                RsAudio.log("[纪念挂画] 载入第 %d 页: %s (%dx%d)", i, e.name, e.width, e.height);
            } catch (Throwable t) {
                RsAudio.warn("[纪念挂画] 载入图片失败: " + e.file.getName() + " - " + t);
            }
        }
    }

    private static void clearTextures() {
        if (!CUSTOM.isEmpty()) {
            for (ResourceLocation loc : CUSTOM.values()) {
                Minecraft.getMinecraft().getTextureManager().deleteTexture(loc);
            }
            CUSTOM.clear();
        }
    }

    /** 取某页要绑定的纹理：优先自定义，回退内置 */
    public static ResourceLocation get(int page) {
        ResourceLocation loc = CUSTOM.get(page);
        if (loc != null) {
            return loc;
        }
        if (page >= 0 && page < BlockHuangPoster.PAGES) {
            return new ResourceLocation(RsAudio.MODID,
                    "textures/poster/" + BlockHuangPoster.VARIANTS_NAMES[page] + ".png");
        }
        return null;
    }

    /** 取某页宽高比：优先自定义，回退内置 */
    public static float aspect(int page) {
        if (PosterIndex.hasCustom()) {
            List<PosterIndex.Entry> entries = PosterIndex.getEntries();
            if (page >= 0 && page < entries.size()) {
                return entries.get(page).aspect();
            }
        }
        if (page >= 0 && page < BlockHuangPoster.PAGE_ASPECTS.length) {
            return BlockHuangPoster.PAGE_ASPECTS[page];
        }
        return 1.0F;
    }
}
