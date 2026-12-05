package com.hbmzz.console.core;

/**
 * 面板配色。
 *
 * <p>★ 默认是<b>棕白</b>：底板深棕、面板米白、金属边框、警示黄点缀 ——
 * 核电站控制台的味道。每一项都可以被玩家改，改完存进面板状态里。
 *
 * <p>颜色一律存成 0xRRGGBB 的整数；<b>0 表示"用默认值"</b>，
 * 这样"恢复默认"就是把某几项清零，不用另存一份默认表。
 */
public class ConsoleTheme {

    /** 默认配色编号 */
    public static final int PALETTE_DEFAULT = 0;
    /** 编号 1：夜间（深底 + 冷白 + 蓝灰边框） */
    public static final int PALETTE_NIGHT = 1;
    /** 编号 2：警戒（灰底 + 红黄警示） */
    public static final int PALETTE_ALERT = 2;

    /** 底板（面板背后的那块深色） */
    public int background = 0;
    /** 面板本体 */
    public int face = 0;
    /** 金属边框 */
    public int bezel = 0;
    /** 点缀色（警示黄一类） */
    public int accent = 0;
    /** 危险色 */
    public int danger = 0;
    /** 文字 */
    public int text = 0;
    /** 指示灯：亮 */
    public int lampOn = 0;
    /** 指示灯：灭 */
    public int lampOff = 0;

    /** 用哪套预设 */
    public int palette = PALETTE_DEFAULT;

    public ConsoleTheme() {
    }

    public ConsoleTheme copy() {
        ConsoleTheme t = new ConsoleTheme();
        t.background = background;
        t.face = face;
        t.bezel = bezel;
        t.accent = accent;
        t.danger = danger;
        t.text = text;
        t.lampOn = lampOn;
        t.lampOff = lampOff;
        t.palette = palette;
        return t;
    }

    /** 取实际颜色：没自定义就取预设里的值 */
    public int resolve(int custom, int preset) {
        return custom != 0 ? custom : preset;
    }

    /** 预设 0：棕白（默认） */
    public static void preset(int palette, ConsoleTheme t) {
        switch (palette) {
            case PALETTE_NIGHT:
                t.apply(0x14181C, 0x2A3138, 0x6C7883, 0x4FA3D1, 0xC0392B,
                        0xD6DEE5, 0x7FD1FF, 0x2B3138);
                break;
            case PALETTE_ALERT:
                t.apply(0x3A3A3A, 0xB9B4A6, 0x8A8A8A, 0xE0A32E, 0xC0392B,
                        0x242424, 0xFFB03A, 0x4A4A4A);
                break;
            default:
                t.apply(0x4A3B28, 0xD8CDB8, 0x9A9186, 0xE0A32E, 0xB03A2E,
                        0x2B241C, 0xFFD970, 0x55483A);
                break;
        }
    }

    /** 直接写死八个颜色（0 = 用预设） */
    public void apply(int bg, int face, int bezel, int accent, int danger,
                      int text, int lampOn, int lampOff) {
        this.background = bg;
        this.face = face;
        this.bezel = bezel;
        this.accent = accent;
        this.danger = danger;
        this.text = text;
        this.lampOn = lampOn;
        this.lampOff = lampOff;
    }

    /** 底板实际色 */
    public int background() {
        return resolve(background, presetColor(palette, 0));
    }

    /** 面板实际色 */
    public int face() {
        return resolve(face, presetColor(palette, 1));
    }

    /** 边框实际色 */
    public int bezel() {
        return resolve(bezel, presetColor(palette, 2));
    }

    /**
     * 金属件实际色（表圈、推杆、螺丝……）。
     * <p>
     * ★ 单独给一项：边框是"漆过的金属"，金属件是"裸金属"，
     *   两者混成一种颜色的话，斜板上就分不清哪个是框、哪个是零件。
     */
    public int metal() {
        return resolve(bezel, presetColor(palette, 2));
    }

    /** 点缀实际色 */
    public int accent() {
        return resolve(accent, presetColor(palette, 3));
    }

    /** 危险色 */
    public int danger() {
        return resolve(danger, presetColor(palette, 4));
    }

    /** 文字色 */
    public int text() {
        return resolve(text, presetColor(palette, 5));
    }

    /** 灯亮色 */
    public int lampOn() {
        return resolve(lampOn, presetColor(palette, 6));
    }

    /** 灯灭色 */
    public int lampOff() {
        return resolve(lampOff, presetColor(palette, 7));
    }

    private static int presetColor(int palette, int idx) {
        ConsoleTheme t = new ConsoleTheme();
        preset(palette, t);
        switch (idx) {
            case 0: return t.background;
            case 1: return t.face;
            case 2: return t.bezel;
            case 3: return t.accent;
            case 4: return t.danger;
            case 5: return t.text;
            case 6: return t.lampOn;
            default: return t.lampOff;
        }
    }
}
