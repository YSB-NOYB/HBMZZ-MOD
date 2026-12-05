package com.rsaudio.client;

import com.rsaudio.RsAudio;
import com.rsaudio.entity.EntityTrain;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端自检命令：{@code /hbmzz traindiag}
 *
 * <p>★ 这条命令是为了把"看得见的 / 碰得到的 / 摸得着的"三件事<b>一次说清楚</b>：
 * <ul>
 *   <li>渲染器这一 tick 有没有跑（帧数在不在涨）；</li>
 *   <li>客户端拿到车厢位姿了没有（cars / 位姿数）；</li>
 *   <li>相位是不是停站（门该开）；</li>
 *   <li>玩家的身体跟车厢的碰撞箱有没有交叠（撞不撞得到）；</li>
 *   <li>人算不算在车厢里（在不在车上）；</li>
 *   <li>顺便截一张图（存到 screenshots 目录）。</li>
 * </ul>
 * 以前这些只能靠猜；现在一条命令出一份报告。
 */
public class TrainDiagCommand extends CommandBase {

    @Override
    public String getName() {
        return "traindiag";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/traindiag";
    }

    @Override
    public List<String> getAliases() {
        return java.util.Collections.emptyList();
    }

    @Override
    public boolean checkPermission(net.minecraft.server.MinecraftServer server, ICommandSender sender) {
        return true;
    }

    @Override
    public List<String> getTabCompletions(net.minecraft.server.MinecraftServer server,
                                          ICommandSender sender, String[] args,
                                          net.minecraft.util.math.BlockPos pos) {
        return java.util.Collections.emptyList();
    }

    @Override
    public boolean isUsernameIndex(String[] args, int index) {
        return false;
    }

    @Override
    public int compareTo(ICommand other) {
        return 0;
    }

    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public void execute(net.minecraft.server.MinecraftServer server, ICommandSender sender, String[] args) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.world == null) {
            sender.sendMessage(new TextComponentString("没有世界"));
            return;
        }
        EntityPlayer player = mc.player;
        EntityTrain nearest = null;
        double best = Double.MAX_VALUE;
        for (Entity e : mc.world.loadedEntityList) {
            if (!(e instanceof EntityTrain)) {
                continue;
            }
            double d = e.getDistanceSq(player);
            if (d < best) {
                best = d;
                nearest = (EntityTrain) e;
            }
        }
        if (nearest == null) {
            sender.sendMessage(new TextComponentString("附近没有列车"));
            return;
        }
        EntityTrain train = nearest;
        int[] st = ClientTrainState.get(train.getEntityId());
        float[] poses = ClientTrainState.poses(train.getEntityId());
        int phase = st == null ? -1 : ClientTrainState.phase(st);
        int cars = st == null ? -1 : ClientTrainState.cars(st);
        float ajar = com.rsaudio.train.TrainGeometry.doorAjar(phase,
                st != null && ClientTrainState.manualDoor(st));

        StringBuilder sb = new StringBuilder();
        sb.append("§e列车自检 §7#").append(train.getEntityId())
                .append(" 距离 ").append(String.format("%.1f", Math.sqrt(best)));
        sb.append(" §7渲染帧 ").append(TrainDebug.renderFrames);
        sb.append(" §7读数 ").append(st == null ? "§c无" : "有");
        sb.append(" §7车厢数 ").append(cars);
        sb.append(" §7位姿 ").append(poses == null ? 0 : poses.length / 4);
        sb.append(" §7相位 ").append(phase);
        sb.append(" §7门开度 ").append(String.format("%.2f", ajar));
        sb.append(" §7门洞 ").append(train.isDoorOpen() ? "§a开" : "§c关");
        sb.append(" §7在车内 ").append(train.isInsideCabin(player) ? "§a是" : "§c否");
        sender.sendMessage(new TextComponentString(sb.toString()));

        // 玩家的身体跟车厢的碰撞面有没有交叠
        AxisAlignedBB pb = player.getEntityBoundingBox();
        double[][] frames = train.carFrames();
        sb.setLength(0);
        sb.append("§7玩家 AABB ").append(pb);
        sb.append(" §7车厢中心");
        for (int i = 1; i < frames.length; i++) {
            double[] f = frames[i];
            if (f == null) {
                continue;
            }
            sb.append(" #").append(i).append(String.format("(%.1f,%.1f,%.1f)", f[0], f[1], f[2]));
        }
        sender.sendMessage(new TextComponentString(sb.toString()));

        // 截图（存到 screenshots 目录，文件名带时间戳）
        try {
            java.io.File dir = new java.io.File(mc.mcDataDir, "screenshots");
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new java.io.IOException("建不出 screenshots 目录");
            }
            java.io.File out = new java.io.File(dir, "traindiag-"
                    + new java.text.SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new java.util.Date())
                    + ".png");
            ITextComponent res = ScreenShotHelper.saveScreenshot(out,
                    mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            sender.sendMessage(new TextComponentString("§7截图: " + res.getUnformattedText()));
        } catch (Throwable t) {
            sender.sendMessage(new TextComponentString("§c截图失败: " + t));
        }
        RsAudio.log("[列车自检] #%d 玩家 %s 相位 %d 门开度 %.2f 在车内 %s 渲染帧 %d",
                Integer.valueOf(train.getEntityId()), player.getName(),
                Integer.valueOf(phase), Float.valueOf(ajar),
                Boolean.valueOf(train.isInsideCabin(player)), Long.valueOf(TrainDebug.renderFrames));
    }

}
