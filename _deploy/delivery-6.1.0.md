# HBMZZ 6.1.0 交付说明

## 发布公告

刚发布 6.1.0：新增「枣糕」系列七种物品，补齐催吐、呕吐物判定、吐血与睡觉暴毙机制。全部为模组内部逻辑改动，未引入外部依赖，贴图由作者自行放置。

## 版本

- 版本：6.1.0
- 载体：`build/libs/hbmzz-6.1.0.jar`（37 MB）
- 部署：`E:\pcl2\.minecraft\versions\DFC+RBMK 1.0.0\mods\hbmzz-6.1.0.jar`
- 旧包 6.0.0 已重命名为 `.disabled-by-6.1.0`，未删除

## 贴图要求（16×16）

七种物品贴图统一 16×16，放到 `assets/hbmzz/textures/items/`，文件名：

| 物品 | 贴图文件名 | registry name |
|---|---|---|
| 枣糕 | `food_date_cake.png` | `hbmzz:food_date_cake` |
| 辐射枣糕 | `food_rad_date_cake.png` | `hbmzz:food_rad_date_cake` |
| 辐射牛奶 | `food_rad_milk.png` | `hbmzz:food_rad_milk` |
| 呕吐物 | `food_vomit.png` | `hbmzz:food_vomit` |
| 辐射呕吐物 | `food_rad_vomit.png` | `hbmzz:food_rad_vomit` |
| 呕吐物桶 | `food_vomit_bucket.png` | `hbmzz:food_vomit_bucket` |
| 放射性熔毁物 | `food_rad_meltdown.png` | `hbmzz:food_rad_meltdown` |

模型 JSON 已生成在 `assets/hbmzz/models/item/`，指向上述贴图，作者只需放 PNG。

## 功能实现

### 物品与食用效果

- 枣糕：10 点饱食度 + 30 秒生命恢复
- 辐射枣糕：5 点饱食度 + 20 秒辐射 + 5 秒中毒；配方 = 枣糕 + 铀235燃料块
- 辐射牛奶：5 点饱食度 + 30 秒辐射；配方 = 牛奶桶 + 铀235燃料块
- 呕吐物：恶心反胃 10 秒，不提供饱食度
- 辐射呕吐物：30 秒辐射 + 恶心反胃，不提供饱食度
- 呕吐物桶：催吐时消耗水桶接住，可饮用
- 放射性熔毁物：10 顿内吃过放射性物品时吐出，强辐射 + 恶心

辐射为原版药水等价实现（凋零 + 虚弱 + 缓慢），恶心反胃为原版 NAUSEA + HUNGER；替换真实 HBM 辐射系统只需改 `FoodEffects.radiation()` 一处。

### 进食历史与呕吐物判定

- 任何食物吃完都会记入玩家 NBT（`hbmzzMeals`），只留最近 10 顿，跨存档保留
- 催吐时读取这 10 顿：吃过放射性物品 → 吐放射性熔毁物；否则吐普通呕吐物
- 放射性物品识别：registry name 含 rad/meltdown/uranium/plutonium/fuel/rod/zircon/rbmk/pwr 等关键字（“美诺高斯”即锆诺克斯，归入 zircon）

### 催吐机制（N 键）

- 客户端按 N（边沿触发，按住只发一次）→ 发包 → 服务端判定
- 0.5 秒延迟（10 tick，世界时间）后生效：10 秒恶心 + 反胃，并清除辐射/中毒 debuff
- 背包有水桶则消耗一个，换成呕吐物桶（NBT 记录吐出物是否放射性）
- 吐出物塞回背包，满了掉地上

### 吐血后果

- 吃下辐射类物品有 25% 概率吐血：掉 2 颗心 + 红色粒子 + 聊天提示

### 睡觉暴毙

- 参考愚人节辐射床：当天吃下 ≥5 顿放射性食物，上床有 25% 概率直接暴毙
- 计数按游戏日（24000 tick）清零，写在 NBT

### 署名

- 本模组全部物品介绍末尾统一追加「——Flex金戈 著」（6.0.0 已实现的 LoreSignature，自动覆盖新物品）

## 改动文件

新增：
- `src/main/java/com/hbmzz/food/ItemJujubeFood.java`
- `src/main/java/com/hbmzz/food/FoodEffects.java`
- `src/main/java/com/hbmzz/food/ModFoods.java`
- `src/main/java/com/hbmzz/food/VomitHandler.java`
- `src/main/java/com/hbmzz/network/VomitMessage.java`
- `docs/delivery-6.1.0.md`

修改：
- `build.gradle`（版本 6.0.0 → 6.1.0）
- `src/main/java/com/hbmzz/ModContent.java`（声明并注册 7 种食物、配方）
- `src/main/java/com/hbmzz/HBMZZ.java`（注册 VomitHandler）
- `src/main/java/com/hbmzz/network/NetworkHandler.java`（注册 VomitMessage，id 39）
- `src/main/java/com/hbmzz/client/ClientProxy.java`（N 键绑定 + 模型表）
- `src/main/java/com/hbmzz/client/ClientEvents.java`（N 键发包）
- `assets/hbmzz/lang/zh_cn.lang`、`en_us.lang`（名称与说明）
- `assets/hbmzz/models/item/food_*.json`（7 个模型）

## 验证

- `./gradlew build`：BUILD SUCCESSFUL
- `tools/regcheck/check.py`：all 154 checks passed
- jar 内含全部新增类、语言与模型资源
