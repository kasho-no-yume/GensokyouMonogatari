# 幻想建筑块制作与预览

## 机关方块准则

**所有结构的机关方块必须按地标和功能独立设计，严禁直接复用常规幻想建筑块。** 只把普通灯、地砖、书架换色，或仅靠坐标、粒子、提示文字赋予它们机关含义，均不合格。普通建筑块用于外壳、支架和装饰照明；门印、操作面、读数与线索、危险与通行标记、会变化的机关构件、机关奖励匣使用专属方块。

![三处地标的机关纹样与读数示例，颜色取自图纸](landmark-mechanisms.png)

- **先认出用途，再读颜色。** 每种功能有独立注册 ID、方块状态、模型、16×16 纹样和双语名称。可共用几何、物性或基类。门印与操作点用明确边框、中心图案；读数与危险提示用刻线、箭纹、叉纹等，颜色辅助表达题目或状态。关掉粒子、拿掉 HUD，仍应能与周围建筑区分。
- **方块本身不可挖掘。** 采用 `strength(-1.0F, 3_600_000.0F)`、`PushReaction.BLOCK`、`noLootTable()`，覆盖开合、换档、浮标移动及动态生成的每种状态。可用 `LandmarkBlocks.solid` 或自行定义等效属性；区域保护是额外一层。
- **图纸、交互与染色一致。** 图纸用完整 `gensokyou:<id>`，生成 NBT 和色表后核对所有门印正反面和操作位。GLC2 直接写完整 ID，GLC3 自定义染色使用 `encode_glc3(..., tint_qualified=True)`。客户端与服务端按站点、位置和预期的具体方块校验；运行时只在专属状态间切换。实测持物、空手、错块拒绝、重载和生存破坏。

| 结构 | 操作识别 | 读数与通行识别 |
|---|---|---|
| [永远亭](../design/eternity-palace/README.md) `eientei_*` | 弦月门印，四边月结，罗针、药瓶、星轮、石钵、玉枝、龙珠、归燕七种图案 | 月华刻纹、兔耳门标、火鼠焰纹 |
| [红魔馆](../design/scarlet-mansion/README.md) `scarlet_*` | 蝠翼门印，金角红框，钟摆、魔导书、齿轮、血滴、镜面五种图案 | 绯晶刻纹、传动齿、红叉射口与冰蓝双箭 |
| [断冠空树](../design/magic-forest/README.md) `forest_*` | 铜绿包角的立体刻轮、树纹藏匣与地图记录龛 | 水线刻痕、守卫眼印、光栅射口 |
| [逆雨之庭](../design/magic-forest/inverse-rain/README.md) `inverse_rain_*` | 铜轮、测量架、长镜、图卷、花心与回流印 | 滑轨、浮标、水痕、双脉引灯、校准灯、歇脚环和合流菌阶 |

注册见 [MechanismBlocks](../src/main/java/com/bitsson/gensokyou/registry/MechanismBlocks.java)、[TreeDungeonBlocks](../src/main/java/com/bitsson/gensokyou/worldgen/forest/dungeon/TreeDungeonBlocks.java)。修改[纹样源](../tools/textures/mechanisms.py)后，先运行 `python tools/gen_tex.py tools/textures/mechanisms.py` 看预览，确认后加 `--write-assets`。用 `python tools/gen_mechanism_models.py` 导出通用模型和方块状态，加 `--check` 核对图案唯一、尺寸、不透明度及分发资源。旧树的刻轮和奖励匣单独维护多状态模型。

## 离线多视角走查

执行 `uv run tools/preview_landmark.py eientei`，从永远亭的 80 份结构分件及 GLC2 配色生成全景、剖面和机关走查图。三次来访、五难题、密闭战厅和室外空气墙预留见[永远亭蓝图](../design/eternity-palace/README.md)。

红魔馆使用固定世界坐标配色。执行 `uv run tools/preview_landmark.py scarlet`，从 42 份分件及 GLC2 色表生成全景、剖面和室内视图。路线、门印、密闭战厅净空及实机验收见[红魔馆蓝图](../design/scarlet-mansion/README.md)。

在仓库根目录执行 `uv run tools/preview_landmark.py tree`。先读 `build/landmark-previews/tree/sheet.png`，再打开同目录的单张原图。巨树默认输出 4 个外观角度、俯视、3 个剖面，以及从入口到树冠的 8 张第一人称视图。站点按 `forest_landmarks/layout.json` 的引用及偏移拼合 NBT，叠加 `.local.bin` 里的 GLC3 原始配色。换成 `alice`、`marisa` 或独立结构文件可查看其他建筑。

```powershell
# 看断桥附近两层方块；裁剪可以在三轴叠加，首尾坐标都保留
uv run tools/preview_landmark.py tree --slice y 26 27 --slice x -21 14 --slice z -4 1
# 沿南侧看向北半棵树；方位角从正南向东转，仰角 90 度为俯视
uv run tools/preview_landmark.py tree --slice z -60 0 --angle 15 12
# 在桥上用玩家眼高看对岸，FOV 为垂直视场角
uv run tools/preview_landmark.py tree --eye -6.5 28.62 -0.5 --look 2.5 26.2 -1 --fov 70
# 固定机位复查。给两个版本分别指定 --out，保留对比图
uv run tools/preview_landmark.py tree --view entrance --view bridge --view dials --out build/before
uv run tools/preview_landmark.py tree --cameras build/before/views.json --out build/after
# 独立 NBT 从模板最小角起算，自动寻找同名 .local.bin，也可以用 --colors 指定
uv run tools/preview_landmark.py src/main/resources/data/gensokyou/structure/hv_machiya_v01.nbt
```

自选视图默认写入对应站点的 `detail/`，每次都保存 `views.json`，多张时拼出 `sheet.png`。在 [tree-views.json](../design/magic-forest/tree-views.json) 中可编辑站点机位。坐标以站点地坪中心为原点，+X 向东、+Y 向上、+Z 向南。站在方块 `(x,y,z)` 顶面中心时，眼睛位于 `(x+0.5,y+2.62,z+0.5)`。正交视图按裁剪后有方块的范围自动取景。粗看可用 `--size 640 480 --aa 1`。

首次 `uv run` 准备 Python 依赖，之后可用 `uv run --offline`。也可在装有 nbtlib、NumPy、Numba 和 Pillow 的 Python 环境直接运行脚本。原版贴图取自本地开发资源 jar（见下方 `createMinecraftArtifacts`）；缺少模型或贴图时查看终端的 `Proxy cubes` 和 `Untextured`。预览采用简化光照、水面和透明度、常见方块的盒形模型，适合审查体量、视线和遮挡。地形融合、动态机关和实际通行在游戏内验收。

## 在游戏里看样件

在仓库根目录启动开发客户端，进入启用了命令的测试世界。专服玩家需要拥有管理员权限。

```powershell
.\tools\gradle_task.ps1 runClient -NoWait
```

```mcfunction
/gs_landmark_sample install
/gs_landmark_sample visit
```

`install` 把 328 格样件放入独立的 `gensokyou:landmark_sample_v1` 维度，`visit` 把你传到门外。样件原点是 `(12,64,4)`。面向入口看外墙的 `(14,66,5)`、`(15,66,5)`、`(16,66,5)`，应依次看到灰色、浅红、深红，最后两格跨过区块边界。离开视距后回来，或退出世界再进入，可以复核颜色。

## 验证禁放手感

切换到生存模式，在室内拿着一格方块尝试放置。动作栏应显示“此处不能放置方块”，画面不应闪现方块，手持数量也不应变化。再测试床的一半落入保护区、在区外正常放块，以及手持方块右击门。

## 改图纸和配色

在 [`tools/export_landmark_sample.py`](../tools/export_landmark_sample.py) 的 `sample_cells()` 里编辑样件。每格使用相对原点的坐标、材质与形状、一个 `0xRRGGBB` 色值和可选的朝向等方块属性。传 `None` 保留原始灰度。给一面墙统一配色时，可以让该面所有格引用同一个 Python 颜色常量。

```python
cell(3, 2, 1, "wood", 0xCB6548)
cell(4, 2, 1, "wood", 0x873927)
cell(2, 2, 1, "wood", None)
```

灰模建筑共 19 种形状（含人间之里的木/砖半砖、楼梯、障子、暖帘等），另有无需染色的 `landmark_packed_earth` 完整体地面，逐项见[幻想建筑块一览](landmark-building-blocks.md)。灰模中文显示“幻想建筑块”，完整体地面显示“夯实村土”；调试时用 F3 看注册 ID 和方块属性。门的上下两半各占一格，通常为两格指定相同 RGB。

```powershell
.\tools\gradle_task.ps1 createMinecraftArtifacts
python tools/export_landmark_sample.py
python tools/export_landmark_sample.py --check
```

导出器用 Minecraft 1.21.1 开发资源生成灰模模型，同时生成 `data/gensokyou/structure/landmark_sample_v1.nbt` 和 `assets/gensokyou/landmark/landmark_sample_v1.bin`。这两个路径均位于 `src/main/resources/` 下。改完后重启开发客户端或重建部署包，再安装样件。配色从 Mod 自带资源读取。布局删格时用新测试世界预览，因为重复安装只覆盖新模板实际包含的位置。若要改原点、尺寸或部署另一栋建筑，需要同步定义对应的模板、配色和保护范围。目前提供的是固定样件入口。

## 调试褪色与缺块

在样件维度的测试世界里运行以下命令，并观察 `(15,66,5)`。

```mcfunction
/setblock 15 66 5 minecraft:air
/setblock 15 66 5 gensokyou:landmark_brick
/setblock 15 66 5 gensokyou:landmark_wood
```

依次应看到空洞、灰砖、恢复浅红的木板。颜色与坐标及预期方块 ID 绑定。同一个 ID 换回原坐标会恢复原配色。门的开关等状态变化保留颜色。配色文件缺失、格式错误或损坏时，在客户端日志搜索 `Could not load landmark sample colors`，样件会以灰度显示。

## 博丽神社外围地标

主神社保持独立模板，外围第一批由三块卫星地标组成：门前小集、北侧客殿院、东侧钟楼与练习场。图纸在 `tools/export_hakurei_outer_grounds.py`，产物为三份结构 NBT 和三份按幻想乡世界坐标保存的 GLC2 配色。导出器会按原版与模组 blockstate 资源校验所有方块 ID，并在门前参道行走高度设置障碍检查。

```powershell
python tools/export_hakurei_outer_grounds.py
python tools/export_hakurei_outer_grounds.py --check
```

在幻想乡维度可用以下管理员命令走查；命令会确保主神社和外围地标已放置：

```mcfunction
/gs_hakurei_preview visit_gensokyo front
/gs_hakurei_preview visit_gensokyo north
/gs_hakurei_preview visit_gensokyo east
```

三块地标分别占用 `(2976,78,96) 46×18×60`、`(3040,82,62) 72×26×31`、`(3118,88,100) 48×32×92`。修改尺寸或世界原点时，需要同步 `HakureiOuterGrounds`、`GensokyoLayout` 的平地和净空范围，以及[建筑块一览](landmark-building-blocks.md#配色资源与生效范围)的配色表。

## 配色文件与性能

夯实村土不走以下配色流程，完整颜色来自模型贴图，可直接作为人间之里的 Worldgen 表层；不为地面生成 `.bin`。人间之里建筑模板使用 GLC3 局部坐标配色并复用实例，固定旧博丽样件使用下述 GLC2。当前村庄放置、高度与旧世界兼容规则见[正式规格](../openspec/specs/human-village-rework/spec.md)，实现细节见[归档设计](../openspec/changes/archive/2026-11-26-rework-human-village/design.md)。

文件用 GZIP 压缩。`GLC2` 保存 RGB 色板、预期方块 ID 表和有染色数据的区块段。每个 `16×16×16` 段解压为 4 KiB 色号和 4 KiB 方块编号。色号 0 表示原灰度，单份资源支持 255 个显式 RGB。区块网格构建时按坐标直接查数组，解压发生在客户端加载染色资源时。连续的同色面与空格通常能被 GZIP 压得很小。大建筑可根据实际占用段数评估内存，再决定是否需要稀疏存储。

自动验证命令与实机验收项目见样件的[验收记录](../openspec/changes/archive/2026-11-24-prototype-tinted-landmarks/verification.md)。
