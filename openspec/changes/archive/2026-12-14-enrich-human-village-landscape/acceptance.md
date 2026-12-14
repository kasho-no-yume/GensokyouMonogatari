# 人间之里景观验收

2026-12-14 归档复查通过 `human_village.*` 和 `ResidentGroundTest` 共 32 项测试，日志为 `build/agent-logs/20261214-091354-test.log`。景观覆盖与分区放置见[景观主规格](../../../specs/human-village-landscape/spec.md)，村土与通行检查见[村庄主规格](../../../specs/human-village-rework/spec.md)。

## 1. 原布局

在 `36e4da19` 的原规划器上用 `./tools/gradle_task.ps1 test --tests '*HumanVillagePlannerTest.originalBuildingOrderEntrancesAndPaving'` 采集。JUnit 使用 `plan(seed)`，摘要按顺序覆盖全部建筑记录（含入口）、路格和高度。首次耗时包括类加载。

| 种子 | 建筑 | 路格 | 原耗时 ms | SHA-256 前 12 位 |
|---:|---:|---:|---:|---|
|0|7701|52075|2180|8e6fe9f0a6ed|
|1|7372|50101|1847|257c49f6befc|
|42|7904|53293|1961|316a9ff3cf7a|

`VillageDistrict` 从原始候选记录中心、抖动后位置、轴向、宽度、列数、归一化区位和成功户索引。`python tools/export_human_village_residents.py` 同源导出 `src/main/resources/data/gensokyou/village_landscape/stage.json`。116 个槽位按 0.25 格步长扫过宽 0.64 格的身体，合并为 154 段共 991 列，脚底 Y=72。

`HumanVillagePlannerTest.actualHouseMembershipAndFullLaneReservations` 与上述摘要检查通过。两轴三宽、空组团、单户、门到巷、桥头水车和参道接缝均有断言。

`LandscapeChunksTest.obstructedCrownFallsBackAndRollbackRestoresTheOriginalDoor` 覆盖大冠缩小、坡地换位和人为封门后沿原路径撤回。

## 2. 区块与材质

`HumanVillageSavedDataTest` 四项通过。旧存档缺 `landscape` 直接沿用原计划。新版在 `landscape.version=1` 下按本地模板字典保存实例，放置进度沿用原 `placedChunks`。

`./tools/gradle_task.ps1 test --tests '*LandscapeChunksTest'` 三项通过。夹具用 4 格巷、树干 X=-3 的休憩树与顺时针旋转的 12×18 田块，检查 X=0 只含冠叶的切片、缺模板和尺寸不符、顺排、逆排、乱序、重复及中途 NBT 往返。全彩模板及方块几何分别在 `data/gensokyou/village_landscape/v1/{templates,parts}.json`。

`python tools/gen_tex.py tools/textures/village_landscape.py --write-assets` 写入 `assets/gensokyou/textures/block/village/`。`python tools/export_village_landscape.py` 导出模板、碰撞、朝向、场所和 [正面与俯视图](../../../../design/human_village_landscape/trees.png)。`VillageEarthResourceTest` 核对全彩 16×16 模型和旋转。`ResidentGroundTest` 覆盖普通草地拒绝、浅台阶与真实身高净空。`python tools/lang_audit.py` 通过。

## 3. 街区、家庭和场所

`python tools/village_landscape_report.py` 读取测试导出的 `build/village-landscape/districts-*.csv` 与 `coverage-*.txt`。组团图中横竖线为巷轴，圆为 200 格边界。水边主题只对实际溪段、距中心线 28 格内的组团开放，柳树和岸草单独沿河布置。见 [种子 0](../../../../design/human_village_landscape/districts-0.png)、[种子 1](../../../../design/human_village_landscape/districts-1.png)、[种子 42](../../../../design/human_village_landscape/districts-42.png)。

公共节点、院落和田园样件见 [街角](../../../../design/human_village_landscape/street.png)、[家庭](../../../../design/human_village_landscape/yards.png)、[菜园与稻田](../../../../design/human_village_landscape/farm.png)。[实例明细](../../../../design/human_village_landscape/instances.csv) 逐模板列出最终保留数。每个模板的局部原点在地面，宽深含屋挑或冠幅，+Z 临街，局部 Y=0 为同高换材，Y=1 落地，`solid` 记录平面阻挡。每个构件精确碰撞使用 `parts.json` 的局部盒和 `collision`。

`VillageLandscapeTest.allSevenFamiliesFitNarrowLanesAndCanMoveBehindTheHouse` 逐类检查 4 格窄巷内的通行带、后院落位和主动空院。`resolvedCoverageAndLandscapeBudgetsBySeed` 复核相邻家庭组合、全部旋转包围盒和户主。空院先按 7% 抽取，给每个种子 5% 的验收线留出波动余量。三个基线种子实际使用 55 件模板，`sign` 作为备用样件保留。

### 客户端复现

使用新世界种子 42，幻想乡维度。下表为原生区块中实际读取的标记格坐标。资源 `src/main/resources/assets/gensokyou/village_sites/<kind>.json` 中 `block` 对应 `gensokyou:village_<kind>`，`variant` 由方块 ID 唯一确定，井为 `wood`，其余为 `default`。`facing` 是方块状态。`offset`、`lookAt` 和 `points` 共享标记原点，只旋转一次。跨区块时分别检查标记、脚格、支撑和净空的加载状态。

| kind | X,Y,Z | facing | 用途 |
|---|---|---|---|
|well|-321,72,112|east|看向井口的两人|
|rest_tree|-155,72,141|south|对谈、动物、落叶|
|stall|-154,72,74|east|看货|
|field_path|-286,73,-415|west|连续 5 个脚格，往返线长 4 格|
|flowers|-260,72,117|north|昼蝶与夜萤|
|chimney|-206,76,222|west|棚顶出烟|
|chime|-208,74,223|west|檐下声源|

`VillageLandscapeTest.siteOffsetsFollowVisibleComponentsInAllOrientations` 逐个验证 [四向夹具](../../../../design/human_village_landscape/rotation-fixtures.json)。井沿在 `(15,72,-1)` 时右脚格依南、西、北、东为 `(16,72,0)`、`(14,72,0)`、`(14,72,-2)`、`(16,72,-2)`。

## 4. 回归与代价

`./tools/gradle_task.ps1 test --tests '*human_village.*' --tests '*ResidentGroundTest'` 通过。规划基线按 `new GensokyoLayout(seed)` 复现。统计只取中心距广场大于 200 格、至少一户成功的组团。树干与公共节点锚点按 32 格欧氏距离判定，共享树逐组计一次。住宅按独立户主索引去重。

|种子|树木|公共节点|住宅陈设|主动空院|落位失败户|
|---:|---:|---:|---:|---:|---:|
|0|2186/2223 (98.34%)|1324/2223 (59.56%)|6899/7444 (92.68%)|535/7444 (7.19%)|10|
|1|2100/2128 (98.68%)|1316/2128 (61.84%)|6604/7115 (92.82%)|503/7115 (7.07%)|8|
|42|2245/2288 (98.12%)|1343/2288 (58.70%)|7139/7660 (93.20%)|513/7660 (6.70%)|8|

|种子|建筑|总规划 ms|压缩 NBT 原 → 新，字节|建筑快照字节|住宅平面可达|原生村土合计 / 区块数|
|---:|---:|---:|---:|---:|---:|---:|
|0|7701|3961|286073 → 597096|91921|7676/7676|319/3|
|1|7372|3840|274506 → 572064|87985|7347/7347|293/3|
|42|7904|4518|293565 → 616540|94222|7879/7879|215/3|

耗时为本机单次测试，包含可达性回查。新旧 NBT 使用同一计划和空进度压缩。建筑快照由原编解码器实测。`VillageRoadRouterTest` 在上述种子、-8712 与 `Long.MAX_VALUE` 上均为四地标全通，后两者住宅分别为 7725/7725 与 7494/7494。

|种子|保留实例|群系边缘|树冠|占地|锚点被占|支撑高差|撤回|
|---:|---:|---:|---:|---:|---:|---:|---:|
|0|31107|749|3297|5982|11015|1915|0|
|1|29829|793|3156|5530|10975|1785|0|
|42|32448|718|3483|5782|11390|2002|0|

原生探针用 `./tools/gradle_task.ps1 runClient -PvillageLandscapePreview=probe -PvillageLandscapeSeed=0`，替换种子为 1 或 42 即可复跑。实机采用噪声路由提供的地形布局与最终高度密度，坐标及实例数会和纯规划基线有差异。逐种子检查完成放置后的三处 `OCEAN_FLOOR` 顶格、跨桥水源、7 类标记、井沿和树荫双站位、看货位、5 格田埂和 116 名居民的 7829 次路线采样，均通过。原生放置还检查了加载区块数量。

### 实机前后对照

[同机位总览](../../../../design/human_village_landscape/views/comparison.jpg) 从左到右为广场至水车、外围窄巷、田园宽巷。前两行为航拍前后，后两行为人眼高度前后。种子 42，晴天 4500 tick，视距 9 区块，模拟距离 6 区块，1440×900。坐标为脚格，水平各加 0.5。两轮分别用完整计划的原建筑与铺装、带景观的同一布局创建隔离新世界。

|样区|脚格 X,Y,Z|偏航 / 俯仰 / FOV|前|后|
|---|---|---|---|---|
|广场至水车 · 航拍|-207,127,132|-90 / 76 / 52|[前](../../../../design/human_village_landscape/views/42-before-river-air.jpg)|[后](../../../../design/human_village_landscape/views/42-after-river-air.jpg)|
|桥上看水车|-200,73,163|-85 / 5 / 70|[前](../../../../design/human_village_landscape/views/42-before-river-walk.jpg)|[后](../../../../design/human_village_landscape/views/42-after-river-walk.jpg)|
|4 格窄巷 · 航拍|-419,114,137|-64 / 68 / 52|[前](../../../../design/human_village_landscape/views/42-before-lane-air.jpg)|[后](../../../../design/human_village_landscape/views/42-after-lane-air.jpg)|
|4 格窄巷 · 步行|-424,77,135|-84 / 3 / 70|[前](../../../../design/human_village_landscape/views/42-before-lane-walk.jpg)|[后](../../../../design/human_village_landscape/views/42-after-lane-walk.jpg)|
|10 格宽巷 · 航拍|-745,114,-207|-116 / 72 / 48|[前](../../../../design/human_village_landscape/views/42-before-farm-air.jpg)|[后](../../../../design/human_village_landscape/views/42-after-farm-air.jpg)|
|10 格宽巷 · 步行|-739,77,-201|-133 / 10 / 70|[前](../../../../design/human_village_landscape/views/42-before-farm-walk.jpg)|[后](../../../../design/human_village_landscape/views/42-after-farm-walk.jpg)|

复跑 `./tools/gradle_task.ps1 runClient -PvillageLandscapePreview=before` 和 `./tools/gradle_task.ps1 runClient -PvillageLandscapePreview=after`。原图保存在 `build/village-landscape-client/screenshots/`，仓库中保留同分辨率 JPEG。检查日志中的 `VILLAGE_PREVIEW PASS` 和景观轮次的 `VILLAGE_NATIVE PASS`。

- 广场到河岸保留开阔土面和水车视线。初稿苔藓沿道路形成重复直线，改为只贴建筑墙根并打散边缘。岸边现有芦苇、菖蒲与灌木。
- 狭巷里的御札和小柴束贴着墙角，染架和院树退到侧后方。首轮样件中井顶和摊柜接点有缝，已对齐支柱、横梁与货台高度。站位按实际碰撞复核。
- 宽巷的大片裸地改成错位柿树、落叶和两片静态稻田。田埂与土面齐平，可沿中间的埂行走。航拍收窄视角，消除初稿远端缺块。
