package com.hbmzz.console.core;

import java.util.ArrayList;
import java.util.List;

/**
 * 面板的<b>几何</b>：把面板状态变成一堆三角形。
 *
 * <p>★ 这一层是纯 Java（不碰 Minecraft），理由有两条：
 * <ol>
 *   <li>渲染代码不再和客户端耦合，改几何不用开游戏就能验；</li>
 *   <li>可以离线渲染成 PNG 直接看效果（见 {@code tools/tests/PanelPreview.java}）。</li>
 * </ol>
 *
 * <p>几何与 CCP 同一套：斜板在方块面上占一个矩形（a/b/c/d 裁过），
 * 高度随深度线性变化 {@code h(z) = (H − 0.5·tanα) + tanα·z}。
 */
public class PanelMesh {

    /** 三角形/四边形的收集口（渲染器和离线预览器各实现一份） */
    public interface Sink {
        /** 一个四边形（四个角 + 颜色） */
        void quad(double x0, double y0, double z0,
                  double x1, double y1, double z1,
                  double x2, double y2, double z2,
                  double x3, double y3, double z3, int color);
    }

    /** 斜板的局部坐标系 */
    public static final class Frame {
        /** u=0、v=0 处的板面点（世界坐标） */
        public double ox;
        public double oy;
        public double oz;
        /** u 方向长度（方块 x） */
        public double spanX = 1.0D;
        /** v 方向长度（方块 z） */
        public double spanZ = 1.0D;
        /** v 从 0 到 1 时板面高度的落差 */
        public double slope;
        /** 法线的 y / z 分量（法线 x 分量恒为 0） */
        public double ny = 1.0D;
        public double nz;

        public double px(double u, double v, double h) {
            return ox + u * spanX;
        }

        public double py(double u, double v, double h) {
            return oy + slope * v + ny * h;
        }

        public double pz(double u, double v, double h) {
            return oz + v * spanZ + nz * h;
        }
    }

    private PanelMesh() {
    }

    /** 建整块面板的网格（有 3D 模型的控件由客户端另外画，这里不画几何件） */
    public static void build(ConsolePanelState s, ConsoleTheme theme, Sink sink) {
        build(s, theme, sink, null);
    }

    /**
     * @param skipTypes 这些类型的控件<b>不</b>画几何件（它们有 3D 模型）
     */
    public static void build(ConsolePanelState s, ConsoleTheme theme, Sink sink,
                             java.util.Set<String> skipTypes) {
        // ---- 柜体
        // ★ 柜体的高度 = 斜板的<b>低沿</b>：板子正好架在柜顶，不会被柜体吞掉。
        //   （第一版柜体是写死的 0.82，斜板整个埋在里面 —— 离线预览里只看得见
        //     一个方盒子，"板子不见了"就是这么来的。）
        double plateLow = s.heightAt(0.0F);
        double cabinetTop = Math.max(0.06D, Math.min(1.0D, plateLow));
        box(sink, 0.0D, 0.0D, 0.0D, 1.0D, cabinetTop, 1.0D, theme.background());
        int vents = Math.max(1, (int) Math.round(cabinetTop / 0.22D));
        for (int i = 0; i < vents; i++) {
            double y0 = 0.08D + i * 0.16D;
            if (y0 + 0.05D > cabinetTop - 0.02D) {
                break;
            }
            double x0 = 0.08D;
            sink.quad(x0, y0, 0.001D, x0 + 0.06D, y0 + 0.05D, 0.001D,
                    x0 + 0.06D, y0 + 0.05D, 0.001D, x0, y0, 0.001D, theme.bezel());
            sink.quad(1.0D - x0, y0, 0.001D, 1.0D - x0 - 0.06D, y0 + 0.05D, 0.001D,
                    1.0D - x0 - 0.06D, y0 + 0.05D, 0.001D, 1.0D - x0, y0, 0.001D, theme.bezel());
        }

        // ---- 斜板坐标系
        // ★ 朝向：操作者站在面板的<b>南侧</b>（+z），面朝 -z 看。
        //   所以：低沿在 +z（近人）、高沿在 -z（远端），斜板才朝人倾斜；
        //   布局的 x=0（界面左边）要落在操作者的左边，也就是世界的 +x 侧 ——
        //   否则整块面板从正面看是<b>左右镜像</b>的（"倒着来的"）。
        //   两处都搞反过一轮，这里把映射写死成"人看得顺"的方向。
        Frame f = frameOf(s);

        // 板面本体
        plateQuad(sink, f, 0.0D, 0.0D, 1.0D, 1.0D, 0.0D, theme.face());
        // 金属边框（四条压条）
        plateQuad(sink, f, -0.05D, -0.05D, 1.05D, 0.0D, 0.008D, theme.bezel());
        plateQuad(sink, f, -0.05D, 1.0D, 1.05D, 1.05D, 0.008D, theme.bezel());
        plateQuad(sink, f, -0.05D, 0.0D, 0.0D, 1.0D, 0.008D, theme.bezel());
        plateQuad(sink, f, 1.0D, 0.0D, 1.05D, 1.0D, 0.008D, theme.bezel());
        // 近人那侧的警示条（黄黑相间）
        int stripes = 6;
        for (int i = 0; i < stripes; i++) {
            double u0 = (double) i / stripes;
            double u1 = (double) (i + 1) / stripes;
            plateQuad(sink, f, u0, -0.05D, u1, 0.0D, 0.010D,
                    (i % 2 == 0) ? theme.accent() : theme.danger());
        }
        // 四角螺丝
        for (int i = 0; i < 4; i++) {
            double u = (i == 0 || i == 3) ? 0.022D : 0.978D;
            double v = (i < 2) ? 0.022D : 0.978D;
            plateBox(sink, f, u - 0.012D, v - 0.012D, u + 0.012D, v + 0.012D, 0.008D, 0.020D, theme.metal());
        }

        // ---- 控件
        int cw = s.getWidth();
        int chh = s.getHeight();
        for (ConsoleWidgetState st : s.widgets()) {
            if (skipTypes != null && skipTypes.contains(st.type)) {
                continue;   // 有 3D 模型，客户端自己画
            }
            // ★ 界面里 y 向下增大，世界里 v 往远端增大 —— 两者相反，取反。
            //   不取反的话，界面第一行会跑到面板的最远端（远得看不清），
            //   而且从正面看整个布局是上下颠倒的。
            double u0 = (double) st.x / cw;
            double u1 = (double) (st.x + st.w) / cw;
            double v0 = 1.0D - (double) (st.y + st.h) / chh;
            double v1 = 1.0D - (double) st.y / chh;
            double padU = 0.10D / Math.max(1, cw);
            double padV = 0.10D / Math.max(1, chh);
            drawWidget(sink, f, st, u0 + padU, v0 + padV, u1 - padU, v1 - padV, theme);
        }
    }

    /**
     * 斜板的局部坐标系（客户端画 3D 模型时也要用）。
     * <p>
     * ★ 朝向写死成"人看得顺"：操作者在南侧（+z），
     *   低沿在近人这侧、高沿在远端，u 增大 = 世界 x 减小。
     */
    public static Frame frameOf(ConsolePanelState s) {
        float[] r = s.rect();
        Frame f = new Frame();
        f.ox = r[2];                       // u=0 在 +x 侧（操作者的左边）
        f.spanX = r[0] - r[2];             // u 增大 = 世界 x 减小
        f.oz = r[3];                       // v=0 在 +z 侧（近人的低沿）
        f.spanZ = r[1] - r[3];             // v 增大 = 世界 z 减小（往远端走）
        f.oy = s.heightAt(0.0F);           // 低沿（近人）
        f.slope = s.heightAt(1.0F) - s.heightAt(0.0F);   // 往远端升高
        double len = Math.sqrt(f.spanZ * f.spanZ + f.slope * f.slope);
        f.ny = len > 1.0e-6D ? -f.spanZ / len : 1.0D;
        f.nz = len > 1.0e-6D ? f.slope / len : 0.0D;
        return f;
    }

    // ---------------------------------------------------------------- 控件

    private static void drawWidget(Sink sink, Frame f, ConsoleWidgetState st,
                                   double u0, double v0, double u1, double v1, ConsoleTheme theme) {
        String type = st.type;
        if (ConsoleSpec.TYPE_GAUGE.equals(type)) {
            drawGauge(sink, f, st, u0, v0, u1, v1, theme);
        } else if (ConsoleSpec.TYPE_TOGGLE.equals(type)) {
            drawToggle(sink, f, st, u0, v0, u1, v1, theme);
        } else if (ConsoleSpec.TYPE_PUSHROD.equals(type)) {
            drawPushrod(sink, f, st, u0, v0, u1, v1, theme);
        } else if (ConsoleSpec.TYPE_SLIDER.equals(type)) {
            drawSlider(sink, f, st, u0, v0, u1, v1, theme);
        } else {
            plateBox(sink, f, u0, v0, u1, v1, 0.002D, 0.010D, theme.bezel());
        }
    }

    /**
     * 每个控件底下的一块<b>凹槽</b>（比面板暗一点）+ 一圈细金属框。
     * <p>
     * ★ 没有这层的话，控件像是浮在面板上的贴纸；有了它才像嵌在操作台里。
     */
    private static void widgetBase(Sink sink, Frame f, double u0, double v0, double u1, double v1,
                                   ConsoleTheme theme) {
        plateQuad(sink, f, u0, v0, u1, v1, 0.002D, shade(theme.face(), 0.86F));
        double tu = (u1 - u0) * 0.035D;
        double tv = (v1 - v0) * 0.055D;
        plateQuad(sink, f, u0, v0, u1, v0 + tv, 0.004D, theme.metal());
        plateQuad(sink, f, u0, v1 - tv, u1, v1, 0.004D, theme.metal());
        plateQuad(sink, f, u0, v0, u0 + tu, v1, 0.004D, theme.metal());
        plateQuad(sink, f, u1 - tu, v0, u1, v1, 0.004D, theme.metal());
    }

    private static void drawGauge(Sink sink, Frame f, ConsoleWidgetState st,
                                  double u0, double v0, double u1, double v1, ConsoleTheme theme) {
        double uc = (u0 + u1) * 0.5D;
        double vc = (v0 + v1) * 0.5D;
        double ru = (u1 - u0) * 0.5D;
        double rv = (v1 - v0) * 0.5D;
        widgetBase(sink, f, u0, v0, u1, v1, theme);
        if (st.gaugeMode == ConsoleSpec.GAUGE_DIGITAL) {
            // 数字式：深色屏 + 七段数码管；读数进红区时边框变红
            boolean hot = st.value >= 13;
            plateQuad(sink, f, uc - ru * 0.80D, vc - rv * 0.52D, uc + ru * 0.80D, vc + rv * 0.52D,
                    0.005D, shade(theme.lampOff(), 0.55F));
            plateRing(sink, f, uc, vc, ru * 0.86D, rv * 0.60D, hot ? theme.danger() : theme.metal());
            sevenSegment(sink, f, st.value, uc, vc, ru * 1.12D, rv * 0.36D,
                    hot ? theme.danger() : theme.lampOn());
            return;
        }
        // 指针式：表盘 + 红区 + 刻度 + 指针（带配重尾）
        plateQuad(sink, f, uc - ru * 0.92D, vc - rv * 0.92D, uc + ru * 0.92D, vc + rv * 0.92D,
                0.004D, theme.face());
        // 红区：满量程那一段（右上 45°）
        plateQuad(sink, f, uc + ru * 0.30D, vc - rv * 0.94D, uc + ru * 0.94D, vc - rv * 0.55D,
                0.006D, theme.danger());
        plateRing(sink, f, uc, vc, ru * 0.97D, rv * 0.97D, theme.metal());
        for (int i = 0; i <= 8; i++) {
            double a = Math.toRadians(-225.0D + i * 33.75D);
            double du = Math.cos(a);
            double dv = Math.sin(a);
            boolean major = (i % 2 == 0);
            double r0 = major ? 0.66D : 0.78D;
            double r1 = 0.90D;
            plateQuad(sink, f, uc + du * ru * r0 - 0.006D, vc + dv * rv * r0 - 0.006D,
                    uc + du * ru * r1 + 0.006D, vc + dv * rv * r1 + 0.006D, 0.006D, theme.text());
        }
        double ang = Math.toRadians(-225.0D + (st.value / (double) ConsoleSpec.VALUE_MAX) * 270.0D);
        double du = Math.cos(ang);
        double dv = Math.sin(ang);
        double nu = -dv;
        double nv = du;
        // 配重尾（往反方向伸一小截，指针才像根针）
        plateQuad(sink, f, uc - du * ru * 0.22D - nu * 0.010D, vc - dv * rv * 0.22D - nv * 0.010D,
                uc - du * ru * 0.22D + nu * 0.010D, vc - dv * rv * 0.22D + nv * 0.010D,
                0.008D, theme.text());
        plateTriangle(sink, f, uc + du * ru * 0.86D, vc + dv * rv * 0.86D,
                uc + nu * 0.016D, vc + nv * 0.016D,
                uc - nu * 0.016D, vc - nv * 0.016D, 0.010D, theme.accent());
        plateBox(sink, f, uc - 0.014D, vc - 0.014D, uc + 0.014D, vc + 0.014D, 0.006D, 0.026D, theme.text());
    }

    private static void drawToggle(Sink sink, Frame f, ConsoleWidgetState st,
                                   double u0, double v0, double u1, double v1, ConsoleTheme theme) {
        boolean on = st.value > 0;
        double uc = (u0 + u1) * 0.5D;
        double vc = (v0 + v1) * 0.5D;
        double ru = (u1 - u0) * 0.5D;
        double rv = (v1 - v0) * 0.5D;
        widgetBase(sink, f, u0, v0, u1, v1, theme);
        plateBox(sink, f, uc - ru * 0.58D, vc - rv * 0.58D, uc + ru * 0.58D, vc + rv * 0.58D,
                0.003D, 0.016D, theme.metal());
        double dir = on ? -1.0D : 1.0D;
        double top = vc + dir * rv * 0.45D;
        double w = ru * 0.13D;
        plateQuad(sink, f, uc - w, top - rv * 0.07D, uc + w, top + rv * 0.07D,
                0.014D, on ? theme.accent() : theme.text());
        plateBox(sink, f, uc + ru * 0.66D, vc - rv * 0.18D, uc + ru * 0.92D, vc + rv * 0.18D,
                0.014D, 0.026D, on ? theme.lampOn() : theme.lampOff());
    }

    private static void drawPushrod(Sink sink, Frame f, ConsoleWidgetState st,
                                     double u0, double v0, double u1, double v1, ConsoleTheme theme) {
        double uc = (u0 + u1) * 0.5D;
        double ru = (u1 - u0) * 0.5D;
        double rv = (v1 - v0) * 0.5D;
        double frac = st.value / (double) ConsoleSpec.VALUE_MAX;
        widgetBase(sink, f, u0, v0, u1, v1, theme);
        double slotV0 = v0 + rv * 0.12D;
        double slotV1 = v1 - rv * 0.12D;
        plateQuad(sink, f, uc - ru * 0.20D, slotV0, uc + ru * 0.20D, slotV1,
                0.003D, shade(theme.lampOff(), 0.5F));
        double rodBase = slotV1;
        double rodTip = rodBase - (rodBase - slotV0) * frac;
        plateBox(sink, f, uc - ru * 0.10D, Math.min(rodBase, rodTip), uc + ru * 0.10D,
                Math.max(rodBase, rodTip), 0.004D, 0.034D, theme.metal());
        plateBox(sink, f, uc - ru * 0.32D, rodTip - rv * 0.11D, uc + ru * 0.32D, rodTip + rv * 0.11D,
                0.004D, 0.052D, st.value > 0 ? theme.accent() : theme.text());
    }

    private static void drawSlider(Sink sink, Frame f, ConsoleWidgetState st,
                                   double u0, double v0, double u1, double v1, ConsoleTheme theme) {
        double uc = (u0 + u1) * 0.5D;
        double vc = (v0 + v1) * 0.5D;
        double ru = (u1 - u0) * 0.5D;
        double rv = (v1 - v0) * 0.5D;
        widgetBase(sink, f, u0, v0, u1, v1, theme);
        double trackL = u0 + ru * 0.28D;
        double trackR = u1 - ru * 0.28D;
        plateQuad(sink, f, trackL, vc - rv * 0.18D, trackR, vc + rv * 0.18D,
                0.003D, shade(theme.lampOff(), 0.5F));
        double frac = st.value / (double) ConsoleSpec.VALUE_MAX;
        double kx = trackL + (trackR - trackL) * frac;
        plateBox(sink, f, kx - ru * 0.13D, vc - rv * 0.36D, kx + ru * 0.13D, vc + rv * 0.36D,
                0.003D, 0.044D, st.value > 0 ? theme.accent() : theme.text());
    }

    // ---------------------------------------------------------------- 几何

    /** 板面上的一块矩形（离板面 h） */
    public static void plateQuad(Sink sink, Frame f, double u0, double v0, double u1, double v1,
                                 double h, int color) {
        sink.quad(f.px(u0, v0, h), f.py(u0, v0, h), f.pz(u0, v0, h),
                f.px(u1, v0, h), f.py(u1, v0, h), f.pz(u1, v0, h),
                f.px(u1, v1, h), f.py(u1, v1, h), f.pz(u1, v1, h),
                f.px(u0, v1, h), f.py(u0, v1, h), f.pz(u0, v1, h), color);
    }

    /** 板面上的一个方块（底 h0、顶 h1） */
    public static void plateBox(Sink sink, Frame f, double u0, double v0, double u1, double v1,
                                double h0, double h1, int color) {
        plateQuad(sink, f, u0, v0, u1, v1, h1, color);
        sideQuad(sink, f, u0, v0, u1, v0, h0, h1, color);
        sideQuad(sink, f, u1, v0, u1, v1, h0, h1, color);
        sideQuad(sink, f, u0, v1, u1, v1, h0, h1, color);
        sideQuad(sink, f, u0, v0, u0, v1, h0, h1, color);
    }

    /** 一条边（从板面抬到 h1） */
    public static void sideQuad(Sink sink, Frame f, double u0, double v0, double u1, double v1,
                                double h0, double h1, int color) {
        sink.quad(f.px(u0, v0, h0), f.py(u0, v0, h0), f.pz(u0, v0, h0),
                f.px(u1, v1, h0), f.py(u1, v1, h0), f.pz(u1, v1, h0),
                f.px(u1, v1, h1), f.py(u1, v1, h1), f.pz(u1, v1, h1),
                f.px(u0, v0, h1), f.py(u0, v0, h1), f.pz(u0, v0, h1), color);
    }

    /** 板面上的空心框（表圈） */
    public static void plateRing(Sink sink, Frame f, double uc, double vc, double ru, double rv, int color) {
        double tu = ru * 0.10D;
        double tv = rv * 0.10D;
        plateQuad(sink, f, uc - ru, vc - rv, uc + ru, vc - rv + tv, 0.006D, color);
        plateQuad(sink, f, uc - ru, vc + rv - tv, uc + ru, vc + rv, 0.006D, color);
        plateQuad(sink, f, uc - ru, vc - rv, uc - ru + tu, vc + rv, 0.006D, color);
        plateQuad(sink, f, uc + ru - tu, vc - rv, uc + ru, vc + rv, 0.006D, color);
    }

    /** 板面上的一个三角形（指针） */
    public static void plateTriangle(Sink sink, Frame f, double u1, double v1, double u2, double v2,
                                     double u3, double v3, double h, int color) {
        sink.quad(f.px(u1, v1, h), f.py(u1, v1, h), f.pz(u1, v1, h),
                f.px(u2, v2, h), f.py(u2, v2, h), f.pz(u2, v2, h),
                f.px(u3, v3, h), f.py(u3, v3, h), f.pz(u3, v3, h),
                f.px(u1, v1, h), f.py(u1, v1, h), f.pz(u1, v1, h), color);
    }

    /** 七段数码管：0..15 画成两位数（纯几何，不依赖贴图和字体） */
    public static void sevenSegment(Sink sink, Frame f, int value, double uc, double vc,
                                    double w, double h, int color) {
        int tens = value / 10;
        int ones = value % 10;
        double dw = w * 0.42D;
        double gap = w * 0.12D;
        sevenSegDigit(sink, f, tens, uc - dw - gap * 0.5D, vc, dw * 0.5D, h, color);
        sevenSegDigit(sink, f, ones, uc + gap * 0.5D, vc, dw * 0.5D, h, color);
    }

    private static void sevenSegDigit(Sink sink, Frame f, int digit, double uc, double vc,
                                      double w, double h, int color) {
        boolean[] seg = SEGMENTS[digit < 0 || digit > 9 ? 0 : digit];
        double t = h * 0.16D;
        double half = w * 0.5D;
        if (seg[0]) plateQuad(sink, f, uc - half, vc + h - t, uc + half, vc + h, 0.006D, color);
        if (seg[1]) plateQuad(sink, f, uc + half - t, vc, uc + half, vc + h - t, 0.006D, color);
        if (seg[2]) plateQuad(sink, f, uc + half - t, vc - h + t, uc + half, vc - t, 0.006D, color);
        if (seg[3]) plateQuad(sink, f, uc - half, vc - h, uc + half, vc - h + t, 0.006D, color);
        if (seg[4]) plateQuad(sink, f, uc - half, vc - h + t, uc - half + t, vc - t, 0.006D, color);
        if (seg[5]) plateQuad(sink, f, uc - half, vc, uc - half + t, vc + h - t, 0.006D, color);
        if (seg[6]) plateQuad(sink, f, uc - half, vc - t, uc + half, vc + t, 0.006D, color);
    }

    /** 0-9 的七段位：a b c d e f g */
    private static final boolean[][] SEGMENTS = {
            { true, true, true, true, true, true, false },
            { false, true, true, false, false, false, false },
            { true, true, false, true, true, false, true },
            { true, true, true, true, false, false, true },
            { false, true, true, false, false, true, true },
            { true, false, true, true, false, true, true },
            { true, false, true, true, true, true, true },
            { true, true, true, false, false, false, false },
            { true, true, true, true, true, true, true },
            { true, true, true, true, false, true, true } };

    // ---------------------------------------------------------------- 小工具

    /** 立方体（柜体用，世界坐标） */
    public static void box(Sink sink, double x0, double y0, double z0, double x1, double y1, double z1,
                           int color) {
        sink.quad(x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, color);
        sink.quad(x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0, color);
        sink.quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, color);
        sink.quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, color);
        sink.quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, color);
        sink.quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, color);
    }

    /** 把颜色调暗（做凹槽用） */
    public static int shade(int color, float k) {
        int rr = Math.max(0, Math.min(255, (int) (((color >> 16) & 0xFF) * k)));
        int gg = Math.max(0, Math.min(255, (int) (((color >> 8) & 0xFF) * k)));
        int bb = Math.max(0, Math.min(255, (int) ((color & 0xFF) * k)));
        return (rr << 16) | (gg << 8) | bb;
    }
}
