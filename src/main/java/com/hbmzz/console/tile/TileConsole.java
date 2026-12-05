package com.hbmzz.console.tile;

import java.util.List;

import com.hbmzz.console.api.ConsoleApi;
import com.hbmzz.console.api.ConsoleValueEvent;
import com.hbmzz.console.core.ConsoleCore;
import com.hbmzz.console.core.ConsolePanelState;
import com.hbmzz.console.core.ConsoleSpec;
import com.hbmzz.console.core.ConsoleTheme;
import com.hbmzz.console.core.ConsoleWidgetState;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ITickable;
import net.minecraft.util.math.BlockPos;

/**
 * 自定义控制台的方块实体：<b>存面板状态</b>（尺寸/配色/元件/通道值），
 * 并把通道值变成真正的红石输出。
 *
 * <h3>★ 输出走"面板火把"，不是面板自己</h3>
 * 面板本体<b>不</b>发红石信号 —— 一块 16×10 的面板贴着铁轨、靠着机器，
 * 自己就是个信号源会到处干扰。真正发信号的是玩家自己摆的
 * {@link com.hbmzz.console.block.BlockPanelTorch} 面板火把：
 * 它记着"我跟着哪个面板的哪条通道"，面板一变值就把它更新掉。
 *
 * <h3>★ 面板是"纯逻辑 + 一层存档"</h3>
 * 所有行为都在 {@link ConsoleCore} 里（无 Minecraft 依赖、可离线测试），
 * 这个类只做三件事：把状态存进 NBT、每 tick 让核心重算一次、
 * 把变化广播给客户端和红石。
 */
public class TileConsole extends TileEntity implements ITickable {

    /** 核心逻辑 */
    private final ConsoleCore core = new ConsoleCore();
    /** 客户端要知道的：上次同步给客户端的通道值（变了才发包） */
    private final int[] lastSent = new int[ConsoleSpec.CHANNELS];

    public TileConsole() {
        core.addListener(new ConsoleCore.ValueListener() {
            @Override
            public void onValue(ConsolePanelState panel, int channel, int oldValue,
                                int newValue, int source) {
                // 值变了 → 通知别的 Mod + 通知客户端 + 更新面板火把
                ConsoleApi.fireValue(new ConsoleValueEvent(panel, channel, oldValue, newValue, source));
                markDirty();
                syncToClients();
                updateTorches();
            }
        });
    }

    public ConsoleCore core() {
        return core;
    }

    public ConsolePanelState state() {
        return core.state();
    }

    // ---------------------------------------------------------------- 生命周期

    @Override
    public void update() {
        // ★ 每 tick 重算一次：元件值是"真相"，通道是"输出"。
        //   谁改了元件（界面 / API / 别的 Mod），这一 tick 都会同步到通道上。
        core.recompute(world == null ? 0L : world.getTotalWorldTime());
    }

    @Override
    public void onLoad() {
        super.onLoad();
        ConsoleApi.registerPanel(getPos(), core);
    }

    @Override
    public void onChunkUnload() {
        super.onChunkUnload();
        ConsoleApi.unregisterPanel(getPos());
    }

    @Override
    public void invalidate() {
        super.invalidate();
        ConsoleApi.unregisterPanel(getPos());
    }

    // ---------------------------------------------------------------- 存档

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        ConsolePanelState s = core.state();
        tag.setInteger("W", s.getWidth());
        tag.setInteger("H", s.getHeight());
        // 面板几何（照 CCP）
        tag.setFloat("GA", s.aOff());
        tag.setFloat("GB", s.bOff());
        tag.setFloat("GC", s.cOff());
        tag.setFloat("GD", s.dOff());
        tag.setFloat("GH", s.panelHeight());
        tag.setFloat("GT", s.tiltDeg());
        tag.setBoolean("GU", s.faceUp());
        ConsoleTheme t = s.theme();
        tag.setInteger("Theme", t.palette);
        tag.setInteger("TBg", t.background);
        tag.setInteger("TFace", t.face);
        tag.setInteger("TBezel", t.bezel);
        tag.setInteger("TAccent", t.accent);
        tag.setInteger("TDanger", t.danger);
        tag.setInteger("TText", t.text);
        tag.setInteger("TLampOn", t.lampOn);
        tag.setInteger("TLampOff", t.lampOff);

        NBTTagList list = new NBTTagList();
        for (ConsoleWidgetState w : s.widgets()) {
            NBTTagCompound c = new NBTTagCompound();
            c.setString("Type", w.type);
            c.setInteger("X", w.x);
            c.setInteger("Y", w.y);
            c.setInteger("W", w.w);
            c.setInteger("H", w.h);
            c.setInteger("Ch", w.channel);
            c.setInteger("V", w.value);
            c.setInteger("GM", w.gaugeMode);
            c.setString("Lb", w.label);
            c.setBoolean("Inv", w.invert);
            c.setInteger("SMin", w.scaleMin);
            c.setInteger("SMax", w.scaleMax);
            c.setInteger("Mode", w.mode);
            c.setInteger("Lock", w.interlock);
            list.appendTag(c);
        }
        tag.setTag("Widgets", list);

        NBTTagList chans = new NBTTagList();
        for (int i = 0; i < ConsoleSpec.CHANNELS; i++) {
            chans.appendTag(new NBTTagCompound());
            chans.getCompoundTagAt(i).setInteger("V", s.value(i));
        }
        tag.setTag("Chans", chans);
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        ConsolePanelState s = core.state();
        s.setSize(tag.getInteger("W"), tag.getInteger("H"));
        s.setGeometry(tag.getFloat("GA"), tag.getFloat("GB"), tag.getFloat("GC"), tag.getFloat("GD"),
                tag.getFloat("GH"), tag.getFloat("GT"), tag.getBoolean("GU"));
        ConsoleTheme t = s.theme();
        t.palette = tag.getInteger("Theme");
        t.background = tag.getInteger("TBg");
        t.face = tag.getInteger("TFace");
        t.bezel = tag.getInteger("TBezel");
        t.accent = tag.getInteger("TAccent");
        t.danger = tag.getInteger("TDanger");
        t.text = tag.getInteger("TText");
        t.lampOn = tag.getInteger("TLampOn");
        t.lampOff = tag.getInteger("TLampOff");

        s.widgets().clear();
        NBTTagList list = tag.getTagList("Widgets", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound c = list.getCompoundTagAt(i);
            ConsoleWidgetState w = new ConsoleWidgetState();
            w.type = c.getString("Type");
            if (w.type.isEmpty()) {
                continue;
            }
            w.x = c.getInteger("X");
            w.y = c.getInteger("Y");
            w.w = c.getInteger("W");
            w.h = c.getInteger("H");
            w.channel = c.getInteger("Ch");
            w.value = c.getInteger("V");
            w.gaugeMode = c.getInteger("GM");
            w.label = c.getString("Lb");
            w.invert = c.getBoolean("Inv");
            w.scaleMin = c.getInteger("SMin");
            w.scaleMax = c.getInteger("SMax");
            w.mode = c.getInteger("Mode");
            w.interlock = c.getInteger("Lock");
            s.widgets().add(w);
        }
        NBTTagList chans = tag.getTagList("Chans", 10);
        for (int i = 0; i < chans.tagCount() && i < ConsoleSpec.CHANNELS; i++) {
            s.setValueRaw(i, chans.getCompoundTagAt(i).getInteger("V"));
        }
        s.clampWidgets();
    }

    // ---------------------------------------------------------------- 同步

    /** 把状态推给附近的客户端 */
    public void syncToClients() {
        if (world == null || world.isRemote) {
            return;
        }
        ConsolePanelState s = core.state();
        boolean changed = false;
        for (int i = 0; i < ConsoleSpec.CHANNELS; i++) {
            if (lastSent[i] != s.value(i)) {
                lastSent[i] = s.value(i);
                changed = true;
            }
        }
        if (!changed) {
            return;
        }
        com.hbmzz.console.net.PacketConsoleSync.sendToTracking(this);
    }

    /**
     * 把附近的面板火把更新到当前通道值。
     * <p>
     * ★ 火把本身不做"找面板"这种重活：面板每 tick 扫一次 8 格内的火把，
     *   把值写进火把的方块状态里；火把发信号时直接读自己的状态，零开销。
     */
    public void updateTorches() {
        if (world == null || world.isRemote) {
            return;
        }
        int r = 8;
        BlockPos min = getPos().add(-r, -r, -r);
        BlockPos max = getPos().add(r, r, r);
        for (BlockPos p : BlockPos.getAllInBoxMutable(min, max)) {
            IBlockState st = world.getBlockState(p);
            Block b = st.getBlock();
            if (!(b instanceof com.hbmzz.console.block.BlockPanelTorch)) {
                continue;
            }
            // ★ 通道在火把的方块实体里（meta 只能 0..15，见 BlockPanelTorch）
            int ch = com.hbmzz.console.block.BlockPanelTorch.channelOf(world, p);
            int power = core.state().value(ch);
            if (st.getValue(com.hbmzz.console.block.BlockPanelTorch.POWER) != power) {
                world.setBlockState(p, st.withProperty(
                        com.hbmzz.console.block.BlockPanelTorch.POWER, Integer.valueOf(power)), 3);
                world.notifyNeighborsOfStateChange(p, b, false);
            }
        }
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(getPos(), 1, getUpdateTag());
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        NBTTagCompound tag = new NBTTagCompound();
        ConsolePanelState s = core.state();
        tag.setInteger("W", s.getWidth());
        tag.setInteger("H", s.getHeight());
        // 面板几何（照 CCP）
        tag.setFloat("GA", s.aOff());
        tag.setFloat("GB", s.bOff());
        tag.setFloat("GC", s.cOff());
        tag.setFloat("GD", s.dOff());
        tag.setFloat("GH", s.panelHeight());
        tag.setFloat("GT", s.tiltDeg());
        tag.setBoolean("GU", s.faceUp());
        ConsoleTheme t = s.theme();
        tag.setInteger("Theme", t.palette);
        tag.setInteger("TBg", t.background);
        tag.setInteger("TFace", t.face);
        tag.setInteger("TBezel", t.bezel);
        tag.setInteger("TAccent", t.accent);
        tag.setInteger("TDanger", t.danger);
        tag.setInteger("TText", t.text);
        tag.setInteger("TLampOn", t.lampOn);
        tag.setInteger("TLampOff", t.lampOff);
        NBTTagList list = new NBTTagList();
        for (ConsoleWidgetState w : s.widgets()) {
            NBTTagCompound c = new NBTTagCompound();
            c.setString("Type", w.type);
            c.setInteger("X", w.x);
            c.setInteger("Y", w.y);
            c.setInteger("W", w.w);
            c.setInteger("H", w.h);
            c.setInteger("Ch", w.channel);
            c.setInteger("V", w.value);
            c.setInteger("GM", w.gaugeMode);
            c.setString("Lb", w.label);
            c.setBoolean("Inv", w.invert);
            c.setInteger("SMin", w.scaleMin);
            c.setInteger("SMax", w.scaleMax);
            c.setInteger("Mode", w.mode);
            c.setInteger("Lock", w.interlock);
            list.appendTag(c);
        }
        tag.setTag("Widgets", list);
        NBTTagList chans = new NBTTagList();
        for (int i = 0; i < ConsoleSpec.CHANNELS; i++) {
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger("V", s.value(i));
            chans.appendTag(c);
        }
        tag.setTag("Chans", chans);
        return tag;
    }

    /** 斜板朝上还是朝下（渲染用） */
    public boolean faceUp() {
        IBlockState st = world == null ? null : world.getBlockState(getPos());
        if (st == null) {
            return true;
        }
        return st.getValue(com.hbmzz.console.block.BlockConsole.UP);
    }

    /** 供界面用：元件列表 */
    public List<ConsoleWidgetState> widgets() {
        return core.state().widgets();
    }
}
