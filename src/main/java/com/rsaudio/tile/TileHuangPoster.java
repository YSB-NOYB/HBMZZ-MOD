package com.rsaudio.tile;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

/**
 * 纪念挂画的方块实体 —— 存当前第几页，以及每一页可选的自定义图片文件名。
 *
 * <h3>为什么页码不能放方块状态</h3>
 * 最初页码是 blockstate 里的 VARIANT（4 页 × 4 朝向 = 16 种，正好塞满 1.12.2
 * 的 4 位 meta）。现在画面加到 11 张，11 × 4 = 44 种状态，meta 装不下 ——
 * 再往 blockstate 里加就会在启动时 ArrayIndexOutOfBounds（本项目在巨型管道
 * 上吃过一次）。所以页码挪进这里，跟着 NBT 存档 + getUpdateTag 同步。
 *
 * <h3>自定义图片怎么同步</h3>
 * 只同步<strong>文件名</strong>，不同步图片字节。玩家把图片放进
 * {@code config/rsaudio/poster/}，斧头潜行右键选一张绑到当前页；服务端把文件名
 * 写进 NBT 并随更新包发给所有客户端，每个客户端自己从本机同目录读同名文件、
 * 生成 DynamicTexture。这样省带宽，又让"多人同步显示"天然成立（同一份 config
 * 文件夹拷过去即可）。客户端缺这个文件时会安全回退到内置画面。
 */
public class TileHuangPoster extends TileEntity {

    /** 当前第几页，0..BlockHuangPoster.PAGES-1 */
    private int page;

    /** 每页绑定的自定义图片文件名（相对 config/rsaudio/poster/）。null = 该页用内置画面。 */
    private final String[] custom = new String[com.rsaudio.block.BlockHuangPoster.PAGES];

    public int getPage() {
        return page;
    }

    /** 只接受合法页码，越界会自动折回 0（存档被外部改过时兜底） */
    public void setPage(int p) {
        int max = com.rsaudio.block.BlockHuangPoster.getPageCount() - 1;
        this.page = (p < 0 || p > max) ? 0 : p;
    }

    /** 翻到下一页，返回新的页码 */
    public int nextPage() {
        setPage(page + 1 >= com.rsaudio.block.BlockHuangPoster.getPageCount() ? 0 : page + 1);
        return page;
    }

    /** 取某页绑定的自定义图片文件名；没有则返回 null */
    public String getCustom(int p) {
        if (p < 0 || p >= custom.length) {
            return null;
        }
        String s = custom[p];
        return s == null || s.isEmpty() ? null : s;
    }

    /** 当前页绑定的自定义图片文件名 */
    public String getCustom() {
        return getCustom(page);
    }

    /**
     * 绑定一张自定义图片到指定页。传 null / 空串 = 取消绑定、恢复内置画面。
     * 只保存文件名，去掉路径分隔符，防止存档里的路径穿越到别处。
     */
    public void setCustom(int p, String fileName) {
        if (p < 0 || p >= custom.length) {
            return;
        }
        if (fileName == null) {
            custom[p] = null;
            return;
        }
        String safe = fileName.replace('\\', '/');
        int slash = safe.lastIndexOf('/');
        if (slash >= 0) {
            safe = safe.substring(slash + 1);
        }
        safe = safe.trim();
        custom[p] = safe.isEmpty() ? null : safe;
    }

    /** 服务端改完页码/图片后调这个，把新状态推给所有正在看这块画的客户端 */
    public void syncToClient() {
        if (world != null && !world.isRemote) {
            net.minecraft.block.state.IBlockState state = world.getBlockState(pos);
            world.notifyBlockUpdate(pos, state, state, 3);
            markDirty();
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound compound) {
        super.readFromNBT(compound);
        this.page = compound.hasKey("PosterPage") ? compound.getInteger("PosterPage") : 0;
        int max = com.rsaudio.block.BlockHuangPoster.getPageCount() - 1;
        if (this.page < 0 || this.page > max) {
            this.page = 0;
        }
        NBTTagCompound customs = compound.getCompoundTag("PosterCustom");
        for (int i = 0; i < custom.length; i++) {
            String key = "p" + i;
            custom[i] = customs.hasKey(key) ? customs.getString(key) : null;
            if (custom[i] != null && custom[i].isEmpty()) {
                custom[i] = null;
            }
        }
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound compound) {
        super.writeToNBT(compound);
        compound.setInteger("PosterPage", this.page);
        NBTTagCompound customs = new NBTTagCompound();
        for (int i = 0; i < custom.length; i++) {
            if (custom[i] != null && !custom[i].isEmpty()) {
                customs.setString("p" + i, custom[i]);
            }
        }
        compound.setTag("PosterCustom", customs);
        return compound;
    }

    @Override
    public NBTTagCompound getUpdateTag() {
        // 更新包带全量状态：页码 + 全部自定义文件名。客户端按文件名自己去读图。
        return writeToNBT(new NBTTagCompound());
    }

    @Override
    public void handleUpdateTag(NBTTagCompound tag) {
        // 走同一套 NBT 解析，避免更新包和存档两份逻辑日后改一处忘一处。
        readFromNBT(tag);
    }

    @Override
    public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 1, getUpdateTag());
    }

    @Override
    public void onDataPacket(NetworkManager net, SPacketUpdateTileEntity pkt) {
        handleUpdateTag(pkt.getNbtCompound());
    }
}
