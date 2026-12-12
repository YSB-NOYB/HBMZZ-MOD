# HBMZZ 6.0.0 交付文档

日期：2026-12-08
基线：git 仓库 `E:/dsh/work/hbmzz-git`（version 6.0.0），沿用纪念挂画的代码结构，做三项纯模组内部改动。本次不涉及外部系统、不改任何贴图文件。

## 发布公告

刚发布 HBMZZ 6.0.0，本次三项改动：

- 翻页：页数按已上传图片数量动态生成，传几张就是几页，逐页一一对应；不传图时回退到内置 11 张。图片放 `config/rsaudio/poster/`，一张一页，按文件名排序，几秒内自动重载。
- 音乐：潜行右键纪念挂画改为在已上传的多首音乐之间逐一切换播放（到末尾绕回第一首），不再只放内置那一首；音乐仍放 `config/rsaudio/audio/`。
- 介绍文字：本模组全部物品（rsaudio / hbmzz）的介绍末尾统一追加“——Flex金戈 著”。

## 一、翻页改为动态页数

问题：原来页数写死为 11（`BlockHuangPoster.PAGES`），上传的图片数量对不上页数。

改法：

- 新增 `com.rsaudio.PosterIndex`（双端共用）：扫描 `config/rsaudio/poster/` 下的 png/jpg，按文件名排序，一张 = 一页；目录为空时回退到内置 11 张。`pageCount()` 作为唯一页数来源。
- 新增 `com.rsaudio.client.PosterTextures`：用 `DynamicTexture` 把上传的图片加载成可绑定的纹理，并给出每张的宽高比；目录签名变化（新增/替换/删除图片）时自动重建纹理，无变化时不做事。
- `BlockHuangPoster.getPageCount()` 取代写死的 `PAGES` 作为翻页边界；`TileHuangPoster.setPage/nextPage/readFromNBT` 全部改用动态边界，避免换图后页码越界。
- `HuangPosterWorldRenderer` 去掉固定长度 `TEX[]`，画面纹理与宽高比改从 `PosterTextures` 按页取，拼大图的比例判断也跟着走实际图片宽高比。
- 介绍文字里的“一共十一张”改成动态数字（语言文件用 `%d` 占位，代码里替换）。
- `config/rsaudio/poster/把图片放这里.txt` 说明文件自动生成。

## 二、音乐改为多文件逐一切换

问题：原来潜行右键只播 jar 内置的一首 `huang_chant.ogg`。

改法（`HuangChantController`）：

- 曲目来自 `AudioLibrary`（`config/rsaudio/audio/` 下全部 .ogg，已由 `DynamicSoundPack` 接入声音系统）。
- 每次潜行右键 `trackIndex = (index + 1) % 曲目数`，切到下一首并播放；到末尾绕回第一首。
- 切歌前先 `stop()` 掉上一份，避免两首叠加；保留“方块被拆立刻停”“声音放完清引用”的原有逻辑。
- 目录里没有音频时回退到内置那一首，老行为不丢。

## 三、物品介绍统一署名

新增 `com.rsaudio.client.LoreSignature`，挂 `ItemTooltipEvent`，在本模组（`rsaudio` / `hbmzz`）全部物品的介绍末尾追加“——Flex金戈 著”。

- 用事件统一处理，覆盖语言文件里的 `desc` / `tooltip` 和代码里 `addInformation` 硬编码的行，也对以后新增的物品自动生效。
- 只署名本模组物品，不动原版或其它模组的物品。
- 追加前查重，避免同一 stack 多次刷新提示时重复署名。

## 构建与部署

- 构建：`./gradlew build`（JDK 8，`E:/jdk/jdk8u512-b09`），`BUILD SUCCESSFUL`。
- 产物：`build/libs/hbmzz-6.0.0.jar`（37 MB）。
- 已验证新增类与更新后的语言文件都打进 jar。
- 部署：`E:/pcl2/.minecraft/versions/DFC+RBMK 1.0.0/mods/hbmzz-6.0.0.jar`。
- 旧主包 `hbmzz-4.1.0.jar` 已备份并禁用（`.disabled-by-6.0.0`）。

## 注意事项

- 上传图片/音乐都走 config 目录，随整合包持久化，下次进游戏仍在。
- 换图后若未自动刷新，按 F3+T 重载资源即可。
- 图片按文件名排序，想固定顺序就按 `01.jpg`、`02.jpg` 编号。
- 本次未改动任何贴图文件；署名、翻页、音乐三项均为代码逻辑。
