/*
 * 离线测试：自定义控制台的纯逻辑（core 包，零 Minecraft 依赖）。
 *
 * 跑法：
 *   javac -encoding UTF-8 -cp build/libs/hbmzz-5.0.0.jar -d build/tmp/tests tools/tests/ConsoleCoreTest.java
 *   java  -cp "build/libs/hbmzz-5.0.0.jar;build/tmp/tests" ConsoleCoreTest
 *
 * 覆盖：
 *   ① 通道读写与事件派发
 *   ② 输出型元件（开关/推杆/滑块）写回通道
 *   ③ 输入型元件（仪表）读通道
 *   ④ 外部 API 写通道 → 仪表跟着变
 *   ⑤ 面板缩小 → 元件被夹回面板内
 *   ⑥ 配色：默认棕白、预设切换、改单项
 */
import com.hbmzz.console.core.ConsoleCore;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;

public class ConsoleCoreTest {

    private static int failures = 0;

    public static void main(String[] args) {
        testChannelReadWrite();
        testOutputWidgetWritesChannel();
        testGaugeReadsChannel();
        testLayoutClamp();
        testTheme();
        testWorkflow();
        testGeometry();
        System.out.println(failures == 0 ? "\n全部通过" : "\n失败 " + failures + " 项");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void testChannelReadWrite() {
        ConsoleCore core = new ConsoleCore();
        final int[] fired = new int[1];
        core.addListener(new ConsoleCore.ValueListener() {
            @Override
            public void onValue(ConsolePanelState panel, int channel, int oldValue,
                                int newValue, int source) {
                fired[0]++;
            }
        });
        boolean changed = core.writeChannel(3, 15, ConsoleCore.SOURCE_API);
        check("① 写通道返回" + changed, changed);
        check("① 通道读回来是 15", core.readChannel(3) == 15);
        check("① 事件触发一次", fired[0] == 1);
        boolean again = core.writeChannel(3, 15, ConsoleCore.SOURCE_API);
        check("① 同样的值不再触发事件", !again && fired[0] == 1);
        check("① 通道号越界被夹住", core.readChannel(99) == 0);
    }

    private static void testOutputWidgetWritesChannel() {
        ConsoleCore core = new ConsoleCore();
        ConsoleWidgetState sw = new ConsoleWidgetState(ConsoleSpec.TYPE_TOGGLE, 0, 0, 2, 2, 5);
        core.state().add(sw);
        core.setWidgetValue(0, 15);
        check("② 扳开关把通道写成 15", core.readChannel(5) == 15);
        core.setWidgetValue(0, 0);
        check("② 再扳一次把通道清零", core.readChannel(5) == 0);

        ConsoleWidgetState rod = new ConsoleWidgetState(ConsoleSpec.TYPE_PUSHROD, 2, 0, 2, 3, 6);
        core.state().add(rod);
        core.setWidgetValue(1, 7);
        check("② 推杆写自己的通道", core.readChannel(6) == 7);
        check("② 推杆不动别人的通道", core.readChannel(5) == 0);
    }

    private static void testGaugeReadsChannel() {
        ConsoleCore core = new ConsoleCore();
        ConsoleWidgetState g = new ConsoleWidgetState(ConsoleSpec.TYPE_GAUGE, 0, 0, 3, 3, 2);
        core.state().add(g);
        core.writeChannel(2, 9, ConsoleCore.SOURCE_API);
        check("③ 仪表读到通道值", g.value == 9);
        core.setWidgetValue(0, 3);
        check("③ 仪表自己不写通道", core.readChannel(2) == 9);
    }

    private static void testLayoutClamp() {
        ConsoleCore core = new ConsoleCore();
        ConsoleWidgetState w = new ConsoleWidgetState(ConsoleSpec.TYPE_SLIDER, 14, 8, 3, 2, 1);
        core.state().add(w);
        core.state().setSize(10, 6);
        check("⑤ 缩面板后元件被夹回来", w.x + w.w <= 10 && w.y + w.h <= 6);
        check("⑤ 元件坐标非负", w.x >= 0 && w.y >= 0);
    }

    private static void testTheme() {
        ConsoleTheme t = new ConsoleTheme();
        ConsoleTheme.preset(ConsoleTheme.PALETTE_DEFAULT, t);
        check("⑥ 默认棕白：面板底色偏亮", (t.face() & 0xFF) > 0xA0);
        check("⑥ 默认棕白：底板偏棕（红>蓝）",
                ((t.background() >> 16) & 0xFF) > ((t.background() & 0xFF)));
        ConsoleTheme n = new ConsoleTheme();
        ConsoleTheme.preset(ConsoleTheme.PALETTE_NIGHT, n);
        check("⑥ 夜间预设更暗", ((n.face() & 0xFF) < (t.face() & 0xFF)));
        ConsoleTheme c = new ConsoleTheme();
        c.accent = 0x123456;
        check("⑥ 单独改一项生效", c.accent() == 0x123456);
        check("⑥ 没改的仍取预设", c.face() == t.face());
    }

    // ------------------------------------------------- ⑦ 控件工作流

    /**
     * 工作流：取反 / 量程 / 模式 / 互锁 / 多元件合并。
     */
    private static void testWorkflow() {
        ConsoleCore core = new ConsoleCore();
        ConsoleWidgetState t = new ConsoleWidgetState(ConsoleSpec.TYPE_TOGGLE, 0, 0, 2, 2, 1);
        core.state().add(t);
        // 取反：原始 15 → 通道 0
        t.invert = true;
        core.setWidgetValue(0, 15);
        check("⑦ 取反：15 变 0", core.readChannel(1) == 0);
        core.setWidgetValue(0, 0);
        check("⑦ 取反：0 变 15", core.readChannel(1) == 15);
        // 量程：0..15 映射到 0..5
        t.invert = false;
        t.scaleMax = 5;
        core.setWidgetValue(0, 15);
        check("⑦ 量程：15 映射成 5", core.readChannel(1) == 5);
        core.setWidgetValue(0, 8);
        check("⑦ 量程：8 映射成 3", core.readChannel(1) == 3);
        // 互锁：互锁通道为 0 时本控件不输出
        t.scaleMax = -1;
        t.interlock = 2;
        core.setWidgetValue(0, 15);
        check("⑦ 互锁未满足时不输出", core.readChannel(1) == 0);
        core.writeChannel(2, 1, ConsoleCore.SOURCE_API);
        core.recompute(10L);
        check("⑦ 互锁满足后恢复输出", core.readChannel(1) == 15);
        // 多元件合并：取最大值（两个控件写同一条通道）
        ConsoleWidgetState a = new ConsoleWidgetState(ConsoleSpec.TYPE_SLIDER, 4, 0, 3, 2, 7);
        core.state().add(a);
        core.setWidgetValue(1, 9);
        ConsoleWidgetState b = new ConsoleWidgetState(ConsoleSpec.TYPE_TOGGLE, 8, 4, 2, 2, 7);
        core.state().add(b);
        core.setWidgetValue(2, 4);
        check("⑦ 同通道多元件取最大值", core.readChannel(7) == 9);
        // 脉冲：置位后过一会儿自动回零
        ConsoleWidgetState p = new ConsoleWidgetState(ConsoleSpec.TYPE_PUSHROD, 8, 0, 2, 3, 8);
        p.mode = ConsoleSpec.MODE_PULSE;
        core.state().add(p);
        // ★ 用真实下标，别写死 —— 前面加过元件，下标会往后挪
        int pidx = core.state().widgets().indexOf(p);
        core.setWidgetValue(pidx, 15);
        check("⑦ 脉冲刚触发时输出 15", core.readChannel(8) == 15);
        core.recompute(100L);
        check("⑦ 脉冲过期后回零", core.readChannel(8) == 0);
    }

    // ------------------------------------------------- ⑧ 面板几何（照 CCP）

    /**
     * 斜面高度：{@code h(z) = (H − 0.5·tanα) + tanα·z}。
     * 平放（角度 0）时整块板是一个高度；斜着时前后沿有落差。
     */
    private static void testGeometry() {
        ConsolePanelState s = new ConsolePanelState();
        s.setGeometry(0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, true);
        float back = s.heightAt(0.0F);
        float front = s.heightAt(1.0F);
        check("⑧ 平放时前后沿同高", Math.abs(back - front) < 1.0e-4F);
        check("⑧ 平放高度就是设定值", Math.abs(back - 1.0F) < 1.0e-4F);
        s.setGeometry(0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 30.0F, true);
        float b2 = s.heightAt(0.0F);
        float f2 = s.heightAt(1.0F);
        check("⑧ 斜放时前高后低", f2 > b2);
        // 裁剪：矩形必须是 a..1-c
        s.setGeometry(0.1F, 0.2F, 0.3F, 0.15F, 1.0F, 0.0F, true);
        float[] r = s.rect();
        check("⑧ 裁剪后的矩形正确",
                Math.abs(r[0] - 0.1F) < 1.0e-6F && Math.abs(r[1] - 0.2F) < 1.0e-6F
                        && Math.abs(r[2] - 0.7F) < 1.0e-6F && Math.abs(r[3] - 0.85F) < 1.0e-6F);
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) {
            failures++;
        }
    }
}
