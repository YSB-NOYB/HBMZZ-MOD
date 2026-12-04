package com.rsaudio.client;

import com.rsaudio.network.PacketHandler;
import com.rsaudio.network.PacketTrainAction;
import com.rsaudio.network.PacketTrainTerminal;
import com.rsaudio.netease.NeteaseMusic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 车厢控制终端：左边「站点选择」，右边「音乐播放」。
 *
 * <h3>数据从哪来</h3>
 * 打开界面的那一瞬间，服务端把一份快照发过来（{@link PacketTrainTerminal}）——
 * 站名列表、当前叫了哪一站、正在放哪首歌、载客数、相位。
 * 之后界面上的每一次操作都只发一个动作包（{@link PacketTrainAction}），
 * <b>不做本地乐观更新</b>：这里的按钮会真的把车叫走、把歌切掉，
 * 显示的必须是服务端的真值。
 *
 * <h3>★ 为什么站名列表不在客户端自己扫</h3>
 * 站序的唯一权威是内核沿轨道走出来的 route（见 {@code TrainCore.rerouteAlongTrack}）。
 * 客户端自己扫一遍站台得到的顺序可能和它不一样 —— 那就成了"界面点了 B、车却去了 C"。
 *
 * <h3>音乐</h3>
 * 左边列表是 {@code config/rsaudio/audio} 里的本地曲目（ogg），
 * 也可以直接在输入框里填网易云的<b>歌曲 ID</b> 或关键词（走 {@code nmc_<id>} 音源）。
 * 「reasim」开关决定要不要挂上 rsaudio 的失真/噪声链 —— 关掉就是干净直出。
 */
public class GuiTrainTerminal extends GuiScreen {

    private static final int W = 348;
    private static final int H = 276;
    /** 左边最多显示多少站（再多就画一行"还有 N 站未显示"） */
    private static final int MAX_STATIONS = 10;
    /** 右边一页显示多少首 */
    private static final int MUSIC_ROWS = 6;

    private static final int ID_STATION_BASE = 100;
    private static final int ID_MUSIC_BASE = 200;
    private static final int ID_PREV = 210;
    private static final int ID_NEXT = 211;
    private static final int ID_STOP = 220;
    private static final int ID_LOOP = 221;
    private static final int ID_REASIM = 222;
    private static final int ID_NETEASE_PLAY = 223;
    private static final int ID_SIZE_LEN_MINUS = 240;
    private static final int ID_SIZE_LEN_PLUS = 241;
    private static final int ID_SIZE_W_MINUS = 242;
    private static final int ID_SIZE_W_PLUS = 243;
    private static final int ID_DOOR = 244;
    private static final int ID_DISMOUNT = 230;
    private static final int ID_CLOSE = 231;

    private final int entityId;
    private final String[] stations;
    private final int passengers;
    private final int capacity;
    private final int phase;
    private final int fail;
    private final double speed;

    private int requested;
    private String currentMusic;
    private boolean loop;
    private boolean reasim;

    private int guiLeft;
    private int guiTop;

    private GuiTextField neteaseField;
    private final List<AudioLibrary.Entry> musicView = new ArrayList<AudioLibrary.Entry>();
    private int musicPage;

    private String status = "";
    private int statusColor = 0xFFA0A0A0;

    public GuiTrainTerminal(PacketTrainTerminal packet) {
        this.entityId = packet.getEntityId();
        this.stations = packet.getStations();
        this.requested = packet.getRequested();
        this.currentMusic = packet.getMusic();
        this.loop = packet.isLoop();
        this.reasim = packet.isReasim();
        this.passengers = packet.getPassengers();
        this.capacity = packet.getCapacity();
        this.phase = packet.getPhase();
        this.fail = packet.getFail();
        this.speed = packet.getSpeed();
    }

    // ================================================================== 搭建

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.guiLeft = (this.width - W) / 2;
        this.guiTop = (this.height - H) / 2;

        // ---- 左：站点列表
        int leftX = guiLeft + 8;
        int y = guiTop + 30;
        int n = Math.min(stations.length, MAX_STATIONS);
        for (int i = 0; i < n; i++) {
            GuiButton b = new GuiButton(ID_STATION_BASE + i, leftX, y + i * 17, 148, 16, stationLabel(i));
            buttonList.add(b);
        }

        // ---- 右：音乐列表 + 翻页
        rebuildMusicView();
        int rightX = guiLeft + 166;
        int rowY = guiTop + 30;
        for (int i = 0; i < MUSIC_ROWS; i++) {
            GuiButton b = new GuiButton(ID_MUSIC_BASE + i, rightX, rowY + i * 17, 174, 16, "-");
            buttonList.add(b);
        }
        buttonList.add(new GuiButton(ID_PREV, rightX, rowY + MUSIC_ROWS * 17 + 2, 24, 16, "<"));
        buttonList.add(new GuiButton(ID_NEXT, rightX + 26, rowY + MUSIC_ROWS * 17 + 2, 24, 16, ">"));
        buttonList.add(new GuiButton(ID_STOP, rightX + 54, rowY + MUSIC_ROWS * 17 + 2, 38, 16,
                I18n.format("gui.rsaudio.train.stop")));
        buttonList.add(new GuiButton(ID_LOOP, rightX + 94, rowY + MUSIC_ROWS * 17 + 2, 38, 16, ""));
        buttonList.add(new GuiButton(ID_REASIM, rightX + 134, rowY + MUSIC_ROWS * 17 + 2, 40, 16, ""));

        // ---- 车厢尺寸（按列车单独调）
        int sizeY = guiTop + 156;
        buttonList.add(new GuiButton(ID_SIZE_LEN_MINUS, rightX + 140, sizeY, 18, 16, "-"));
        buttonList.add(new GuiButton(ID_SIZE_LEN_PLUS, rightX + 160, sizeY, 18, 16, "+"));
        buttonList.add(new GuiButton(ID_SIZE_W_MINUS, rightX + 140, sizeY + 18, 18, 16, "-"));
        buttonList.add(new GuiButton(ID_SIZE_W_PLUS, rightX + 160, sizeY + 18, 18, 16, "+"));

        // ---- 网易云输入框 + 播放
        int fieldY = guiTop + 196;
        String previous = this.neteaseField == null ? "" : this.neteaseField.getText();
        this.neteaseField = new GuiTextField(1, this.fontRenderer, rightX, fieldY, 138, 16);
        this.neteaseField.setMaxStringLength(64);
        this.neteaseField.setText(previous);
        this.buttonList.add(new GuiButton(ID_NETEASE_PLAY, rightX + 142, fieldY, 32, 16,
                I18n.format("gui.rsaudio.train.netease_play")));

        // ---- 底部
        this.buttonList.add(new GuiButton(ID_DISMOUNT, guiLeft + 8, guiTop + H - 22, 80, 16,
                I18n.format("gui.rsaudio.train.dismount")));
        this.buttonList.add(new GuiButton(ID_DOOR, guiLeft + 92, guiTop + H - 22, 60, 16,
                I18n.format("gui.rsaudio.train.door")));
        this.buttonList.add(new GuiButton(ID_CLOSE, guiLeft + W - 88, guiTop + H - 22, 80, 16,
                I18n.format("gui.rsaudio.train.close")));
    }

    private void rebuildMusicView() {
        musicView.clear();
        musicView.addAll(AudioLibrary.getEntries());
    }

    private String stationLabel(int idx) {
        String mark = requested == idx ? "* " : "  ";
        String name = stations[idx] == null || stations[idx].isEmpty()
                ? I18n.format("gui.rsaudio.train.unnamed") : stations[idx];
        return mark + (idx + 1) + ". " + name;
    }

    // ================================================================== 绘制

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (neteaseField != null) {
            neteaseField.updateCursorCounter();
        }
        // 音乐列表可能因为玩家在别的界面按了"重新扫描"而变长/变短
        int pages = pageCount();
        if (musicPage >= pages) {
            musicPage = Math.max(0, pages - 1);
        }
        for (int i = 0; i < MUSIC_ROWS; i++) {
            GuiButton b = findButton(ID_MUSIC_BASE + i);
            if (b == null) {
                continue;
            }
            int index = musicPage * MUSIC_ROWS + i;
            boolean has = index < musicView.size();
            b.visible = has;
            b.enabled = has;
            if (has) {
                AudioLibrary.Entry entry = musicView.get(index);
                String name = entry.displayName;
                if (name != null && name.length() > 26) {
                    name = name.substring(0, 25) + "…";
                }
                b.displayString = (entry.soundName.equals(currentMusic) ? "▶ " : "  ") + name;
            }
        }
        GuiButton prev = findButton(ID_PREV);
        GuiButton next = findButton(ID_NEXT);
        if (prev != null) {
            prev.enabled = musicPage > 0;
        }
        if (next != null) {
            next.enabled = musicPage + 1 < pageCount();
        }
        GuiButton loopButton = findButton(ID_LOOP);
        if (loopButton != null) {
            loopButton.displayString = I18n.format("gui.rsaudio.train.loop") + ": "
                    + I18n.format(loop ? "gui.rsaudio.on" : "gui.rsaudio.off");
        }
        GuiButton reasimButton = findButton(ID_REASIM);
        if (reasimButton != null) {
            reasimButton.displayString = "reasim: " + I18n.format(reasim ? "gui.rsaudio.on" : "gui.rsaudio.off");
        }
        // ★ 车位一满就置灰"叫站"没有意义 —— 车来了也装不下（服务端还会再挡一次）
        for (int i = 0; i < MAX_STATIONS; i++) {
            GuiButton b = findButton(ID_STATION_BASE + i);
            if (b != null && i < stations.length) {
                b.displayString = stationLabel(i);
            }
        }
    }

    private int pageCount() {
        int size = musicView.size();
        return Math.max(1, (size + MUSIC_ROWS - 1) / MUSIC_ROWS);
    }

    private GuiButton findButton(int id) {
        for (GuiButton button : this.buttonList) {
            if (button.id == id) {
                return button;
            }
        }
        return null;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(guiLeft, guiTop, guiLeft + W, guiTop + H, 0xE0101010);
        drawRect(guiLeft, guiTop, guiLeft + W, guiTop + 20, 0xFF2A3550);
        drawRect(guiLeft + 160, guiTop + 22, guiLeft + 161, guiTop + 252, 0xFF404A60);
        drawRect(guiLeft + 4, guiTop + H - 26, guiLeft + W - 4, guiTop + H - 4, 0x602A3550);

        fontRenderer.drawStringWithShadow(I18n.format("gui.rsaudio.train.title"),
                guiLeft + 8, guiTop + 6, 0xFFFFFF);

        // ---- 左：站点
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.stations"),
                guiLeft + 8, guiTop + 22, 0xFFE0E0E0);
        if (stations.length == 0) {
            fontRenderer.drawString(I18n.format("gui.rsaudio.train.no_stations"),
                    guiLeft + 10, guiTop + 34, 0xFFFF8080);
        } else if (stations.length > MAX_STATIONS) {
            fontRenderer.drawString(I18n.format("gui.rsaudio.train.more_stations",
                    stations.length - MAX_STATIONS), guiLeft + 8, guiTop + 206, 0xFFFFC060);
        }
        if (requested >= 0 && requested < stations.length) {
            fontRenderer.drawString(I18n.format("gui.rsaudio.train.requested",
                    stations[requested]), guiLeft + 8, guiTop + 206, 0xFF60FF60);
        } else {
            fontRenderer.drawString(I18n.format("gui.rsaudio.train.request_none"),
                    guiLeft + 8, guiTop + 206, 0xFF909090);
        }
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.pax", passengers, capacity)
                        + " · " + I18n.format(EntityTrainPhase.key(phase)),
                guiLeft + 8, guiTop + 218, 0xFFB0B0B0);
        if (fail != 0) {
            fontRenderer.drawString(I18n.format("chat.rsaudio.train.fail_short",
                    I18n.format("train.fail." + com.rsaudio.train.TrainSpec.failName(fail))),
                    guiLeft + 8, guiTop + 230, 0xFFFF6060);
        }

        // ---- 右：音乐
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.music"),
                guiLeft + 166, guiTop + 22, 0xFFE0E0E0);
        String now = currentMusic == null || currentMusic.isEmpty()
                ? I18n.format("gui.rsaudio.train.music_none")
                : (NeteaseMusic.isNetease(currentMusic)
                        ? I18n.format("gui.rsaudio.train.netease_prefix") + NeteaseMusic.displayNameOf(currentMusic)
                        : currentMusic);
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.music_now", now),
                guiLeft + 166, guiTop + 232, 0xFFB0D0FF);
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.netease_hint"),
                guiLeft + 166, guiTop + 216, 0xFF909090);
        fontRenderer.drawString(status, guiLeft + 166, guiTop + 244, statusColor);

        // ---- 车厢尺寸读数（按钮在 initGui 里）
        float[] d = dims();
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.car_len",
                String.format(Locale.ROOT, "%.1f", d[0])), guiLeft + 166, guiTop + 160, 0xFFE0E0E0);
        fontRenderer.drawString(I18n.format("gui.rsaudio.train.car_w",
                String.format(Locale.ROOT, "%.1f", d[1])), guiLeft + 166, guiTop + 178, 0xFFE0E0E0);

        // 音乐列表的页码
        fontRenderer.drawString((musicPage + 1) + "/" + pageCount(),
                guiLeft + 166 + 4, guiTop + 30 + MUSIC_ROWS * 17 + 6, 0xFF909090);

        if (neteaseField != null) {
            neteaseField.drawTextBox();
            if (neteaseField.getText().isEmpty() && !neteaseField.isFocused()) {
                fontRenderer.drawString(I18n.format("gui.rsaudio.train.netease_placeholder"),
                        neteaseField.x + 4, neteaseField.y + 4, 0xFF606060);
            }
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    // ================================================================== 交互

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (!button.enabled) {
            return;
        }
        int id = button.id;
        if (id >= ID_STATION_BASE && id < ID_STATION_BASE + MAX_STATIONS) {
            int idx = id - ID_STATION_BASE;
            if (idx >= stations.length) {
                return;
            }
            send(new PacketTrainAction(entityId, PacketTrainAction.ACT_STATION, idx));
            requested = idx;
            status = I18n.format("gui.rsaudio.train.station_sent", stations[idx]);
            statusColor = 0xFF60FF60;
            return;
        }
        if (id >= ID_MUSIC_BASE && id < ID_MUSIC_BASE + MUSIC_ROWS) {
            int index = musicPage * MUSIC_ROWS + (id - ID_MUSIC_BASE);
            if (index < 0 || index >= musicView.size()) {
                return;
            }
            AudioLibrary.Entry entry = musicView.get(index);
            playTrack(entry.soundName, entry.displayName);
            return;
        }
        switch (id) {
            case ID_PREV:
                if (musicPage > 0) {
                    musicPage--;
                }
                break;
            case ID_NEXT:
                if (musicPage + 1 < pageCount()) {
                    musicPage++;
                }
                break;
            case ID_STOP:
                send(new PacketTrainAction(entityId, PacketTrainAction.ACT_STOP_MUSIC,
                        0, "", loop, reasim));
                currentMusic = "";
                status = I18n.format("gui.rsaudio.train.stopped");
                statusColor = 0xFFA0A0A0;
                break;
            case ID_LOOP:
                loop = !loop;
                if (currentMusic != null && !currentMusic.isEmpty()) {
                    send(new PacketTrainAction(entityId, PacketTrainAction.ACT_MUSIC,
                            0, currentMusic, loop, reasim));
                }
                break;
            case ID_REASIM:
                reasim = !reasim;
                if (currentMusic != null && !currentMusic.isEmpty()) {
                    send(new PacketTrainAction(entityId, PacketTrainAction.ACT_MUSIC,
                            0, currentMusic, loop, reasim));
                }
                break;
            case ID_DOOR:
                send(new PacketTrainAction(entityId, PacketTrainAction.ACT_DOOR, 0));
                break;
            case ID_SIZE_LEN_MINUS:
                sendSize(0, (float) -com.rsaudio.train.TrainSpec.CAR_SIZE_STEP);
                break;
            case ID_SIZE_LEN_PLUS:
                sendSize(0, (float) com.rsaudio.train.TrainSpec.CAR_SIZE_STEP);
                break;
            case ID_SIZE_W_MINUS:
                sendSize(1, (float) -com.rsaudio.train.TrainSpec.CAR_SIZE_STEP);
                break;
            case ID_SIZE_W_PLUS:
                sendSize(1, (float) com.rsaudio.train.TrainSpec.CAR_SIZE_STEP);
                break;
            case ID_NETEASE_PLAY:
                startNetease();
                break;
            case ID_DISMOUNT:
                send(new PacketTrainAction(entityId, PacketTrainAction.ACT_DISMOUNT, 0));
                this.mc.displayGuiScreen(null);
                break;
            case ID_CLOSE:
                this.mc.displayGuiScreen(null);
                break;
            default:
                break;
        }
    }

    private void playTrack(String soundName, String display) {
        send(new PacketTrainAction(entityId, PacketTrainAction.ACT_MUSIC, 0, soundName, loop, reasim));
        currentMusic = soundName;
        status = I18n.format("gui.rsaudio.train.playing", display == null ? soundName : display);
        statusColor = 0xFF60FF60;
    }

    /**
     * 网易云：纯数字当歌曲 ID，其余当关键词搜第一首。
     * <p>
     * ★ 搜索必须开在后台线程：{@code NeteaseMusic.search} 是阻塞的网络请求，
     * 在界面线程上做就是"点一下卡两秒"。结果回主线程再发包 / 改状态。
     */
    private void startNetease() {
        String query = neteaseField == null ? "" : neteaseField.getText().trim();
        if (query.isEmpty()) {
            status = I18n.format("gui.rsaudio.train.netease_empty");
            statusColor = 0xFFFFC060;
            return;
        }
        if (query.matches("\\d{1,20}")) {
            playTrack(NeteaseMusic.PREFIX + query, NeteaseMusic.PREFIX + query);
            return;
        }
        status = I18n.format("gui.rsaudio.train.netease_searching");
        statusColor = 0xFFC0C0C0;
        final String keyword = query;
        Thread thread = new Thread(new Runnable() {
            @Override
            public void run() {
                List<NeteaseMusic.Track> found = null;
                try {
                    found = NeteaseMusic.search(keyword, 1);
                } catch (Throwable ignored) {
                    // 下面统一报"没找到"
                }
                final List<NeteaseMusic.Track> result = found;
                Minecraft.getMinecraft().addScheduledTask(new Runnable() {
                    @Override
                    public void run() {
                        if (result == null || result.isEmpty()) {
                            status = I18n.format("gui.rsaudio.train.netease_not_found", keyword);
                            statusColor = 0xFFFF8080;
                            return;
                        }
                        NeteaseMusic.Track track = result.get(0);
                        playTrack(track.soundName(), track.label());
                    }
                });
            }
        }, "rsaudio-train-netease");
        thread.setDaemon(true);
        thread.start();
    }

    private void sendSize(int which, float delta) {
        send(new PacketTrainAction(entityId, PacketTrainAction.ACT_SIZE, which, delta));
    }

    private float[] dims() {
        float[] d = ClientTrainState.dims(entityId);
        if (d != null && d.length >= 2) {
            return d;
        }
        return new float[] { (float) com.rsaudio.train.TrainSpec.CAR_LEN,
                (float) com.rsaudio.train.TrainSpec.CAR_W };
    }

    private void send(PacketTrainAction packet) {
        PacketHandler.INSTANCE.sendToServer(packet);
    }

    // ================================================================== 输入

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (neteaseField != null) {
            neteaseField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(null);
            return;
        }
        if (neteaseField != null && neteaseField.isFocused()) {
            if (keyCode == Keyboard.KEY_RETURN) {
                startNetease();
                return;
            }
            if (neteaseField.textboxKeyTyped(typedChar, keyCode)) {
                return;
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** 相位键名（服务端 {@code EntityTrain.phaseKey} 是同一个映射，这里只是避免跨端引用） */
    private static final class EntityTrainPhase {
        static String key(int phase) {
            return "train.phase." + com.rsaudio.train.TrainSpec.phaseName(phase);
        }
    }
}
