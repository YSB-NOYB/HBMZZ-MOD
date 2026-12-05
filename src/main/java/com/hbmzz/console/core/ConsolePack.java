package com.hbmzz.console.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 社区自制的<b>控件包 / 音效包</b>。
 *
 * <p>目录（每个包一个文件夹）：
 * <pre>
 *   config/hbmzz/console/packs/&lt;包名&gt;/
 *       pack.json      控件与音效的定义
 *       sounds/*.ogg   音效文件（由模组自己的音频系统播放）
 * </pre>
 *
 * <h3>pack.json</h3>
 * <pre>
 * {
 *   "name": "核电站经典",
 *   "version": 1,
 *   "widgets": {
 *     "toggle": { "model": "mypack:console/toggle", "texture": "mypack:console/toggle",
 *                 "click": "switch", "scale": [1.0, 1.0, 1.0] }
 *   },
 *   "sounds": { "switch": "sounds/switch.ogg" }
 * }
 * </pre>
 *
 * <h3>★ 为什么模型也归数据包管</h3>
 * 3D 模型本体（OBJ + 贴图）走<b>资源包</b>（Forge 的模型加载器认这个），
 * 数据包只负责"哪个控件用哪个模型、哪个音效"这层映射。这样社区可以：
 * <ul>
 *   <li>只想换皮 → 出一个资源包，把 OBJ/PNG 换掉就行；</li>
 *   <li>想换整套控件 → 出一个数据包，指定每个控件的模型和音效；</li>
 *   <li>想加新控件类型 → 用 {@code ConsoleApi.registerType} 注册，
 *       再在包里给它一个模型。</li>
 * </ul>
 */
public class ConsolePack {

    /** 包名 */
    public String name = "";
    /** 版本号 */
    public int version = 1;
    /** 控件类型 → 定义 */
    public Map<String, WidgetDef> widgets = new LinkedHashMap<String, WidgetDef>();
    /** 音效键 → 包内相对路径 */
    public Map<String, String> sounds = new LinkedHashMap<String, String>();

    /** 控件的模型与音效定义 */
    public static class WidgetDef {
        /** 模型位置："命名空间:路径"（资源包里的 OBJ） */
        public String model = "";
        /** 贴图位置："命名空间:路径" */
        public String texture = "";
        /** 音效键（在 sounds 里查） */
        public String click = "";
        /** 模型缩放（默认 1,1,1） */
        public float[] scale = new float[] { 1.0F, 1.0F, 1.0F };
        /** 覆盖哪个内置控件的模型槽位 */
        public String slot = "";
    }

    /** 音效键 → 包内相对路径（含包目录） */
    private final Map<String, String> soundFiles = new LinkedHashMap<String, String>();
    /** 这个包在磁盘上的目录 */
    private File dir;

    public File dir() {
        return dir;
    }

    /** 音效键对应的实际文件（没有返回 null） */
    public File soundFile(String key) {
        String rel = soundFiles.get(key);
        if (rel == null || dir == null) {
            return null;
        }
        return new File(dir, rel);
    }

    // ---------------------------------------------------------------- 加载

    /**
     * 扫描 packs 目录，把所有包装进来。
     * <p>
     * ★ 同名控件<b>后加载的覆盖先加载的</b>（按文件夹名字母序），
     *   这样社区可以互相覆盖；想要"覆盖整个模组"就把文件夹名起成 zzz_xxx。
     */
    public static List<ConsolePack> loadAll(File packsDir) {
        List<ConsolePack> out = new ArrayList<ConsolePack>();
        if (packsDir == null || !packsDir.isDirectory()) {
            return out;
        }
        File[] dirs = packsDir.listFiles();
        if (dirs == null) {
            return out;
        }
        java.util.Arrays.sort(dirs, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareTo(b.getName());
            }
        });
        for (File d : dirs) {
            if (!d.isDirectory()) {
                continue;
            }
            File manifest = new File(d, "pack.json");
            if (!manifest.isFile()) {
                continue;
            }
            try {
                Reader r = new InputStreamReader(new FileInputStream(manifest), "UTF-8");
                JsonElement root = new JsonParser().parse(r);
                r.close();
                if (!root.isJsonObject()) {
                    continue;
                }
                JsonObject o = root.getAsJsonObject();
                ConsolePack pack = new ConsolePack();
                pack.dir = d;
                pack.name = o.has("name") ? o.get("name").getAsString() : d.getName();
                pack.version = o.has("version") ? o.get("version").getAsInt() : 1;
                if (o.has("widgets") && o.get("widgets").isJsonObject()) {
                    JsonObject w = o.get("widgets").getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : w.entrySet()) {
                        WidgetDef def = new Gson().fromJson(e.getValue(), WidgetDef.class);
                        if (def != null) {
                            pack.widgets.put(e.getKey(), def);
                        }
                    }
                }
                if (o.has("sounds") && o.get("sounds").isJsonObject()) {
                    JsonObject s = o.get("sounds").getAsJsonObject();
                    for (Map.Entry<String, JsonElement> e : s.entrySet()) {
                        pack.sounds.put(e.getKey(), e.getValue().getAsString());
                        pack.soundFiles.put(e.getKey(), e.getValue().getAsString());
                    }
                }
                out.add(pack);
            } catch (Throwable t) {
                // ★ 一个坏包不能把整个控制台废掉：跳过它，继续加载别的。
                System.err.println("[控制台] 控件包 " + d.getName() + " 读取失败: " + t);
            }
        }
        return out;
    }
}
