/*
 * HBMZZ - control panel and monitor extensions for HBM's Nuclear Tech.
 * Copyright (C) 2026 Yang Sibo (ysb-discowave)
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, version 3.
 */
package com.hbmzz.worldsave;

import com.hbmzz.HBMZZ;
import com.rsaudio.util.BlockStates;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.ChunkProviderServer;
import net.minecraftforge.common.DimensionManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 整个存档的方块快照 —— 地图还原器的核心数据。
 *
 * <h3>存什么</h3>
 * 遍历<strong>所有已加载维度</strong>的<strong>所有已加载区块</strong>，逐方块记录：
 * <ul>
 *   <li>非空气方块的绝对坐标 + 方块状态（文本形式，见 {@link BlockStates}）；</li>
 *   <li>每个方块实体的 {@code writeToNBT}（箱子里的东西、机器设置一起保留）。</li>
 * </ul>
 * 空气不存 —— 还原时先把范围内清成空气，再放非空气方块，结果与原样一致。
 *
 * <h3>为什么只覆盖已加载区块</h3>
 * 未加载区块在磁盘上本来就是原样、没人动过；只有玩家活动过的（已加载）区块才可能被
 * 挖掉/炸掉/改掉。快照 + 还原只针对这些区块，既满足"整个存档"的实际语义，又不会
 * 为了读全图几千个区块把服务器卡死或撑爆内存。还原时这些区块一定还加载着（还原器
 * 自己就在其中一个），所以可以一次性同步做完，不可打断。
 *
 * <h3>格式</h3>
 * gzip NBT：Palette(list&lt;string&gt;) + Dims(list&lt;{ dim, Chunks(list&lt;{ cx, cz, Pos(int[]), State(int[]), Tiles(list) }&gt;) }&gt;)。
 * 坐标/状态用 int 数组而不是逐条 compound，文件小、读写快。
 */
public final class WorldSnapshot {

    public static final int VERSION = 1;
    /** 硬上限：最多记录这么多非空气方块，防止超大存档把内存吃爆 */
    public static final int MAX_BLOCKS = 2_000_000;
    /** 硬上限：最多记录这么多方块实体 */
    public static final int MAX_TILES = 120_000;

    /** 文件名（放在存档根目录下） */
    public static final String FILE_NAME = "maprestorer_snapshot.nbt";

    /** 调色板：方块状态文本，下标 = State 数组里的值 */
    public final List<String> palette = new ArrayList<String>();
    private final Map<String, Integer> paletteIndex = new HashMap<String, Integer>();

    /** 每个维度一段 */
    public final List<Dim> dims = new ArrayList<Dim>();

    public int blockCount;
    public int tileCount;
    /** 拍快照/还原耗时（毫秒），给玩家反馈 */
    public long elapsedMs;
    /** 采集了多少个区块 */
    public int chunkCount;

    public static final class Dim {
        public int dim;
        public final List<ChunkData> chunks = new ArrayList<ChunkData>();
    }

    public static final class ChunkData {
        public int cx;
        public int cz;
        /** 每方块 3 个 int：绝对 x, y, z */
        public int[] pos = new int[0];
        /** 每方块 1 个 int：调色板下标 */
        public int[] state = new int[0];
        /** 方块实体 writeToNBT（含 x/y/z） */
        public final List<NBTTagCompound> tiles = new ArrayList<NBTTagCompound>();
    }

    private int paletteOf(String text) {
        Integer idx = paletteIndex.get(text);
        if (idx != null) {
            return idx;
        }
        int next = palette.size();
        palette.add(text);
        paletteIndex.put(text, next);
        return next;
    }

    // ---------------------------------------------------------------- 采集

    /**
     * 拍下当前整个存档的快照。返回 null 表示失败（error 里写原因通过 {@link #lastError}）。
     */
    public static WorldSnapshot capture() {
        WorldSnapshot snap = new WorldSnapshot();
        long t0 = System.currentTimeMillis();
        try {
            for (World world : DimensionManager.getWorlds()) {
                if (world == null) {
                    continue;
                }
                Dim d = new Dim();
                d.dim = world.provider.getDimension();
                for (Chunk chunk : loadedChunks(world)) {
                    if (chunk == null) {
                        continue;
                    }
                    ChunkData cd = new ChunkData();
                    cd.cx = chunk.x;
                    cd.cz = chunk.z;
                    int bx = chunk.x << 4;
                    int bz = chunk.z << 4;
                    List<Integer> px = new ArrayList<Integer>();
                    List<Integer> py = new ArrayList<Integer>();
                    List<Integer> pz = new ArrayList<Integer>();
                    List<Integer> st = new ArrayList<Integer>();
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            for (int y = 0; y < 256; y++) {
                                IBlockState state = chunk.getBlockState(x, y, z);
                                if (state == null || state.getBlock() == Blocks.AIR) {
                                    continue;
                                }
                                if (snap.blockCount >= MAX_BLOCKS) {
                                    snap.lastError = "方块数超过上限 " + MAX_BLOCKS + "，快照未保存";
                                    return null;
                                }
                                px.add(bx + x);
                                py.add(y);
                                pz.add(bz + z);
                                st.add(snap.paletteOf(BlockStates.encode(state)));
                                snap.blockCount++;
                            }
                        }
                    }
                    int n = px.size();
                    cd.pos = new int[n * 3];
                    cd.state = new int[n];
                    for (int i = 0; i < n; i++) {
                        cd.pos[i * 3] = px.get(i);
                        cd.pos[i * 3 + 1] = py.get(i);
                        cd.pos[i * 3 + 2] = pz.get(i);
                        cd.state[i] = st.get(i);
                    }
                    for (Map.Entry<BlockPos, TileEntity> e : chunk.getTileEntityMap().entrySet()) {
                        TileEntity te = e.getValue();
                        if (te == null || te.isInvalid()) {
                            continue;
                        }
                        if (snap.tileCount >= MAX_TILES) {
                            break;
                        }
                        NBTTagCompound tag = new NBTTagCompound();
                        try {
                            te.writeToNBT(tag);
                        } catch (Throwable ignored) {
                            continue;
                        }
                        cd.tiles.add(tag);
                        snap.tileCount++;
                    }
                    d.chunks.add(cd);
                    snap.chunkCount++;
                }
                if (!d.chunks.isEmpty()) {
                    snap.dims.add(d);
                }
            }
        } catch (Throwable t) {
            snap.lastError = "采集失败：" + t;
            HBMZZ.logger.warn("[地图还原器] 拍快照出错：" + t);
            return null;
        }
        snap.elapsedMs = System.currentTimeMillis() - t0;
        return snap;
    }

    /** 采集失败原因（仅 capture 返回 null 时有效） */
    public transient String lastError;

    private static List<Chunk> loadedChunks(World world) {
        List<Chunk> out = new ArrayList<Chunk>();
        if (world.getChunkProvider() instanceof ChunkProviderServer) {
            out.addAll(((ChunkProviderServer) world.getChunkProvider()).getLoadedChunks());
        }
        return out;
    }

    // ---------------------------------------------------------------- 还原

    /**
     * 把快照还原到当前存档。返回被还原的非空气方块数；出错返回 -1。
     * <p>严格同步：先把快照涉及的每个区块清成空气，再放回所有非空气方块，最后恢复方块实体。
     * 全程在主线程一次做完，中途不接受其它触发（由地图还原器 TE 的全局闸门保证）。</p>
     */
    public int restore() {
        long t0 = System.currentTimeMillis();
        int placed = 0;
        // 改过的区块要重发给客户端，否则玩家看到的还是旧画面（chunk.setBlockState 不通知客户端）
        List<Chunk> touched = new ArrayList<Chunk>();
        try {
            IBlockState[] decoded = new IBlockState[palette.size()];
            for (int i = 0; i < palette.size(); i++) {
                decoded[i] = BlockStates.decode(palette.get(i));
                if (decoded[i] == null) {
                    decoded[i] = Blocks.STONE.getDefaultState();
                }
            }
            for (Dim d : dims) {
                World world = DimensionManager.getWorld(d.dim);
                if (world == null || world.isRemote) {
                    continue;
                }
                for (ChunkData cd : d.chunks) {
                    Chunk chunk = loadedChunk(world, cd.cx, cd.cz);
                    if (chunk == null) {
                        continue;
                    }
                    // ① 清成空气：把整个区块的地面段清空（0..255）
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            for (int y = 0; y < 256; y++) {
                                chunk.setBlockState(new BlockPos((cd.cx << 4) + x, y, (cd.cz << 4) + z),
                                        Blocks.AIR.getDefaultState());
                            }
                        }
                    }
                    // ② 放回非空气方块
                    for (int i = 0; i < cd.state.length; i++) {
                        int idx = cd.state[i];
                        IBlockState state = idx >= 0 && idx < decoded.length ? decoded[idx] : null;
                        if (state != null) {
                            chunk.setBlockState(new BlockPos(cd.pos[i * 3], cd.pos[i * 3 + 1], cd.pos[i * 3 + 2]),
                                    state);
                            placed++;
                        }
                    }
                    // ③ 恢复方块实体（去掉旧 TE，按快照写回）
                    for (NBTTagCompound tag : cd.tiles) {
                        int tx = tag.getInteger("x");
                        int ty = tag.getInteger("y");
                        int tz = tag.getInteger("z");
                        BlockPos p = new BlockPos(tx, ty, tz);
                        TileEntity te = world.getTileEntity(p);
                        if (te != null) {
                            try {
                                te.readFromNBT(tag);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    chunk.setModified(true);
                    touched.add(chunk);
                }
                // 同步客户端：只把本维度改过的整块发给本维度的在线玩家（16 段全发）。
                // 必须按维度隔离 —— SPacketChunkData 不带维度号，跨维度发会让玩家
                // 把下界的 (0,0) 当成主世界的 (0,0)。
                if (!touched.isEmpty()) {
                    SPacketChunkData[] packets = new SPacketChunkData[touched.size()];
                    for (int i = 0; i < touched.size(); i++) {
                        packets[i] = new SPacketChunkData(touched.get(i), 65535);
                    }
                    for (EntityPlayer p : world.playerEntities) {
                        if (p instanceof EntityPlayerMP) {
                            for (SPacketChunkData pkt : packets) {
                                ((EntityPlayerMP) p).connection.sendPacket(pkt);
                            }
                        }
                    }
                    touched.clear();
                }
            }
        } catch (Throwable t) {
            HBMZZ.logger.warn("[地图还原器] 还原出错：" + t);
            return -1;
        }
        elapsedMs = System.currentTimeMillis() - t0;
        return placed;
    }

    private static Chunk loadedChunk(World world, int cx, int cz) {
        try {
            net.minecraft.world.chunk.IChunkProvider cp = world.getChunkProvider();
            if (cp instanceof ChunkProviderServer) {
                return ((ChunkProviderServer) cp).getLoadedChunk(cx, cz);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ---------------------------------------------------------------- NBT / 文件

    public NBTTagCompound toNBT() {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("Version", VERSION);
        root.setInteger("BlockCount", blockCount);
        root.setInteger("TileCount", tileCount);
        root.setInteger("ChunkCount", chunkCount);
        NBTTagList pal = new NBTTagList();
        for (String s : palette) {
            pal.appendTag(new NBTTagString(s));
        }
        root.setTag("Palette", pal);
        NBTTagList dimsTag = new NBTTagList();
        for (Dim d : dims) {
            NBTTagCompound dd = new NBTTagCompound();
            dd.setInteger("Dim", d.dim);
            NBTTagList chunksTag = new NBTTagList();
            for (ChunkData cd : d.chunks) {
                NBTTagCompound cc = new NBTTagCompound();
                cc.setInteger("cx", cd.cx);
                cc.setInteger("cz", cd.cz);
                cc.setIntArray("Pos", cd.pos);
                cc.setIntArray("State", cd.state);
                NBTTagList tilesTag = new NBTTagList();
                for (NBTTagCompound t : cd.tiles) {
                    tilesTag.appendTag(t);
                }
                cc.setTag("Tiles", tilesTag);
                chunksTag.appendTag(cc);
            }
            dd.setTag("Chunks", chunksTag);
            dimsTag.appendTag(dd);
        }
        root.setTag("Dims", dimsTag);
        return root;
    }

    public static WorldSnapshot fromNBT(NBTTagCompound root) {
        WorldSnapshot snap = new WorldSnapshot();
        int ver = root.getInteger("Version");
        if (ver != VERSION) {
            return null;
        }
        snap.blockCount = root.getInteger("BlockCount");
        snap.tileCount = root.getInteger("TileCount");
        snap.chunkCount = root.getInteger("ChunkCount");
        NBTTagList pal = root.getTagList("Palette", 8);
        for (int i = 0; i < pal.tagCount(); i++) {
            String s = pal.getStringTagAt(i);
            snap.palette.add(s);
            snap.paletteIndex.put(s, i);
        }
        NBTTagList dimsTag = root.getTagList("Dims", 10);
        for (int i = 0; i < dimsTag.tagCount(); i++) {
            NBTTagCompound dd = dimsTag.getCompoundTagAt(i);
            Dim d = new Dim();
            d.dim = dd.getInteger("Dim");
            NBTTagList chunksTag = dd.getTagList("Chunks", 10);
            for (int j = 0; j < chunksTag.tagCount(); j++) {
                NBTTagCompound cc = chunksTag.getCompoundTagAt(j);
                ChunkData cd = new ChunkData();
                cd.cx = cc.getInteger("cx");
                cd.cz = cc.getInteger("cz");
                cd.pos = cc.getIntArray("Pos");
                cd.state = cc.getIntArray("State");
                NBTTagList tilesTag = cc.getTagList("Tiles", 10);
                for (int k = 0; k < tilesTag.tagCount(); k++) {
                    cd.tiles.add(tilesTag.getCompoundTagAt(k));
                }
                d.chunks.add(cd);
            }
            snap.dims.add(d);
        }
        return snap;
    }

    /** 快照文件放在存档根目录下（跟存档走，换存档互不干扰） */
    public static File fileOf(World world) {
        if (world == null || world.getSaveHandler() == null) {
            return null;
        }
        return new File(world.getSaveHandler().getWorldDirectory(), FILE_NAME);
    }

    public static void save(World world, WorldSnapshot snap) {
        File file = fileOf(world);
        if (file == null) {
            return;
        }
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(file);
            CompressedStreamTools.writeCompressed(snap.toNBT(), out);
        } catch (Throwable t) {
            HBMZZ.logger.warn("[地图还原器] 保存快照失败：" + t);
        } finally {
            if (out != null) {
                try { out.close(); } catch (Throwable ignored) {}
            }
        }
    }

    public static WorldSnapshot load(World world) {
        File file = fileOf(world);
        if (file == null || !file.isFile()) {
            return null;
        }
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            return fromNBT(CompressedStreamTools.readCompressed(in));
        } catch (Throwable t) {
            HBMZZ.logger.warn("[地图还原器] 读取快照失败：" + t);
            return null;
        } finally {
            if (in != null) {
                try { in.close(); } catch (Throwable ignored) {}
            }
        }
    }
}
