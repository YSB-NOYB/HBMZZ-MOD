package com.rsaudio;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 纪念挂画画面的索引：把 {@code config/rsaudio/poster/} 目录下的图片当作"已上传内容"，
 * 按文件名排序后一张对应一页。页数直接由目录里的图片数量决定，真正实现
 * "页数与实际内容数量逐页一致"。
 *
 * <h3>为什么放 config 而不是 jar</h3>
 * config 目录天然随存档 / 整合包持久化：玩家放进去的图片下次进入还在，满足
 * "上传后持久化保存、重新加载仍能展示"。jar 里的 11 张内置图只作为目录为空时的回退，
 * 这样老存档、没放图的玩家看到的还是原来的画。
 *
 * <h3>双端共用</h3>
 * 服务端（翻页边界）和客户端（渲染）都要知道页数，所以本类只做纯文件扫描，不碰
 * 任何 Minecraft 客户端类；纹理的实际加载在客户端 {@code PosterTextures} 里做。
 */
public class PosterIndex {

    /** 一条画面记录 */
    public static class Entry {
        public final File file;
        public final String name;
        public final int width;
        public final int height;

        Entry(File file, String name, int width, int height) {
            this.file = file;
            this.name = name;
            this.width = width;
            this.height = height;
        }

        /** 宽高比（宽/高），供渲染器判断拼大图会不会把画面拉变形 */
        public float aspect() {
            return height > 0 ? (float) width / (float) height : 1.0F;
        }
    }

    /** jar 内置画面数量（poster0..poster10），目录为空时回退用 */
    public static final int BUILTIN_PAGES = 11;

    private static final List<Entry> ENTRIES = new ArrayList<Entry>();
    private static boolean scanned = false;

    /** 挂画图片目录：config/rsaudio/poster */
    public static File getPosterDir() {
        return new File(Config.getConfigDir(), "poster");
    }

    public static List<Entry> getEntries() {
        if (!scanned) {
            rescan();
        }
        return ENTRIES;
    }

    /** 玩家是否上传了自定义画面 */
    public static boolean hasCustom() {
        return !getEntries().isEmpty();
    }

    /** 当前总页数：有上传就按上传数量，否则回退到内置数量 */
    public static int pageCount() {
        int n = getEntries().size();
        return n > 0 ? n : BUILTIN_PAGES;
    }

    /** 重新扫描目录（供重载调用） */
    public static void rescan() {
        scanned = true;
        ENTRIES.clear();
        File dir = getPosterDir();
        if (!dir.exists() && !dir.mkdirs()) {
            RsAudio.warn("无法创建挂画图片目录: " + dir.getAbsolutePath());
            return;
        }
        writeReadme(dir);
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File file : files) {
            if (file == null || !file.isFile() || !isImage(file.getName())) {
                continue;
            }
            int w = 0, h = 0;
            try {
                BufferedImage img = ImageIO.read(file);
                if (img != null) {
                    w = img.getWidth();
                    h = img.getHeight();
                }
            } catch (IOException e) {
                RsAudio.warn("读取挂画图片失败: " + file.getName() + " - " + e);
            }
            if (w <= 0 || h <= 0) {
                RsAudio.warn("跳过无法识别的挂画图片: " + file.getName());
                continue;
            }
            ENTRIES.add(new Entry(file, stripExt(file.getName()), w, h));
        }
        RsAudio.log("[纪念挂画] 扫描到 %d 张画面，页数=%d", ENTRIES.size(), pageCount());
    }

    private static boolean isImage(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg");
    }

    private static String stripExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /**
     * 目录的轻量签名：只看文件名 + 修改时间，不解码图片。
     * 用于每 tick 廉价判断"有没有新上传/替换图片"，变化了才做完整的 {@link #rescan()}。
     */
    public static String signature() {
        StringBuilder sb = new StringBuilder();
        File dir = getPosterDir();
        File[] files = dir.listFiles();
        if (files != null) {
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File f : files) {
                if (f != null && f.isFile() && isImage(f.getName())) {
                    sb.append(f.getName()).append(':').append(f.lastModified()).append(';');
                }
            }
        }
        return sb.toString();
    }

    private static void writeReadme(File dir) {
        File readme = new File(dir, "把图片放这里.txt");
        if (readme.exists()) {
            return;
        }
        String text = ""
                + "纪念挂画 · 自定义画面\r\n"
                + "======================\r\n\r\n"
                + "把你想要的图片（.png / .jpg）放进本目录即可。\r\n"
                + "  * 一张图片 = 一页，翻页顺序按文件名的字母/数字顺序排列。\r\n"
                + "  * 想控制顺序，就给文件按 01.jpg、02.jpg、03.jpg 这样编号。\r\n"
                + "  * 支持中文文件名、空格。图片尺寸不限，按原始宽高比显示。\r\n"
                + "  * 新加 / 替换图片后，游戏里会在几秒内自动重载；也可用 F3+T 立即重载。\r\n"
                + "  * 本目录为空时，挂画显示模组自带的 11 张内置画面。\r\n"
                + "  * 删除本目录里的图片即可减少页数。\r\n";
        try {
            Files.write(readme.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            RsAudio.warn("写入挂画说明文件失败: " + e);
        }
    }
}
