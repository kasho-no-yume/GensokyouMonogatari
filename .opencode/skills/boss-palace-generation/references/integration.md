# 寝宫工程接入与验收

适用于 `gensokyou:gensokyo` 内固定落点、无旋转的超大型建筑群。下文 Java 路径相对 `src/main/java/com/bitsson/gensokyou/`，数据与资产路径相对 `src/main/resources/`。保留目标已有的资源 ID、存档键和门印 ID。

## 1. 统一图纸、坐标和资源名

先定名字。`<目录>` 是设计源目录，`<site>` 是模板和战利品子目录，`<id>` 是布局、色表和 feature 名。三者可以不同，预览器也要登记对应关系。

| 项目 | 红魔馆 | 永远亭 |
|---|---|---|
| `<目录>` / `<site>` / `<id>` | `scarlet-mansion` / `scarlet` / `scarlet_mansion` | `eternity-palace` / `eientei` / `eientei` |
| 地坪世界原点 `origin` | `(2200,96,-1100)` | `(1650,80,2300)` |
| 局部最小角 `minimum` | `(-168,-80,-148)` | `(-194,-32,-236)` |
| `size`，顺序 X、Y、Z | `336×256×288` | `384×160×480` |
| 调试传送用群系名 | `scarlet_devil_mansion` | `misty_bamboo_grove` |

以地坪为局部 Y=0，+X 东，+Z 南。两例从南向北入场。世界最小角 `min = origin + minimum`，最大角 `max = min + size - 1`。**对齐 16 格的是世界最小角 X、Z**。水平尺寸为分件边长 `tile` 的整数倍，常用 `tile=48`。例如永远亭最小角 `(1456,48,2064)`，8×10 份，24×30 个区块。核对维度上下限，地下留出地板，最高点计入屋脊、塔刹和室外顶盖。

在 `design/<目录>/` 放图纸、`generate.py`、`views.json`、`README.md`。建议 `drawing.py` 管几何和标记，按外景、探索区、战厅、试炼分文件。参考[永远亭导出](../../../../design/eternity-palace/generate.py)和[红魔馆导出](../../../../design/scarlet-mansion/generate.py)。一份图纸同时产出：

- `data/gensokyou/structure/<site>/m_<i>_<j>.nbt`：`(局部坐标 - minimum)` 的 X、Z 分别整除 `tile` 得到分件号，取余得到件内坐标；Y 仅减最小角。用 `tools/export_landmark_sample.py::structure()` 写 NBT。每片尺寸 `tile × sizeY × tile`，核对全套分件、方块 ID、朝向和上下半状态。
- `assets/gensokyou/landmark/<id>.bin`：`colors(CELLS, origin)` 写 GLC2，传入**整座建筑的局部格子**与世界原点。单份最多 255 个显式 RGB、255 个预期方块 ID、4096 个非空区块段。移动世界原点后重烘配色；检查方块 ID 与颜色逐格一致。
- `data/gensokyou/<id>/layout.json`：`origin/minimum/size/tile`、地下开挖盒 `excavations`、室内 `arenas`、需要时加室外 `outdoors`、门印 `gates`、机关 `keys`、宝箱 `chests`。开挖盒只覆盖要清空的体积。门印与装饰交叠时最后画门印，再验全部边界。

固定随机种子和输出顺序，压缩用 `mtime=0`。`--check` 在内存重建，比对解压后的 NBT、GLC2 与布局，缺件或过期要失败。调整尺寸时检查旧分件，核实归属再处理。

## 2. 写入新区块

1. 在 `worldgen/GensokyoLayout` 给场地定义覆盖完整区块的矩形范围；`regionAt` 考虑群系采样边缘，`surfaceHeight` 保证地坪平整并向原地形平滑过渡。两例采用 12 格群系余量、边外 4 格平地和 64 格过渡。复核海岸、湖、裂谷、相邻道路与已有地标；特殊地貌单独查密度函数。
2. `worldgen/LandmarkClearanceFilter` 留出植被余量。逐个检查群系 `placed_feature` 是否真的使用 `gensokyou:landmark_clearance`，尤其是高竹、树冠和跨边界装饰。地标占用旧生态探针采样点时，将采样点移到同群系自然地表，保留原检查目的。
3. 参考 [Eientei.java](../../../../src/main/java/com/bitsson/gensokyou/worldgen/eientei/Eientei.java) 或 [ScarletMansion.java](../../../../src/main/java/com/bitsson/gensokyou/worldgen/scarlet/ScarletMansion.java) 读取布局，加载时断言 `Region` 锚点、世界边界和分件尺寸一致。复用 [TiledLandmarkFeature](../../../../src/main/java/com/bitsson/gensokyou/worldgen/TiledLandmarkFeature.java)：每个生成区块只写自己的 16×16 窗口，按开挖盒清空地下，再放模板和宝箱。避免把整座空腔写成数百万条空气 NBT。
4. `GensokyoWorldgenCodecs` 注册 feature；添加 `data/gensokyou/worldgen/{configured_feature,placed_feature}/<id>.json`，在目标 `biome/<群系>.json` 的 `features[10]`（地表修饰）排入。采用两例的空 `placement`，由 feature 判定维度和所属区块。
5. `client/LandmarkBlockColors` 按维度与占地分派色表。`landmark/LandmarkProtection` 和 `mixin/BlockItemPlacementMixin` 同步覆盖破坏、放置及多格落点。保护先判维度、范围、已加载区块和实际生成标记；连续灰模地坪可作标记。地下仅覆盖开挖室及其壳体，旧存档的自然地形仍可编辑。
6. `command/DimensionDebugTeleport` 选门外露天安全落点，朝向入口。先验证 `/gs_debug tp gensokyo <群系名>`；一个群系有多个据点时增设明确的子目标。用新生成区域验收整座寝宫。

## 3. 接入交互

- **门印**：`name/tier/front/back/requires`。两例的 `front/back` 记墙脚地坪；面北进入落在 `back` 以北 3 格、上 1 格，回程落在 `front` 以南 3 格、上 1 格。位置、朝向和可点击灯格必须与图纸一致。换方向时同步处理判面、落点、镜头、`threshold(id)` 和离线验路。服务端核对门面、神恩、前置、目标区块、世界边界、实心地面及玩家碰撞盒，传送触发者并清速度和摔落距离。户外反向点门也要检查越级绕行。
- **机关用块**：执行[机关方块准则](../../../../docs/landmark-building-guide.md#机关方块准则)。从 `registry/MechanismBlocks` 按地标、用途注册独立 ID，配专属纹样、模型与双语名称。严禁复用普通 `landmark_*`，包括门印、读数、通行标记及动态生成的机关。可复用 `LandmarkBlocks.solid` 的不可挖掘、防爆、防活塞和无掉落物性。图纸写完整 ID；GLC2/GLC3 的预期 ID 与实际模板一致。检查门印两侧的每一格，以及状态切换和重载后的方块。
- **交互**：`keys` 用局部 `x/y/z/puzzle/value`，指向该题专属操作块。`RightClickBlock` 两侧核对位置与具体方块 ID 再消费交互，服务端以 `GraceService.tierOf` 和玩家持久数据判定；创造可放宽阶级，走查仍需解谜。长期成果按玩家写进 `Player.PERSISTED_NBT_TAG` 的独立键；正在跨越的轨迹离场、死亡或传送就清掉。参考 `worldgen/scarlet/ScarletPuzzle`、`ScarletRays` 及 `worldgen/eientei/PalacePuzzle`、`PalacePassage`、`PalaceExploration`。
- **宝箱**：`chests` 的 `x/y/z` 指箱体位置，另存 `facing/loot`。在 `data/gensokyou/loot_table/chests/<site>/<loot>.json` 配真实已注册物品。箱体和箱盖处留空，底部实心，旁边至少一处可站立；检查相邻箱误合并。探针验证首开前有表、首开后有物品且表已消费。
- **反馈和剧情**：线索、门槛、进度、失败、成功与折返写入 `zh_cn.json`、`en_us.json`。`client/` 只绘制效果，判定与渲染共用时序。如只交付场地，公开 `threshold(id)`、`arena(id)` 和可选 `barrierPanels(id)`，记录胜利与剧情回调需求。到达战厅只能记为到访。

## 4. 分层验收

1. **图纸**：逐格检查六面和净空、室外预留、地板与灯位；所有门前后连续 3 格安全。以玩家两格净高从入口寻路，按剧情依次加入满足前置的门印边，开门前先证实对应机关可达、受锁区域无旁路。并列双翼按各自前置检查；跳跃单独声明可行边。覆盖所有箱子、返程和失败落点。步行搜索之外另验飞行越墙、反向入口和高速穿越。
2. **预览**：在 `tools/landmark_scene.py` 的固定地标映射和 `tools/preview_landmark.py::standard_views` 注册 `<site>`，从分发 NBT 与 GLC2 复原。看 `build/landmark-previews/<site>/sheet.png`，再看全景、俯视、地下剖面、进门眼高、每道题线索、战厅朝向与顶部。站在 `(x,y,z)` 地板上，眼高用 `(x+0.5,y+2.62,z+0.5)`。宝箱使用代理方块；实机确认动态效果、云层和照明。
3. **测试和探针**：多种子检查地形、色表、谜题可恢复性和越级。参考 [EienteiProbe](../../../../src/main/java/com/bitsson/gensokyou/testkit/EienteiProbe.java) 或 [ScarletMansionProbe](../../../../src/main/java/com/bitsson/gensokyou/testkit/ScarletMansionProbe.java) 及 `build.gradle`，为新站点配置独立开关与世界。核对自然落地的每个区块、战斗空气体积、共享箱、低阶拦截、生存模式真实交互、错误重试、双向落点和客户端颜色。检查日志中的探针 `PASS` 和实景图，Gradle 退出成功本身不足以证明走查通过。

以下为永远亭的可运行示例；新站点替换目录、站点名、测试类和探针开关。改共用放置逻辑时同时核对两座先例。

```powershell
python design/eternity-palace/generate.py
python design/eternity-palace/generate.py --check
uv run tools/preview_landmark.py eientei
python tools/lang_audit.py
.\tools\gradle_task.ps1 test --tests '*EienteiTest' --tests '*ScarletExplorationTest' --tests '*GensokyoLayoutTest' --tests '*LandmarkColorsTest'
.\tools\gradle_task.ps1 runClient '-PeienteiProbe' -Filter 'EIENTEI_PROBE|BUILD SUCCESSFUL|BUILD FAILED'
```

更新 `docs/landmark-building-guide.md` 和 `docs/landmark-building-blocks.md` 的预览入口与坐标表。按根 [AGENTS.md](../../../../AGENTS.md) 使用 Gradle wrapper，登记生成的构建日志、测试世界和截图批次；把选定的交付图片保存到 `design/<目录>/`。
