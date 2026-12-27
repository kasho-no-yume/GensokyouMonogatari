# 断冠古树 · 逆雨之庭 | 结构交接

**2026-12-25 · C 3.4 个人穿越完成，下一步为 D 4.1 花庭遭遇。** 运行 `.\tools\gradle_task.ps1 runClient '-PinverseRain'`，在独立的 `build/inverse-rain-client` 下新建允许命令的世界，执行 `/gs_debug tp gensokyo magic_forest tree` 直达倒木入口，面朝北。周边区块按每刻一块装配。普通运行的新计划和 `preview_landmark.py tree` 仍使用旧版。已有世界按各自存档继续。

[24 机位总览](gallery/sheet.webp) · [魔法店方向](gallery/shop-bearing.webp) · [纵剖面](gallery/section.webp) · [提案](../../../openspec/changes/redesign-magic-forest-tree-dungeon/proposal.md) · [详细设计](../../../openspec/changes/redesign-magic-forest-tree-dungeon/design.md) · [后续任务](../../../openspec/changes/redesign-magic-forest-tree-dungeon/tasks.md)

![南侧全景：左侧炭化断叉，右侧复生偏冠，下方倒木入口与横枝测绘站](gallery/south.webp)

## 走一圈

按[机关方块准则](../../../docs/landmark-building-guide.md#机关方块准则)，本版机关全部使用独立、不可挖掘的 `inverse_rain_*` 系列。铜绿包角内的手轮、三角测量架、镜片和图卷分别表示放水、桥头校准、长镜校准和取图。机关读数、双脉灯、守卫眼印、回流与歇脚环、动态菌阶也各有专用纹样。验收新分件请用全新开发世界，v2 计划按存档冻结资源指纹。

1. **[倒木](gallery/approach.webp)**。从南侧低处顺着磨实的泥路进入斜卧的空枝。沿年轮、木芯与垂灯穿过最后一道低木肋，先看到远端的蓝光。
2. **[黑水树心](gallery/heart.webp)**。古树在北壁长出一副托住水滴形树种的枝杈。潭边路纹在此分岔，西侧青色引去根下，东侧金色引向高处。两脉合流后，蓝金雨滴从潭心向上飞入天井。
3. **[地下菌海](gallery/cisterns.webp)**。沿西南入口下到根系底部，面向西看闸，左列黄铜浮标、右列蓝色水痕。使用手轮将水送到下一池，潜行使用可让三闸复位。全部对齐后循亮起的菌褶与青色路纹回树心，沿岸向北也可从另一口出洞。
4. **[雷裂横枝](gallery/crossing.webp)**。东岸上行，经过北壁、菌棚和南侧采光裂口，过低垂木桥进入[测绘站](gallery/observatory.webp)。跃过低束，借粗木柱躲开守卫的射线。使用桥头测量架与长镜上的铜圈校准回声。金脉亮起后，从站内记录龛领取剖面图，循金色箭头走北侧回枝，或潜行使用铜圈直返天井。
5. **[逆雨天井](gallery/rainwell.webp)**。合流后，走进金脉回程的亮环或从潭心起飞，依次穿过两道水门。步行者可从第一处休息点向南走青色菌阶，从第二处向北再向西走琥珀菌阶，开口处能[俯瞰来路](gallery/overlook.webp)。飞行者沿 5×5 飞井直上，在三层红幕中依次取西、东、西侧开口，最后向东进入花庭。
6. **[新冠花庭](gallery/under-crown.webp)**。花庭落在活枝上，地面主体高 62 格，七瓣外萼包住内苞。使用西沿亮环内的回流印，合流前回潭，合流后回井口。花前的粉色花心是未来主奖/唤醒位置。

## 复现与修改

从仓库根目录执行。打开现有成品直接用第三条；前两条分别是重新出图纸产物、从磁盘回读检查。单独给某些机位出大图使用第四条。

```powershell
uv run design/magic-forest/inverse-rain/build_tree.py
uv run design/magic-forest/inverse-rain/check_tree.py
uv run tools/preview_landmark.py design/magic-forest/inverse-rain/inverse_rain.nbt --cameras design/magic-forest/inverse-rain/views.json --out build/landmark-previews/inverse-rain --size 1280 960 --aa 2
uv run tools/preview_landmark.py design/magic-forest/inverse-rain/inverse_rain.nbt --cameras design/magic-forest/inverse-rain/views.json --view heart --view flower --view under-crown --out build/landmark-previews/inverse-rain/detail --size 1600 1200
```

`uv` 读取脚本内依赖，已缓存时可用 `uv run --offline`。检查使用 `tools/landmark_scene.py` 的 GLC3 读取器；完整走查还需要 `tools/preview_landmark.py`、`tools/landmark_raytrace.py` 和本机原版资源 jar，见[项目工具指南](../../../docs/landmark-building-guide.md#离线多视角走查)。本次这三个工具在工作区已有，随包转移或跨机器续接时确认可用。`gallery/` 里保存总览与 11 张原尺寸选图的 WebP 版本；所有 PNG 可在上述 `build/` 输出目录重放。剖面切掉的枝叶、地下外壁和没有环境地形的天际线，结合完整外观判断。

| 入口 | 管什么 |
|---|---|
| [grove.py](grove.py) | `ground` 林地与板根，`leaders` 枝干和偏冠，`fall` 洞口，`limb`、`crown`、`tuft`、`mushroom` 控制形体和材质 |
| [rooms.py](rooms.py) | `heart` 岸线与干路、`lodestone` 树种、`grotto` 三闸与菌穴、`ascent` 分层枝路、`station`、`flower`、`waymarks`；`draw_rooms` 规定覆盖顺序和锚点 |
| [build_tree.py](build_tree.py) | 复用 `tools/struct_compile.py` 与 `tools/export_human_village_common.py`。`LOW/HIGH`、`export`、`cameras` 分别决定边界、分件及预览 |
| [check_tree.py](check_tree.py) | 从磁盘独立还原，检查存档块、颜色、支承、封水与通路。失败先看报出的局部坐标，再用 `--slice` 单独观察 |

修改先动图纸，同步 `draw_rooms` 返回的数据与 `cameras()`，再重建、检查和重渲染。`trail` 在水平面内按最近线段决定每列的高度，同一条绕井路线跨越自己时必须分段调用。生成器修剪至多 24 个离体边角格，超过阈值即报错；大枝、菌盖、平台须通过实体支承接回。若改图使某组完全消失，检查器会提示多余分件，核对 `layout.json` 后移除对应旧产物。避免运行上一级的全站 `generate.py`，它针对分发版和旧人偶阵庭。

## 文件与坐标约定

- [inverse_rain.nbt](inverse_rain.nbt) 为整棵离线预览，`DataVersion=3955`，与 [inverse_rain.local.bin](inverse_rain.local.bin) 同目录同名。地坪包围盒 `[-56,-12,-44]..[56,103,44]`，占地 113×89，含地下总高 116，坐标首尾均计。预览器的单个 NBT 原点为包围盒最小角，**预览坐标 = 站点坐标 + (56,12,44)**。[views.json](views.json) 已平移。例如树心局部脚点 `(0,1,12)` 对应预览眼位 `(56.5,14.62,56.5)`。
- [layout.json](layout.json) 为一个站点对象，[forest/inverse_rain/](forest/inverse_rain/) 是它引用的 49 件。装配按 `gensokyou:forest/inverse_rain/b_…` 对应模板路径，**站点坐标 = 分件局部坐标 + 清单中该件 xyz**。`b_…` 后缀只区分空间分组，不是实际偏移。每件真实最小角可与 32 格分组起点不同。`ForestSiteManifest.readInverseRain` 读取此片段，在开发世界首次规划时替换三站清单的 `tree`。
- [anchors.json](anchors.json) 全部使用站点坐标，+X 东、+Z 南，绝对坐标只加一次地坪原点。`feet` 是供角色站立的空气格，`interact` 指向七处专属机关，回流印在 `feet.return` 正下方，`gauges` 是水尺和水池，`fx` 是表现参考点，`volumes` 是含两端的区域范围（转连续 AABB 上界各加 1）。战区包含枝叶和掩体，只有 `flight` 表示整盒无阻挡。脚点传送建议 x/z 各加 0.5。

| 用途 | 脚点 | 交互块或区域 |
|---|---|---|
| 入口 / 潭边 | `(-12,1,41)` / `(0,1,12)` | 树种 `(0,9,-5)`；雨线 `(0,1,0)` 至 `(0,68,0)` |
| 水闸 A、B、C（南向北） | `(-24,-8,z)`，z 为 `7,0,-7` | 手轮 `(-26,-7,z)`；浮标 x=-27、z+1；旧水痕 x=-27、z-1；档位 y=-8+档 |
| 桥头校准 / 长镜 | `(32,26,10)` / `(39,26,10)` | `(32,27,12)` / `(39,27,12)` |
| 记录龛 | `(38,26,6)` | `(40,27,6)` |
| 穿越 | `(11,30,-4)` → `(8,63,9)` | 飞井起跑 y=28..32，检查带 y=36..37、49..50，休息点 `rest_1/2`；花庭西沿通关区含回流口，使用 `(6,62,0)` 返程 |
| 花心 / 回潭 | `(16,63,2)` / `(6,63,0)` | 交互 `(16,64,0)`；苞顶 `(16,71,-3)`；守护者候选脚点 `(21,63,3)` |

## 验收记录与下一会话

本次用分件与合件双向核对，整树 **169,308** 格，含 **157,069** 个非空气方块（50 种 ID）、**12,239** 格显式空气；**9,333** 格 GLC3 染色、**86** 个 RGB。24 个预览视角见 `views.json`。

- 跨件重合为 0，方块状态和显式空气与整树一致；所有木叶 `persistent=true`。排除空气与水后，六邻接只有一个连通体。水的底面和四侧封闭，三组水尺与浮标均在预定位置。
- 22 个脚点从入口有支撑可达；菌穴南北两路、横枝桥与站后回枝分别限制搜索区域后仍可达。入口到树心、中央闸、长镜、花前最短网格步数各为 41、71、166、307。按四向移动、升降最多一格、两格净空计算，未模拟精确楼梯碰撞。
- 7 个交互位按站立眼高到方块中心小于 4.5 格且采样无遮挡。`flight` 为 x/z=-2..2、y=1..69 的贯通空井，上方到花庭西沿有水平净空。门区各与可步行的落脚格相交。

2026-12-27 专属机关验收：种子 `112358`，`gates` 九次操作、`stationPeace` 双校准与取图、`well` 回流印与 160 格动态菌阶均获 `FOREST_VERSION_PROBE PASS`。见[水闸实景](gallery/mechanism-wheel.png)、[图卷龛实景](gallery/mechanism-archive.png)和[纹样索引](../../../docs/landmark-mechanisms.png)。

### B · 开发世界交接

2026-12-25 集成客户端实测（`build/agent-logs/`，均为独立测试存档）：

| 验收 | 结果 | 日志前缀 |
|---|---|---|
| `legacy` → `resume`，112358 | 旧树原点 `(-2992,76,-1232)`。先放 1 区块再开 v2 开关读档，仍用 45 件 v1，含过渡带共 100 个回执；保留旧试炼进度和改动标记，后续区块有旧水尺与守位 | `20261225-102000`、`102550` |
| `fresh` → `reload`，112358 | 新树原点 `(-2992,75,-1232)`，关掉 v2 开关读档仍使用原计划；传送到入口、往返主世界清色和恢复、已放置区块保留改动标记均通过 | `20261225-102703`、`102806` |
| `fresh`，271828 | 新树原点 `(-3056,78,-1264)`，两宅均有选址。两个种子各核对 48 个主体区块、616 格静水、42,427 格常驻叶、22 个脚点的玩家碰撞路径、飞井和自然采集边界；此轮还将火源放在 x=32 的邻区，内外两侧可燃物对照通过 | `20261225-102927` |
| `lens`，112358 | 在魔法店阁楼 `(-2497,98,-900)` 实际开镜，方位 `123.85°`、俯仰 `-4.94°`，可见裂口与偏冠。巨树范围内已加载区块为 0，截图输出到 `build/inverse-rain-checks/screenshots/inverse-rain-lens.png` | `20261225-103400` |
| 定向测试 | 32 项通过，涵盖无版本旧档、布局与颜色键、缺件、越界锚点、灰度回退、网络往返、旧机关和五个任务别名。零噪声近似在 271828 会同时剔除两个版本的爱丽丝宅，单测对比两宅选址一致性，实机以真实地形为准 | `20261225-102806` |

`processResources` 直接取本目录的分件、布局、锚点和色表。服务器从 `ForestSites.placement(level, "tree")` 取有效实例，`ForestSites.inverseRainAnchors(level)` 给站点局部坐标，`ForestSites.treeQuestAnchors(level)` 给五个兼容任务的世界坐标。色表键 `gensokyou:forest/inverse_rain_v2`。保存计划冻结偏移、布局版本和资源指纹；改完图纸后请开新测试世界，已有世界要用原分件与锚点。命令与重载验收见[接入说明](../../../docs/forest-landmark-worldgen.md#inverse-rain-development-world)。

### C 3.1 · 双脉探索状态与多人同步

`ForestSites.expedition(level)` 取已验证的 v2 实例。服务端 `InverseRainProgress` 按维度、版本与地坪原点保存水档、校准、两个守卫槽、金脉和盛放；蓝脉由锁定水档判定，双脉齐备即合流。穿越、记录、主奖各按 UUID 记账。旧主匣按固定偏移反推原点，旧进度的 `Defeated` 位属于 v1。

树心两侧立柱和花庭朝南的两盏萼灯，西侧指蓝脉、东侧指金脉。服务器在刻末向追踪已装配树区的玩家发送共享状态与本人标记；只在进场、状态改变和退场时发包。客户端按当前快照给四处灯染色，离开树区、切维度或断线清理。见[状态与双端复现](../../../docs/forest-landmark-worldgen.md#inverse-rain-expedition-state)。

2026-12-25，种子 `112358`，地坪 `(-2992,75,-1232)`，和平难度。两位玩家分别站在水闸和测绘站，由探针调用服务端操作入口，并给主机写入一次穿越完成事件。日志在 `build/agent-logs/`：

| 验收 | 结果 | 日志前缀 |
|---|---|---|
| `split` + `runInverseRainGuest` | 两个独立客户端先同步 `(1,1,1)` 与桥头校准；同刻完成 B 闸和长镜，均收到 `(1,0,2)`、双脉接通、起始刻 `544`、种子 `71447250604534`。主机仅穿越，访客仅领记录；远距操作与重复提交被拒绝，四处灯色通过 | `20261225-112149`、`112159` |
| 卸载与重入 | 访客下线、主机去魔法店，树区已载区块降至 0。原路回树恢复双脉与个人标记，表现从 `594` 重新起算；回主世界清空视图 | `20261225-112149` |
| `revisit` | 关闭新版规划开关，重启后恢复原树、双脉、主机穿越与离线访客的记录领取；表现种子一致，起始刻 `704` | `20261225-112400` |
| `fresh` | 主世界往返时清除、恢复探索视图与色表；复查 48 个主体区块、616 格静水、42,427 格常驻叶、22 个脚点、飞井和火源边界均通过 | `20261225-112728` |
| 定向测试 | 38 项通过，含分支先后顺序、半程读档、守卫身份、和平切换、个人领取、旧版隔离与网络往返 | `20261225-111926` |

### C 3.2 · 三闸与浮标

从南到北 A → B → C → A。准星对准铜轮时显示流向和当前键位。空池与满下游分别提示对应池，受阻的浮标闪红 12 刻。解开后三闸锁定，菌褶、回程路纹和蓝脉灯变亮，光点沿南阶回潭。每池保留封闭静水，水档由实体浮标表示。

`InverseRainGates` 从锚点核对三闸和水尺。服务器在水档改变、装配或重载时校正已加载区块的九个浮标格，只在 `inverse_rain_float` 与 `inverse_rain_track` 间切换。另一列的 `inverse_rain_mark` 标出目标。客户端从对应列的初始位置取金色 GLC3 色样。转闸入口见 `ForestSiteEvents.wheel` 和 `InverseRainExpedition.turn`，复现命令见[接入说明](../../../docs/forest-landmark-worldgen.md#focused-regression)。

| 验收 | 结果 | 日志前缀 |
|---|---|---|
| 全水档枚举 | 27 种组合中 7 种守恒，均从 `(2,1,0)` 可达。沿实际转移边逆向搜索，6 种未解局面距 `(1,0,2)` 均为 1–3 步；初态 B、A、B 或 A、B、B 可解 | `20261225-121757` |
| `gates`，112358 | 生存客户端九步通过：空源、持方块放水、满下游、潜行复位、B/A/B、锁定后转闸与复位。核验九格、金色、红闪、固定水痕、菌褶、持物数量与落块。截图在 `build/inverse-rain-checks/screenshots/inverse-rain-{wheel,blue}.png` | `20261225-121757` |
| `revisit`，112358 | 读 3.1 已合流的双人存档，按持久水档修复南北两区块的旧浮标，服务端与客户端核对通过，保留主机穿越及离线访客记录 | `20261225-122005` |

### C 3.3 · 横枝测绘站、扫束与金脉

两处校准任意顺序。战斗难度还需击败桥头与长镜两名守卫，和平难度只需校准。桥中低束与站房南檐高束交替，每轮铜圈收紧、声响和虚线预告 60 刻，实束从东向西扫过 40 刻，休息 40 刻。站在桥两端可等到安全窗口。两处铜圈上方的黄铜随校准点亮，金脉接通后桥头灯、树心东岸、花庭东灯和北侧回程路标常亮。

`InverseRainStation` 按锚点区分三个操作面。`InverseRainEncounter` 在战区装配、实体区段和守位就绪后按 UUID 对账；清场或离区停表，重入从低束完整预告开始。`InverseRainSweep` 供客户端绘制和服务端连续判伤共用。快照 52 字节，`sweepEpoch` 独立于双脉阶段，空闲为 `-1`。`InverseRainExpedition.claimRecord` 包括按人记账与发图，`InverseRainSurvey` 从预检时的结构切出东西向剖面，每像素一格。探针和命令见[横枝接入说明](../../../docs/forest-landmark-worldgen.md#bough-survey-station)。

| 验收 | 结果 | 日志前缀 |
|---|---|---|
| `station`，112358 | 最低粒子下核对两束各 40 个实束位置、粗木截束、桥上预告与伤害、木柱遮挡与近卫实弹命中。持石校准桥头，击败近卫并伤及远卫，去魔法店卸载到 0 区块。重入时远卫保留原 UUID 与 23.7 生命值，扫束从第 601 刻重新预告。长镜校准、远卫开火、击败后清弹、双击取图及回程通过 | `20261225-131611` |
| `stationPeace`，112358 | 丢失的近卫在装配完成的战区补位，远卫身份保留。校准桥头后切和平，两卫退场；长镜接通金脉，切回普通仍开放。满包双击仅落一张归属本人的地图，落点受阻时留在桥头，清空后直返天井。复查 48 个主体区块回执齐全 | `20261225-130850` |
| `stationReload`，112358 | 关闭新版规划开关重开战斗存档，恢复双校准、两守卫击败、金脉、已领标记和手中锁定地图；重复领取被拒绝 | `20261225-130259` |
| `split` + `runInverseRainGuest`，112358 | 两个客户端同刻完成水闸和长镜，均在第 630 刻合流，主机与访客分别收到本人穿越、领图标记。主机卸载全树再回访时，合流表现从第 696 刻开始 | `20261225-131302`、`131320` |
| 定向测试 + `stationPeace` | 44 项通过，含全身扫掠、斜向擦过、守卫替换、落图遭拒后重试、重入领取和网络往返。守卫近距离改用单发后，复测和平切换、清弹、满包与回程通过 | `20261225-131742` |

截图在 `build/inverse-rain-checks/screenshots/inverse-rain-{warning,sweep,sky,calibrate,archive,chart,return}.png`。装配遇到 `Load` 和区块就绪之间的时序差时，队列让位给其他区块；发送给玩家时再按回执补排 v2 区块。

### C 3.4 · 双脉合流、逆雨幕、菌阶近路与个人穿越

各人起跑后有 60 刻金色虚线预告、80 刻红色实幕和 40 刻通行间隔。步行可停在幕前，等红光消退再过。命中扣 2 点生命，回最近已通过的安全亮环，重新给足预告。两道水门共用步行、飞行判定；穿过后从南侧步道或西沿飞入花庭完成。先飞抵树冠时，可从两盏萼灯与提示找到尚待接通的支路。

`InverseRainWell` 定义门区、幕面、节拍与逐帧判定，`InverseRainCrossing` 在服务端核对连续轨迹与传送序号。快照版本 9，60 字节，包含本人已过门数与起始刻。`InverseRainSteps` 在已装配区块的预留空格长出两段共 160 格菌阶。`InverseRainWellRenderer` 绘制逆雨、亮环、雨幕与倒计时。复测见[天井接入说明](../../../docs/forest-landmark-worldgen.md#rainwell-crossing)。

| 验收 | 结果 | 日志前缀 |
|---|---|---|
| `well`，112358 | 最低粒子下，提前飞顶、手持石块使用回流口、双脉合流、160 格状态与颜色、飞井净空、短距传送清轨迹通过。开启惯性松键仍有横向余速，第二幕命中后从 20 降至 18，退回首个亮环。一阶零灵悬停、主动落脚后保留第一门，原地存档 | `20261225-140538` |
| `wellReload`，112358 | 重登位于第一处休息点，临时轨迹已清。缺格修复，另一个金块标记保留。按真实碰撞计算，井口经两处休息点到 `trial_exit` 从 140 步缩短至 94 步。零阶步行在三层幕前分别停步，走过两段菌阶，在 `(5,63,2)` 取得个人穿越 | `20261225-140850` |
| `wellRevisit`，112358 | 关新版规划开关重开，花庭原地恢复个人通关标记 | `20261225-141047` |
| `wellFlight`，271828 | 关惯性松键横向速度归零。第 306 刻起跑，等实幕生效后以最高 6 格/刻依次从西、东、西穿过三层，389 刻在 `(6,65,0)` 确认通关，生命值 20 | `20261225-141833` |
| `split` + `runInverseRainGuest`，112358 | 两位玩家第 307 刻合流。主机客户端实际飞过两门和西沿，访客在记录龛只收到本人领图标记，穿越计时空闲。卸载到 0 区块后回访，主机保留穿越，逆雨从第 387 刻重建 | `20261225-141428` 两份日志 |
| 定向测试 | 52 项通过，覆盖分件与幕面、全身擦碰、极速跨门、东侧绕过首门、瞬移、断帧、重连与网络往返。双语审计通过 | `20261225-142124` |

截图见 `build/inverse-rain-checks/screenshots/inverse-rain-{outlet,confluence,well-return,well-warning,well-live,retry,walk,flight}.png`。当前 `BalanceNumbers.GRACE_FLIGHT_COST_PCT` 五档均为 0，低灵按零灵悬停和主动降落验证。

**下一步 D 4.1**：先确认守护者阶级、强度与奖励预算，再按 `boss-dev-design` 接入原创花庭遭遇和和平替代。入口核对 `progress.shared().joined()` 与 `progress.personal(player.getUUID()).crossed()`，花心用 `interact.flower`，战区用 `volumes.arena`。见[终幕设计](../../../openspec/changes/redesign-magic-forest-tree-dungeon/design.md#4-终幕与回访d)。
