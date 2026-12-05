/*
 * 离线预览：把面板几何渲染成 PNG，<b>不开 Minecraft</b>。
 *
 * 用法：
 *   javac -encoding UTF-8 -cp build/libs/hbmzz-5.0.0.jar -d build/tmp/tests tools/tests/PanelPreview.java
 *   java  -cp "build/libs/hbmzz-5.0.0.jar;build/tmp/tests" PanelPreview <out.png> [tilt] [palette]
 *
 * ★ 为什么要有这个：面板是"斜板上的一堆零件"，光看代码判断不了
 *   指针指没指对、推杆伸出多少、数码管亮的是哪几段。
 *   这个脚本把同一份几何（PanelMesh）画成图，改完直接看。
 */
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import com.hbmzz.console.core.ConsoleCore;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;
import com.hbmzz.console.core.PanelMesh;

public class PanelPreview {

    static final int W = 640;
    static final int H = 480;

    public static void main(String[] args) throws Exception {
        String out = args.length > 0 ? args[0] : "panel.png";
        float tilt = args.length > 1 ? Float.parseFloat(args[1]) : 25.0F;
        int palette = args.length > 2 ? Integer.parseInt(args[2]) : ConsoleTheme.PALETTE_DEFAULT;
        int view = args.length > 3 ? Integer.parseInt(args[3]) : 0;

        ConsolePanelState s = new ConsolePanelState();
        s.setSize(16, 10);
        s.setGeometry(0.06F, 0.10F, 0.06F, 0.10F, 1.0F, tilt, true);
        ConsoleTheme theme = s.theme();
        theme.palette = palette;

        // 摆一套典型的控制台：两个仪表（指针/数字）、一个开关、两个推杆、一个滑块、一个标签
        ConsoleWidgetState g1 = new ConsoleWidgetState(ConsoleSpec.TYPE_GAUGE, 0, 0, 4, 4, 0);
        g1.value = 12;
        s.add(g1);
        ConsoleWidgetState g2 = new ConsoleWidgetState(ConsoleSpec.TYPE_GAUGE, 4, 0, 4, 4, 1);
        g2.gaugeMode = ConsoleSpec.GAUGE_DIGITAL;
        g2.value = 9;
        s.add(g2);
        ConsoleWidgetState t1 = new ConsoleWidgetState(ConsoleSpec.TYPE_TOGGLE, 8, 0, 3, 3, 2);
        t1.value = 15;
        s.add(t1);
        ConsoleWidgetState p1 = new ConsoleWidgetState(ConsoleSpec.TYPE_PUSHROD, 11, 0, 2, 4, 3);
        p1.value = 10;
        s.add(p1);
        ConsoleWidgetState sl = new ConsoleWidgetState(ConsoleSpec.TYPE_SLIDER, 13, 0, 3, 3, 4);
        sl.value = 5;
        s.add(sl);
        ConsoleWidgetState p2 = new ConsoleWidgetState(ConsoleSpec.TYPE_PUSHROD, 0, 4, 2, 4, 5);
        p2.value = 3;
        s.add(p2);
        ConsoleWidgetState lb = new ConsoleWidgetState(ConsoleSpec.TYPE_LABEL, 2, 4, 6, 2, 0);
        lb.label = "REACTOR";
        s.add(lb);
        ConsoleWidgetState sl2 = new ConsoleWidgetState(ConsoleSpec.TYPE_SLIDER, 8, 4, 5, 3, 6);
        sl2.value = 14;
        s.add(sl2);
        ConsoleWidgetState t2 = new ConsoleWidgetState(ConsoleSpec.TYPE_TOGGLE, 13, 4, 3, 3, 7);
        t2.value = 0;
        s.add(t2);

        List<double[]> verts = new ArrayList<double[]>();
        List<Integer> colors = new ArrayList<Integer>();
        PanelMesh.build(s, theme, new PanelMesh.Sink() {
            @Override
            public void quad(double x0, double y0, double z0, double x1, double y1, double z1,
                             double x2, double y2, double z2, double x3, double y3, double z3, int color) {
                double[] p = { x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3 };
                verts.add(p);
                colors.add(Integer.valueOf(color));
            }
        });

        BufferedImage img = render(verts, colors, view);
        ImageIO.write(img, "png", new File(out));
        System.out.println("saved " + out + " (" + verts.size() + " quads)");
    }

    /** 简易光栅化：透视投影 + z 缓冲 + 平面着色 */
    static BufferedImage render(List<double[]> quads, List<Integer> colors, int view) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < W * H; i++) {
            img.setRGB(i % W, i / W, 0x1A1D21);
        }
        double[] depth = new double[W * H];
        for (int i = 0; i < depth.length; i++) {
            depth[i] = Double.MAX_VALUE;
        }
        // 相机：0 = 四分之三斜视，1 = 俯视，2 = 贴近面板
        double[] eye;
        double[] at;
        if (view == 1) {
            eye = new double[] { 0.5D, 3.4D, 0.52D };
            at = new double[] { 0.5D, 0.9D, 0.5D };
        } else if (view == 3) {
            // 操作者视角：从南面（+z）正面看过去
            eye = new double[] { 0.5D, 1.75D, 2.15D };
            at = new double[] { 0.5D, 0.95D, 0.45D };
        } else if (view == 2) {
            eye = new double[] { 1.35D, 1.85D, 1.55D };
            at = new double[] { 0.45D, 0.95D, 0.45D };
        } else {
            eye = new double[] { 1.9D, 2.2D, 2.2D };
            at = new double[] { 0.5D, 0.95D, 0.5D };
        }
        double[] up = { 0.0D, 1.0D, 0.0D };
        double[] fwd = norm(sub(at, eye));
        double[] right = norm(cross(fwd, up));
        double[] realUp = cross(right, fwd);
        double fov = 60.0D * Math.PI / 180.0D;
        double focal = (H * 0.5D) / Math.tan(fov * 0.5D);

        double[] light = norm(new double[] { -0.4D, 0.85D, -0.35D });

        for (int qi = 0; qi < quads.size(); qi++) {
            double[] q = quads.get(qi);
            int color = colors.get(qi).intValue();
            // 法线（用前三点）
            double[] n = norm(cross(sub(at(q, 6), at(q, 3)), sub(at(q, 9), at(q, 3))));
            double lambert = Math.abs(dot(n, light));
            double shade = 0.45D + 0.55D * lambert;
            int r = (int) Math.min(255, ((color >> 16) & 0xFF) * shade);
            int g = (int) Math.min(255, ((color >> 8) & 0xFF) * shade);
            int b = (int) Math.min(255, (color & 0xFF) * shade);
            int rgb = (r << 16) | (g << 8) | b;
            // 两个三角形
            tri(img, depth, q, 0, 3, 6, rgb, eye, right, realUp, fwd, focal);
            tri(img, depth, q, 0, 6, 9, rgb, eye, right, realUp, fwd, focal);
        }
        return img;
    }

    static void tri(BufferedImage img, double[] depth, double[] q, int i0, int i1, int i2, int rgb,
                    double[] eye, double[] right, double[] up, double[] fwd, double focal) {
        double[][] p = new double[3][];
        for (int k = 0; k < 3; k++) {
            int i = k == 0 ? i0 : (k == 1 ? i1 : i2);
            double[] v = { q[i], q[i + 1], q[i + 2] };
            double[] d = sub(v, eye);
            double z = dot(d, fwd);
            if (z <= 0.05D) {
                return;
            }
            double x = dot(d, right) * focal / z;
            double y = -dot(d, up) * focal / z;
            p[k] = new double[] { x + W * 0.5D, y + H * 0.5D, z };
        }
        fill(img, depth, p[0], p[1], p[2], rgb);
    }

    static void fill(BufferedImage img, double[] depth, double[] a, double[] b, double[] c, int rgb) {
        int minX = (int) Math.floor(Math.min(a[0], Math.min(b[0], c[0])));
        int maxX = (int) Math.ceil(Math.max(a[0], Math.max(b[0], c[0])));
        int minY = (int) Math.floor(Math.min(a[1], Math.min(b[1], c[1])));
        int maxY = (int) Math.ceil(Math.max(a[1], Math.max(b[1], c[1])));
        minX = Math.max(minX, 0);
        minY = Math.max(minY, 0);
        maxX = Math.min(maxX, W - 1);
        maxY = Math.min(maxY, H - 1);
        double area = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (Math.abs(area) < 1.0e-9D) {
            return;
        }
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                double px = x + 0.5D;
                double py = y + 0.5D;
                double w0 = ((b[0] - a[0]) * (py - a[1]) - (b[1] - a[1]) * (px - a[0])) / area;
                double w1 = ((px - a[0]) * (c[1] - a[1]) - (py - a[1]) * (c[0] - a[0])) / area;
                double w2 = 1.0D - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) {
                    continue;
                }
                double z = w2 * a[2] + w1 * b[2] + w0 * c[2];
                int idx = y * W + x;
                if (z < depth[idx]) {
                    depth[idx] = z;
                    img.setRGB(x, y, rgb);
                }
            }
        }
    }

    /** 取 q 里的第 i 个顶点 */
    static double[] at(double[] q, int i) {
        return new double[] { q[i], q[i + 1], q[i + 2] };
    }

    static double[] sub(double[] a, double[] b) {
        return new double[] { a[0] - b[0], a[1] - b[1], a[2] - b[2] };
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] { a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0] };
    }

    static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static double[] norm(double[] a) {
        double l = Math.sqrt(dot(a, a));
        if (l < 1.0e-9D) {
            return new double[] { 0.0D, 1.0D, 0.0D };
        }
        return new double[] { a[0] / l, a[1] / l, a[2] / l };
    }
}
