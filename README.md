# 简易 NBT 编辑器（Easy NBT Editor）

面向 **Minecraft 基岩版安卓端** 的离线存档编辑器，定位类似 Blocktopograph（BTR），把复杂的 NBT 树变成「可视化格子 + 点击修改 + 一键预设」的傻瓜式操作，同时内置原版 BTR 风格的**原始 NBT 编辑模式**供高级用户自选。

GitHub 仓库：[JiongCube/easy-nbt-editor](https://github.com/JiongCube/easy-nbt-editor)

> **无作弊**：不注入游戏进程，不使用命令、Add-on、Script API 或联机作弊；只直接读写本地存档的 LevelDB 数据，与 BTR 一样属于离线存档编辑工具。

## 功能

### 可视化 UI 模式
- **背包可视化**：36 格背包（含快捷栏）、27 格末影箱、4 格盔甲、副手，点击格子即可编辑。
- **原版图标**：背包格与物品选择器直接显示 Minecraft 原版物品/方块像素纹理（48×48 最近邻放大），附魔物品带紫色描边、数量角标仿原版背包。
- **物品编辑**：2109 种基岩版物品中英文搜索、数量（1–127）、数据值、自定义名称与 Lore。
- **附魔编辑**：完整 0–41 基岩版附魔表，按物品类型自动筛选兼容附魔；可逐项改等级、一键填满兼容附魔、一键 32K（需显式允许超限）。
- **一键预设**：内置 17 个预设（原版满配、32K、剑/工具/弓/弩/三叉戟/考古/重锤/矛/钓鱼、不可破坏、死亡不掉落、锁定槽位/解锁等），支持从当前物品保存自定义预设并导入导出 JSON。
- **其它属性**：不可破坏、死亡不掉落、槽位锁定模式、工具耐久损耗、铁砧修复费用。
- **玩家字段**：生命值、经验等级/进度、游戏模式、氧气、选中快捷栏、无敌、坐标，写回时保留原 NBT 类型。
- **多玩家编辑**：可切换 `~local_player`、`player_<uuid>`、`player_server_<uuid>` 分别编辑背包与玩家字段；切换时自动保留未写回的编辑。
- **实体与方块实体**：扫描玩家周围区块的实体（怪物、掉落物等）与方块实体（箱子、熔炉等），点击条目进入可编辑 NBT 树并写回对应区块。
- **可编辑原始 NBT 树**：展开 compound/list、编辑叶子值并保留原类型、添加/删除节点；覆盖玩家 NBT、实体、方块实体。

### 世界地图与 3D 视图
- **2D 俯视图**：卫星图、高度图、生物群系图、洞穴图、史莱姆区块图；主世界/下界/末地切换；拖拽平移、缩放、玩家位置标记。
- **地图点击查询**：点击任意位置显示方块坐标、高度、方块名、生物群系与史莱姆区块判定，并可一键传送玩家到此。
- **3D 等距体素视图**：使用原版方块纹理渲染顶面与侧面，支持 90° 旋转、缩放与拖拽平移；采用按区块列数据 LRU 缓存、距离 LOD（1×/2×/4× 降采样）与渐进式分块异步加载，先出近景再逐步补全远景，避免卡顿。
- **水平 / 垂直截面预览**：水平 Y 层切片及沿 X / Z 的固定垂直剖面，高度滑块、视野跨度调节，点击像素查询该处方块与生物群系并一键传送。
- **导出地图截图**：保存当前视图（2D / 3D / 截面）为 PNG。

### 世界工具（BTR 功能集）
- **传送与出生点**：坐标传送、传送到出生点、把当前坐标设为世界出生点（`level.dat` 的 `SpawnX/Y/Z`）。
- **区域方块编辑**：按选区（X/Y/Z 范围，可跨区块）查找替换方块或填充方块。
- **区块重置 / 删除**：删除指定区块全部 LevelDB 记录，下次进入游戏由原版重新生成。
- **创建超平坦世界**：自定义方块层（从下到上）、层数与生物群系 ID，一键设置 `Generator=2` 与 `FlatWorldLayers` 并重建地形。
- **结构工具（3D 框选 / 复制 / 粘贴）**：精确到方块的立体选区（地图点选 X/Z 角点 + 输入 Y 范围），复制包含**容器、命令方块等方块实体数据**，可选是否包含**生物/实体**；粘贴到任意坐标（可跨维度）；结构文件导入导出（与基岩版 `.mcstructure` 兼容，额外保留方块实体与实体）；整区块列复制。
- **导出 NBT / SNBT**：导出当前玩家 NBT 二进制文件或 SNBT 文本。

### 原版 BTR 无 UI 模式
- 顶部一键切换「BTR 原始模式」：直接列出 `level.dat`、`~local_player`、`player_*`、实体/方块实体/计划刻等 LevelDB 记录，无可视化抽象，点击条目直接编辑原始 NBT 标签并写回对应键。

### 全量原版图标库
- 内置 **8270 个**从 Mojang `bedrock-samples` 资源包提取的原版纹理图标（32×32 PNG），首页「图标库」可按分类与关键词搜索浏览。

### 存档访问与安全
- **安全写回**：所有编辑在应用私有工作副本上完成；保存前自动生成编辑前快照备份，可导出 ZIP；写回仅覆盖/新增 LevelDB 数据文件。
- **备份一键恢复 / ZIP 导入**：可将任意备份直接覆盖恢复回原存档，恢复前自动创建保护快照；支持从导出的 ZIP 导入备份。
- **中英双语**：首页与关于页可切换「跟随系统 / 简体中文 / English」，界面文案实时生效。
- **撤销**：最多 20 步背包/玩家编辑历史。

## 存档访问方式

| 方式 | 权限要求 | 适用情况 |
|---|---|---|
| Shizuku（推荐） | 安装 Shizuku 并授权，无需 root | 直接读取 `Android/data/com.mojang.minecraftpe/files/games/com.mojang/minecraftWorlds` |
| 系统文件选择器（SAF） | 无额外权限 | 选中 `minecraftWorlds` 或单个世界目录 |
| 共享存储路径 | 可读取该目录 | 把存档复制到 `Download` 等共享目录后输入完整路径 |

**三种方式都不需要 root。** 应用刻意不申请 `INTERNET` 权限。

## 使用步骤

1. **完全退出 Minecraft**（包括后台），避免 LevelDB 被占用。
2. 打开本应用，按上表选择一种方式授权/定位存档。
3. 点击世界进入「背包」页，点击任意格子修改物品、数量、附魔或套用预设；可用顶栏按钮进入地图、实体、世界工具或 BTR 原始模式。
4. 点击右上角保存图标。应用先生成编辑前备份，再把修改写回原存档。
5. 重新进入游戏查看结果；如需回退，可在「备份」页导出 ZIP。

## 构建

需要 JDK 17+、Android SDK（compileSdk 36 / build-tools 36+）。

```bash
./gradlew :core:test :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`（已用 debug 密钥签名，可直接安装）

构建**已签名 release**（可直接安装；`release.keystore` 与 `keystore.properties` 不会入库）：

```bash
keytool -genkeypair -keystore release.keystore -alias easynbt \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass <你的密码> -keypass <你的密码> \
  -dname "CN=Easy NBT Editor, OU=dev, O=EasyNBT, C=CN"

# 写入 keystore.properties（格式见下，勿提交到仓库）
cat > keystore.properties <<'EOF'
storeFile=release.keystore
storePassword=<你的密码>
keyAlias=easynbt
keyPassword=<你的密码>
EOF

./gradlew :app:assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

项目结构：

```text
leveldb-java/   内置纯 Java MCPE LevelDB（支持 ZLIB_RAW，无 native .so）
core/           Bedrock 小端 NBT 编解码、chunk/subchunk 读写、区块编辑、超平坦配置与领域模型测试
app/            Jetpack Compose 界面、2D/3D 地图渲染、Shizuku/SAF/共享目录访问层、备份与资产
tools/          物品目录、方块调色板、原版图标生成脚本
```

## 安全说明

- 编辑前请自行备份重要世界；本软件按「原样」提供，不附带任何担保。
- 建议仅编辑单人离线世界；Realms 或联机世界请先手动复制完整备份。
- 默认把附魔等级限制在原版上限；`32767`（32K）等超限数值需要主动打开「允许超限」开关。
- 修改 NBT 时保留原有数值标签类型（Byte/Short/Int），不删除未知字段，以降低存档损坏风险。
- 区块重置/删除、超平坦转换会移除现有地形数据，操作前请确认已备份。

## 数据来源与许可

本项目以 **Apache License 2.0** 开源，详见 [LICENSE](LICENSE) 与 [NOTICE.md](NOTICE.md)。

- 物品 ID：`PrismarineJS/minecraft-data`（Bedrock 1.26.70，MIT）
- 物品/方块/生物群系中英文名：`Mojang/bedrock-samples` 的 `zh_CN.lang` / `en_US.lang`
- 原版纹理与图标：`Mojang/bedrock-samples` 资源包（MIT，经 `tools/gen_icons.py`、`tools/gen_blocks.py`、`tools/gen_all_icons.py` 提取）
- LevelDB：`HiveGamesOSS/leveldb-mcpe-java`（Apache-2.0，已内置并移除 JNI Snappy 分支）
- 文件访问：`RikkaApps/Shizuku`（Apache-2.0）

> 本项目不是 Mojang 或 Microsoft 的官方产品，与 Minecraft 商标无关联。

## 路线图

- [x] Bedrock NBT 编解码与真实存档往返测试
- [x] 纯 Java LevelDB 读写与工作副本隔离
- [x] 背包/盔甲/副手/末影箱可视化编辑
- [x] 附魔表、属性开关与一键预设
- [x] 备份快照与 ZIP 导出
- [x] 物品原版像素图标与全量原版图标库（8270 项）
- [x] 多玩家键切换编辑
- [x] 实体/方块实体列表与可编辑原始 NBT 树
- [x] 2D 俯视图（5 种图层）与点击查询/传送
- [x] 3D 等距原版纹理体素视图
- [x] 区域方块替换/填充、区块重置、传送/出生点、超平坦世界
- [x] BTR 原始（无 UI）模式切换
- [x] 中英双语界面切换
- [x] 备份一键恢复到原存档与 ZIP 导入
- [x] 水平/垂直截面预览与 LOD 分块异步 3D 加载
- [x] HTML 交互地图导出（悬停查看坐标/方块/高度）
- [x] 结构（.mcstructure）NBT 导入导出
- [x] 资源包自定义纹理（覆盖内置原版纹理）
- [x] 3D 框选结构复制 / 粘贴（含容器、命令方块等方块实体数据，可选生物）
- [x] 整区块列复制

### 后续可拓展
- [ ] 结构放置时的旋转 / 镜像变换
- [ ] 更多语言支持（中英之外）
