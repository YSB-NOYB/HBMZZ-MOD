package com.rsaudio.tts;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.rsaudio.RsAudio;

/**
 * 首次启动时自动装一套 eSpeak NG 语音引擎（<b>零 Minecraft 依赖</b>，只在后台线程跑）。
 *
 * <h3>为什么这么做</h3>
 * 广播器没引擎就只剩弹窗，玩家以为坏了。与其写一段"请自行下载某某 zip"的说明，
 * 不如第一次开服就去 GitHub 拉一份装上 —— 装不上再降级，逻辑都在后台，不挡启动。
 *
 * <h3>为什么下的是 MSI 而不是 zip</h3>
 * eSpeak NG 的 Windows 发布<b>只有 MSI</b>，官方从来没给过 portable zip（1.48 到 1.52 我都翻过）。
 * MSI 本身是复合文档，用 java.util.zip 解不开，所以这里调用系统的
 * {@code msiexec /a <msi> /qn TARGETDIR=<dir>} 做"管理安装"——它只解包到指定目录、
 * 不写注册表、不需要管理员权限。解完把 {@code espeak-ng.exe} 和 {@code espeak-ng-data/}
 * 拷进 tts 目录就算装好。
 *
 * <h3>三个标记文件（都在 config/rsaudio/tts/ 下）</h3>
 * <ul>
 *   <li>{@code .espeak-installed} —— 装成功过，以后不再尝试</li>
 *   <li>{@code .espeak-install-failed} —— 失败了，<b>不再自动重试</b>（避免每次开服都卡一遍网络）；
 *       想重试就删掉这个文件</li>
 *   <li>{@code espeak-url.txt} —— 可选，写一行下载地址覆盖默认的 GitHub 直链
 *       （网络不通 GitHub 时，指到自己的代理或镜像）</li>
 * </ul>
 */
public final class TtsAutoInstall {

    /** 默认下载地址：eSpeak NG 官方 release 的 Windows MSI（GitHub 直链） */
    public static final String DEFAULT_URL =
            "https://github.com/espeak-ng/espeak-ng/releases/download/1.52.0/espeak-ng.msi";

    public static final String MARKER_OK = ".espeak-installed";
    public static final String MARKER_FAIL = ".espeak-install-failed";
    public static final String URL_OVERRIDE = "espeak-url.txt";

    /** 超过这个大小就认为下错了东西（MSI 约 20MB，给足余量） */
    private static final long MAX_BYTES = 120L * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 60_000;

    private static volatile boolean running;

    private TtsAutoInstall() {
    }

    // ------------------------------------------------------------------ 入口

    /**
     * 首次启动调用。<b>立即返回</b>，装的过程在守护线程里，装完自己回调刷新。
     *
     * @param ttsDir config/rsaudio/tts
     */
    public static synchronized void onFirstRun(final File ttsDir) {
        if (running || ttsDir == null) {
            return;
        }
        if (!needsInstall(ttsDir)) {
            return;
        }
        running = true;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    install(ttsDir);
                } finally {
                    running = false;
                }
            }
        }, "rsaudio-tts-install");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        t.start();
    }

    /** 需不需要装：没标记过、且目录里确实没有可用引擎 */
    static boolean needsInstall(File ttsDir) {
        if (new File(ttsDir, MARKER_OK).isFile() || new File(ttsDir, MARKER_FAIL).isFile()) {
            return false;
        }
        if (hasEngine(ttsDir)) {
            return false;
        }
        return true;
    }

    /** 目录里已经有 piper 或 espeak（含子目录）就不必再装 */
    static boolean hasEngine(File ttsDir) {
        return exists(ttsDir, "piper.exe")
                || exists(ttsDir, "piper")
                || exists(ttsDir, "espeak-ng.exe")
                || exists(ttsDir, "espeak.exe")
                || exists(ttsDir, "espeak-ng/espeak-ng.exe");
    }

    private static boolean exists(File dir, String rel) {
        return new File(dir, rel).isFile();
    }

    // ------------------------------------------------------------------ 安装流程

    private static void install(File ttsDir) {
        File work = new File(ttsDir, "_install");
        try {
            String url = readUrlOverride(ttsDir);
            if (!work.isDirectory() && !work.mkdirs()) {
                throw new IOException("建不了临时目录: " + work.getAbsolutePath());
            }
            File msi = new File(work, "espeak-ng.msi");
            info("首次启动，正在从 GitHub 下载 eSpeak NG: " + url);
            IOException last = null;
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    //noinspection ResultOfMethodCallIgnored
                    msi.delete();
                    download(url, msi);
                    last = null;
                    break;
                } catch (IOException e) {
                    last = e;
                    warn("第 " + attempt + " 次下载失败：" + e.getMessage());
                    try {
                        Thread.sleep(2000L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            if (last != null) {
                throw last;
            }
            info("下载完成 " + (msi.length() / 1024 / 1024) + "MB，开始解包");

            File x = new File(work, "x");
            extractMsi(msi, x);

            File exe = findFile(x, "espeak-ng.exe");
            if (exe == null) {
                throw new IOException("解包后没找到 espeak-ng.exe");
            }
            copyFile(exe, new File(ttsDir, "espeak-ng.exe"));

            File data = new File(exe.getParentFile(), "espeak-ng-data");
            if (!data.isDirectory()) {
                data = findDir(x, "espeak-ng-data");
            }
            if (data != null) {
                copyDir(data, new File(ttsDir, "espeak-ng-data"));
            }

            // espeak 依赖的几个 DLL 一起带过去，缺了会秒退
            File exeDir = exe.getParentFile();
            File[] siblings = exeDir.listFiles();
            if (siblings != null) {
                for (File s : siblings) {
                    String n = s.getName().toLowerCase(Locale.ROOT);
                    if (s.isFile() && (n.endsWith(".dll") || n.equals("espeak-ng.exe"))) {
                        if (!n.equals("espeak-ng.exe")) {
                            copyFile(s, new File(ttsDir, s.getName()));
                        }
                    }
                }
            }

            marker(ttsDir, MARKER_OK, "installed from " + url);
            info("eSpeak NG 安装完成，广播器现在有机械播报音色了");
            deleteTree(work);
            // 装完立刻重探一次，不用重启
            com.rsaudio.util.TtsServer.refresh();
        } catch (Throwable e) {
            marker(ttsDir, MARKER_FAIL, "failed: " + e);
            RsAudio.warn("[rsaudio] eSpeak NG 自动安装失败：{}。"
                    + "可以手动把 espeak-ng.exe 和 espeak-ng-data 放进 {}，"
                    + "或写 {} 指定别的下载地址；想再试一次就删掉 {}.", e.toString(),
                    ttsDir.getAbsolutePath(), URL_OVERRIDE, MARKER_FAIL);
            deleteTree(work);
        }
    }

    private static String readUrlOverride(File ttsDir) {
        File f = new File(ttsDir, URL_OVERRIDE);
        if (!f.isFile()) {
            return DEFAULT_URL;
        }
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8));
            String line = r.readLine();
            r.close();
            if (line != null && line.trim().toLowerCase(Locale.ROOT).startsWith("http")) {
                return line.trim();
            }
        } catch (Exception ignored) {
            // 读不出来就用默认
        }
        return DEFAULT_URL;
    }

    private static void download(String url, File out) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "rsaudio-tts-installer/1.0");
            conn.setRequestProperty("Accept", "application/octet-stream");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            InputStream in = conn.getInputStream();
            OutputStream os = new FileOutputStream(out);
            byte[] buf = new byte[64 * 1024];
            long got = 0;
            int n;
            int lastPct = -1;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                got += n;
                if (got > MAX_BYTES) {
                    throw new IOException("下载超过上限，可能是错误页面");
                }
                if (total > 0) {
                    int pct = (int) (got * 100 / total);
                    if (pct / 20 != lastPct / 20) {
                        lastPct = pct;
                        info("下载中 " + pct + "%");
                    }
                }
            }
            os.close();
            in.close();
            if (total > 0 && got != total) {
                throw new IOException("下载不完整（" + got + "/" + total + " 字节），网络被掐断了");
            }
            if (out.length() < 1024 * 100) {
                throw new IOException("下载的包太小（" + out.length() + " 字节），可能不是 MSI");
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 用系统 msiexec 做"管理安装"：只解包到 TARGETDIR，不安装、不写注册表。
     * 这一步需要 Windows；其他系统上会直接失败并写失败标记（不重试）。
     */
    private static void extractMsi(File msi, File target) throws IOException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            throw new IOException("自动安装只在 Windows 上支持（需要 msiexec）");
        }
        if (!target.isDirectory() && !target.mkdirs()) {
            throw new IOException("建不了解包目录: " + target.getAbsolutePath());
        }
        String targetDir = target.getAbsolutePath();
        ProcessBuilder pb = new ProcessBuilder(
                "msiexec", "/a", msi.getAbsolutePath(), "/qn", "TARGETDIR=" + targetDir);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        // 把输出读干净，避免管道满导致卡住
        InputStream in = p.getInputStream();
        byte[] buf = new byte[4096];
        while (in.read(buf) > 0) {
            // 丢弃
        }
        in.close();
        try {
            int code = p.waitFor();
            if (code != 0) {
                throw new IOException("msiexec 退出码 " + code);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("等待 msiexec 时被中断");
        }
    }

    // ------------------------------------------------------------------ 小工具

    private static File findFile(File dir, String name) {
        if (dir == null) {
            return null;
        }
        File[] kids = dir.listFiles();
        if (kids == null) {
            return null;
        }
        for (File k : kids) {
            if (k.isFile() && k.getName().equalsIgnoreCase(name)) {
                return k;
            }
        }
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = findFile(k, name);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static File findDir(File dir, String name) {
        if (dir == null) {
            return null;
        }
        File[] kids = dir.listFiles();
        if (kids == null) {
            return null;
        }
        for (File k : kids) {
            if (k.isDirectory() && k.getName().equalsIgnoreCase(name)) {
                return k;
            }
        }
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = findDir(k, name);
                if (r != null) {
                    return r;
                }
            }
        }
        return null;
    }

    private static void copyFile(File from, File to) throws IOException {
        InputStream in = new FileInputStream(from);
        OutputStream os = new FileOutputStream(to);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            os.write(buf, 0, n);
        }
        os.close();
        in.close();
    }

    private static void copyDir(File from, File to) throws IOException {
        if (!to.isDirectory() && !to.mkdirs()) {
            throw new IOException("建不了目录: " + to.getAbsolutePath());
        }
        File[] kids = from.listFiles();
        if (kids == null) {
            return;
        }
        for (File k : kids) {
            File dest = new File(to, k.getName());
            if (k.isDirectory()) {
                copyDir(k, dest);
            } else {
                copyFile(k, dest);
            }
        }
    }

    private static void marker(File dir, String name, String text) {
        try {
            OutputStream os = new FileOutputStream(new File(dir, name));
            os.write((text + "\n").getBytes(StandardCharsets.UTF_8));
            os.close();
        } catch (Exception ignored) {
            // 写不了标记只是下次还会再试，不影响功能
        }
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static void warn(String msg) {
        if (RsAudio.logger != null) {
            RsAudio.logger.warn("[rsaudio] " + msg);
        }
    }

    private static void info(String msg) {
        if (RsAudio.logger != null) {
            RsAudio.logger.info("[rsaudio] " + msg);
        }
    }
}
