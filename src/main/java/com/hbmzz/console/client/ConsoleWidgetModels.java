package com.hbmzz.console.client;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.hbmzz.cecp.compat.IModelCustom;
import com.hbmzz.cecp.compat.ObjModel;
import com.hbmzz.console.core.ConsolePack;
import com.hbmzz.console.core.ConsoleSpec;
import com.rsaudio.RsAudio;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/**
 * 控件的<b>3D 模型</b>与音效定义 —— 照 CCP 的路子：模型是 OBJ（带部件名），
 * 贴图是 PNG，部件按名字单独渲染（底座 / 可动件 / 亮灯 / 灭灯）。
 *
 * <h3>★ 谁决定一个控件长什么样</h3>
 * <ol>
 *   <li>内置默认：{@code assets/hbmzz/models/console} 目录下的 OBJ + 同名贴图；</li>
 *   <li><b>控件包</b>（{@code config/rsaudio/console/packs} 里的 pack.json）可以改
 *       任意控件的模型 / 贴图 / 音效；</li>
 *   <li>资源包可以直接换掉内置 OBJ 与贴图（社区最常见的做法）。</li>
 * </ol>
 * 优先级：控件包 &gt; 资源包 &gt; 内置默认。
 *
 * <h3>★ 部件约定</h3>
 * <ul>
 *   <li>{@code base}：底座，永远画；</li>
 *   <li>{@code needle} / {@code lever} / {@code rod} / {@code knob}：可动件，按值变换；</li>
 *   <li>{@code lamp_on} / {@code lamp_off}：灯，亮时画前者并打高光。</li>
 * </ul>
 */
public final class ConsoleWidgetModels {

    /** 一个控件类型的渲染定义 */
    public static class Def {
        /** 模型（null = 没有模型，用几何兜底） */
        public IModelCustom model;
        /** 贴图 */
        public ResourceLocation texture;
        /** 可动件名 */
        public String movable = "";
        /** 亮灯件 / 灭灯件 */
        public String lampOn = "";
        public String lampOff = "";
        /** 点击音效（SoundEvent 的注册名） */
        public String click = "";
        /** 额外的缩放 */
        public float[] scale = new float[] { 1.0F, 1.0F, 1.0F };
    }

    private static final Map<String, Def> DEFS = new LinkedHashMap<String, Def>();
    private static final Map<String, Def> OVERRIDES = new HashMap<String, Def>();
    private static boolean loaded;

    private ConsoleWidgetModels() {
    }

    /** 内置默认（第一次用时填进去） */
    private static void builtin(String type, String obj, String tex, String movable,
                               String lampOn, String lampOff, String click) {
        Def d = new Def();
        d.model = null;   // 懒加载
        d.texture = new ResourceLocation("hbmzz", "textures/models/console/" + tex + ".png");
        d.movable = movable;
        d.lampOn = lampOn;
        d.lampOff = lampOff;
        d.click = click;
        d.scale = new float[] { 1.0F, 1.0F, 1.0F };
        DEFS.put(type, d);
        BUILTIN_OBJ.put(type, "models/console/" + obj + ".obj");
    }

    private static final Map<String, String> BUILTIN_OBJ = new LinkedHashMap<String, String>();

    /** 初始化内置定义 */
    public static void init() {
        if (!DEFS.isEmpty()) {
            return;
        }
        // ★ 默认音效用<b>原版事件名</b>：社区出一个资源包把 .ogg 换掉就能换手感，
        //   不用改模组、不用发数据包。
        builtin(ConsoleSpec.TYPE_GAUGE, "gauge", "gauge", "needle", "", "", "");
        builtin(ConsoleSpec.TYPE_TOGGLE, "toggle", "toggle", "lever", "lamp_on", "lamp_off",
                "block.lever.click");
        builtin(ConsoleSpec.TYPE_PUSHROD, "pushrod", "pushrod", "rod", "", "",
                "block.wooden_button.click_on");
        builtin(ConsoleSpec.TYPE_SLIDER, "slider", "slider", "knob", "", "",
                "block.stone_button.click_on");
        builtin(ConsoleSpec.TYPE_LABEL, "label", "gauge", "", "", "", "");
        loaded = true;
    }

    /** 取某个类型的定义（没有返回 null） */
    public static Def get(String type) {
        init();
        Def o = OVERRIDES.get(type);
        if (o != null) {
            return o;
        }
        Def d = DEFS.get(type);
        if (d == null) {
            return null;
        }
        // 懒加载模型
        if (d.model == null) {
            String obj = BUILTIN_OBJ.get(type);
            if (obj != null) {
                try {
                    d.model = new ObjModel(new ResourceLocation("hbmzz", obj));
                } catch (Throwable t) {
                    RsAudio.warn("[控制台] 控件模型 %s 加载失败，改用几何绘制: %s", type, t);
                    d.model = null;
                }
            }
        }
        return d;
    }

    /** 这个类型有没有 3D 模型 */
    public static boolean hasModel(String type) {
        Def d = get(type);
        return d != null && d.model != null;
    }

    /**
     * 重新扫描控件包并重建覆盖表。
     *
     * @param packsDir {@code config/hbmzz/console/packs}
     */
    public static void reload(File packsDir) {
        init();
        OVERRIDES.clear();
        List<ConsolePack> packs = ConsolePack.loadAll(packsDir);
        for (ConsolePack p : packs) {
            for (Map.Entry<String, ConsolePack.WidgetDef> e : p.widgets.entrySet()) {
                Def d = new Def();
                ConsolePack.WidgetDef w = e.getValue();
                d.movable = builtinMovable(e.getKey());
                d.lampOn = "lamp_on";
                d.lampOff = "lamp_off";
                d.click = "block.lever.click";
                if (w.texture != null && !w.texture.isEmpty()) {
                    d.texture = new ResourceLocation(w.texture);
                }
                if (w.scale != null && w.scale.length == 3) {
                    d.scale = w.scale;
                }
                if (w.click != null && !w.click.isEmpty()) {
                    d.click = w.click;
                }
                if (w.model != null && !w.model.isEmpty()) {
                    try {
                        d.model = new ObjModel(new ResourceLocation(w.model));
                    } catch (Throwable t) {
                        RsAudio.warn("[控制台] 控件包 %s 的模型 %s 加载失败: %s",
                                p.name, w.model, t);
                        d.model = null;
                    }
                }
                OVERRIDES.put(e.getKey(), d);
            }
        }
        loaded = true;
    }

    /** 内置的可动件名（控件包没指定时按类型猜） */
    private static String builtinMovable(String type) {
        if (ConsoleSpec.TYPE_GAUGE.equals(type)) {
            return "needle";
        }
        if (ConsoleSpec.TYPE_TOGGLE.equals(type)) {
            return "lever";
        }
        if (ConsoleSpec.TYPE_PUSHROD.equals(type)) {
            return "rod";
        }
        if (ConsoleSpec.TYPE_SLIDER.equals(type)) {
            return "knob";
        }
        return "";
    }

    /** 已加载的包（给界面显示用） */
    public static int packCount() {
        return OVERRIDES.size();
    }

    public static boolean isLoaded() {
        return loaded;
    }
}
