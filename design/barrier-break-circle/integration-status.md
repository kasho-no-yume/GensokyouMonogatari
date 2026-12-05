# 结界破坏仪式 模型接入状态

更新时间/对应提交：2026-12-05（运行资产与代码接入，尚未提交）
目标范围：`gensokyou:barrier_break_circle`，单阶 **T2**（8 供位）；复用既有业务
开发模式：已有业务接入（运行导出、内容登记、三态动画、服务端及隔离客户端验收已完成）

## 下一步（续接先读）

- 当前任务：本次模型接入完成；后续若做生存配方，先另行确认玩法成本。
- 文件/符号：`export_runtime.py`、`BarrierBreakState`、`BarrierBreakBehavior.buildRenderState`、`ModelRitualAnimations.barrierClip`、`BarrierBreakModelPreview`。
- 已通过：资源可复现、全库完整台体选中框、缩略图与旧资产保护；791 项相关 JUnit、T2 五项 required GameTest、隔离客户端三态/创造栏/选中框/GUI 迁移均通过。
- 未测边界：Jade、第三方渲染管线、性能、真实跨维度传送及幻想乡孪生门完整往返；不据此声明通过。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/barrier-break-circle/barrier_break_t2.bbmodel`、`barrier_break_t2_atlas.png`（256×256 RGBA）、`barrier_break_t2_preview.png`、`barrier_break_slot_map.png`、`stats.json`。静态尺寸 `9.25 × 6.83 × 9.25` 格（约 1414 quads，35 meshes + 109 cubes）；`outward_mesh` 绕序复检 0 反转、0 敞口、0 修复封盖。
- 导出器与核验：`design/barrier-break-circle/export_runtime.py [--check]`，复用共享 Exporter 的网格、轨道、GUI 缩略图与完整台体选中框导出，不改源模型/图集。
- 行为/业务：既有 `BarrierBreakBehavior`；被动蓄满且祭品齐备即消耗并闩锁开门，无普通启停。**以当前代码为准，保留已有灵力核心槽的电池→缓存供能**，以及共鸣/归元路由；初版交接单的“无核心槽”描述已过时。
- 规则：仅 T2，无普通启停；8 台单件容量，逻辑槽序 `[0,1,2,3,4,5,6,7]`。业务按 `match.positionsOf('P')` 无序统计，任意四台星银、四台潮汐晶，不按槽号绑定材料。
- 特殊接口：**⚠ 真实隙间门位**——核心位于 `(0,0,0)`（y∈[0,16]），主门位在核心正上方 2 格 `(0,2,0)`（y∈[32,48]）。模型在核心正上方留出 `x∈[-20,20], z∈[-20,20], y∈[16,92]` 完全镂空净空；南北 (+Z/-Z) 各设宽 36u 坡道直达 y=16 中心通道，玩家可步行穿过门位。
- 体积与交互分层（设计契约）：
  - **静态主体与行走碰撞**：`core_anchor`（核心锚石，y∈[0,15.5]，四面与顶面可达点击）、`static_foundation`（底层八角基磐 y∈[0,4]、中心通道台面 y=16、南北坡道 `ramp_south`/`ramp_north` 需生成简化斜坡/台阶碰撞）、`shattered_mirror_frame`（镜框下柱基段）、`barrier_stake_bases`（四隅锚墩）、`fissure_cage_ribs`（外围骨架，不得侵入中心门位通道）。
  - **祭品台与完整选中框**：8 台完整台体严格归属 `pedestal_body_0` .. `pedestal_body_7`（含底座、立柱、托盘与四角扣爪），对应供物 locator `slot_0` .. `slot_7`（预览假物 `preview_item_*` 仅位于 `slot_*` 内，导出时剔除）。
  - **三套动画与最大包络**（平级骨骼分组：`mirror_l_upper` / `mirror_r_upper` / `shard_upper_l` / `shard_upper_r` / `stake_driver_se|sw|ne|nw` / `stake_crystal_se|sw|ne|nw` / `pendant_se|sw|ne|nw` / `slot_0..7`；纯视觉动画件不生成实体碰撞）：
    1. `idle`（6.0s `loop`）：未开门静息态，镜框与结界钉归位静止，垂符轻摆、碎镜片微浮、供位轻浮，绝不恒播“已开门”假状态。
    2. `opening`（10.0s `hold`）：开门过程演出——`0–3.2s` 四钉（SE→NW→SW→NE）依次沿轴锤击楔入；`3.2–6.8s` 左右镜框上肩震颤外撬扳开、钉尾晶核弹出、碎镜片掀飞；`6.8–8.6s` 破界冲击气浪扬符；`8.6–10.0s` 闩锁收束，终态与 `open_idle@0.0s` 零误差衔接。
    3. `open_idle`（6.0s `loop`）：开门后持续循环态，左右镜框维持外扩（+20°/-22°）张力呼吸、四钉深楔闩锁、钉尾晶核外浮脉动缓转、垂符受裂隙气流托举持续飘扬、碎镜片高位外溢悬浮。
     - `opening` 峰值动画包络约 `10.8 × 8.2 × 10.2` 格（镜框外撬进一步拓宽中心门洞，不侵入门位净空），建议展开净空至少 `10 × 8 × 10` 格（高空外扩余量可放宽至 `11 × 9 × 11` 格）。
- 运行几何：1414 面、25 骨骼（含 8 个无网格 locator）、199 个稀疏代理、890 个仅净空格；南北坡道以 1/8 格台阶生成实心碰撞，中心台面 y=16，`(0,1..7,0)` 无代理。实际隙间只占 `(0,2,0)` 一格，原方块 `noCollission()`；双向无跳跃穿行 GameTest 通过。
- 运行时状态：`BarrierBreakState` 持久化 long 开门 gameTime，事件开始/结束才改变渲染态；`opening` 夹在 0..200 tick，过期包保持末帧，`open_idle` 从事件后第 200 tick 起算。旧闩锁存档无事件锚点时直接 `open_idle`。迁移白名单只保存永久闩锁，不保存播放进度，目的地重建本地门位并静默维护。
- 配方开发：未纳入（模型设计阶段不拟定配方或材料成本）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T2 | `gensokyou:barrier_break_circle` / v1 | 8 / `[0,1,2,3,4,5,6,7]` | `idle` (6.0s loop) / `opening` (10.0s 一次) / `open_idle` (6.0s loop) | 源模型、`export_runtime.py`、`BuiltinModelRituals` |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；槽序/locator/四类体积、斜坡碰撞与完整选中框包围盒正确。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观及创造栏登记；生存配方不在本次范围。
- [x] 三态绑定与 200 tick 一次性时钟；JUnit 验证末初态（旋转按 360° 等价）及旧存档不重播；门位与双向坡道已由 GameTest 覆盖。
- [x] 目标相关 JUnit/GameTest 全通过（JUnit 791/791；T2 GameTest 5/5，含实际门体存在时的双向步行）。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 客户端外观/空满台/选中框/核心交互/开门三态动画与 GUI 收回再展开验收，截图已打开检查；实际门体存在时双向步行由 GameTest 验证。
- [x] 外部兼容/性能与真实跨维度往返未测，边界明确列出。

## 本次改动与续接定位

- 运行导出：新增 `export_runtime.py` 和 T2 layout、骨骼 OBJ、图集副本、物品三维/64×64 GUI 缩略图、独立完整台体选中框及四角色空壳资源。
- 内容：`BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`、共享核心/迁移物外观选择器、中文指导书与生成器（可单独 `--only barrier_break_circle` 重生成），未新增配方。
- 业务表现：新增 `BarrierBreakState`；行为产出 `KIND_BARRIER_BREAK`；客户端内容映射选择三态并使用同一供物时钟。补充永久闩锁的迁移配置白名单，未修改扣费、容量、供能或祭品数量。
- 验证入口：`BarrierBreakModelTest`、`BarrierBreakModelGameTests`、`BarrierBreakModelPreview`；`-PbarrierBreakModelTestsOnly -PgameTestDirectory=<隔离目录>`、`-PbarrierBreakModelPreview`。
- 已有用户工作：原 `docs/model-ritual-design-briefs.md` 修改与源模型/图集/设计脚本保留，不覆盖。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/barrier-break-circle/build_barrier_break.py` | 通过 / 0；1414 quads，8 供位，3 clips（`idle`/`opening`/`open_idle` 闭环与衔接校验通过），0 反转/0 敞口/0 修复封盖 | T2 | `design/barrier-break-circle/barrier_break_t2_preview.png`、`barrier_break_slot_map.png`、`stats.json` |
| `python design/barrier-break-circle/export_runtime.py --check` | 通过 / 0；3 clips，8 台，0 翻面/修复 | T2 | 运行 layout 与 `model_ritual_selection/barrier_break_circle.json` |
| `python tools/model_ritual_selection.py --check` | 通过 / 0；68 布局 / 756 个完整单框 | 全库含 T2 | 命令输出 |
| `python tools/model_ritual_thumbnails.py --check`；`python -m unittest tools.test_model_ritual_thumbnails` | 通过 / 0；80 布局；6 tests | 全库含 T2 | 命令输出 |
| `python tools/model_ritual_items.py --check`；`python tools/lang_audit.py` | 通过 / 0；80 模型变体、原 30 配方；中英文键合法 | T2 | 命令输出 |
| `python tools/check_model_ritual_baseline.py --check` | 通过 / 0；157 冻结文件未变 | 旧模型保护 | 命令输出 |
| wrapper `runGameTestServer -PbarrierBreakModelTestsOnly -PgameTestDirectory=build/barrier-break-model-gametest-final` | **5 required / 5 通过 / 0 失败 / 0 跳过**；无旧模板的实际业务、真实隙间存在时双向步行、迁移、冲突回滚和共享库存；BUILD SUCCESSFUL | T2 | `build/agent-logs/20261205-115755-runGameTestServer.log` |
| wrapper `test --tests com.bitsson.gensokyou.ritual.* --tests com.bitsson.gensokyou.client.renderer.ModelRitualSelectionTest` | **791 / 791 通过 / 0 失败 / 0 错误 / 0 跳过；BUILD SUCCESSFUL**。含结界新增 5 tests、旧结界 23 tests 与布局兼容 171 tests | 模型/仪式 | `build/agent-logs/20261205-120155-test.log`、`build/test-results/test/` |
| wrapper `runClient -PbarrierBreakModelPreview` 最终完整验收 | **通过 / 0；BUILD SUCCESSFUL；`BARRIER_CLIENT PASS layouts=1 clips=3`**。创造栏领取与投影确认、GUI 两面缩略图/其他场景三维、迁移凭证外观、满/空台单框（各 116 帧）、三态、实际 GUI 迁移及重展开后直接 `open_idle`；正面/背面/重展开/创造栏截图均已打开检查 | T2 | `build/agent-logs/20261205-120019-runClient.log`；`build/barrier-break-model-preview/barrier-client-report.json`、`barrier-client-pass.txt` 与 `screenshots/` |

## 剩余风险与交付边界

- 已实现：T2 完整运行接入、三态动画与时钟/重载、永久闩锁迁移保留、创造栏及书本说明。
- 自动测试：上述资源校验、791 项相关 JUnit 及五项真实世界 GameTest 均通过。
- 实机：完整隔离客户端验收通过，已打开检查模型、供物、台体单框、三个动画、创造栏及 GUI 迁移后重展开。验收先准备真实目的地区块，并等旧门实际关闭后再同址放包；不修改生产演出/关门时长。
- 全量 `test` 未通过：先报现存 `ConfigSurfaceTest.clientOnlyTypesAreNotUsedServerSide`（未改动的 `testkit/ModelRitualPerformance.java` 引用客户端设置），随后停在无关弹幕网络长测，本次主动停止自己启动的 test worker，改为相关仪式回归。未修改该文件或此检查。
- 生存合成成本未确认且不在本次范围；性能/Jade/第三方管线与真实跨维度往返未测。
- 测试客户端使用默认英文；既有结界 GUI 部分动态键缺英文译文，中文键已存在。本次新增核心/方块名称有中英文，未扩展旧英文 GUI 文案。
