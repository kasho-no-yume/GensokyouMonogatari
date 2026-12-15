# 七色人形操演阵 模型接入状态

2026-12-15 更新。`gensokyou:doll_orchestration_circle` 使用 `doll_orchestration` 模型族，T3 / T4 / T5 分别提供 **16 / 32 / 64** 个人形工位。

## 运行接续（先读）

- 2026-12-15 [五期组合、调用与有界循环](../../openspec/changes/archive/2026-12-15-add-doll-subroutines-and-loops/acceptance.md) 使用图 v8，任务库仍为 v3。任务文档根图外携带 `subroutines` 定义表（稳定身份、任务内唯一名称、具名输入/返回、子图与局部变量）。`call` 调用卡支持 `once/count/each/while`，遍历绑定一个单值入参接收列表，组合内部读取当前元素与 `index`。服务端校验递归/4 层深度/整文档容量/返回支配点；执行器保存有界可恢复调用帧、冻结列表、每项进度、返回收集与 `callLog`；`DollTerminalSessions` 详情给出 `frames` 与 `callLog`。v8 单文档 32,768 UTF-8 字节，综合巡查图 4,030 字节无需分段。静态上界、回退与漂移检查见 `DollSubroutineRulesTest`、`DollLoopsTest`、`DollFinalPatrolTest` 和 `DollSubroutineEditorTest`。
- 2026-12-15 [四期条件与逻辑](../../openspec/changes/archive/2026-12-15-add-doll-conditional-flow/acceptance.md) 使用图 v7，任务库 v3。`boolean` 和布尔列表可直接填参。「运算」提供比较、且、或、非。「流程 → 条件」创建带 `pair` 的 `condition` 和 `merge`，`yes` 和 `no` 按同侧闭合。`DollFlow` 递归核对区域与上界，判断 1 灵，汇合 0 灵，两路预留较高费用。`DollExecution` 随当轮位置保存实际选择，`Readings` 和赋值观察使用实际步号。第五期可从 `DollFlow` 的区域和 `DollExecution.decisions` 接续，重复进入时需增加调用与迭代身份。
- 2026-12-15 [三期探知卡](../../openspec/changes/archive/2026-12-15-add-doll-sensors/acceptance.md) 使用图 v6，任务库仍为 v3。「行为 → 探知卡」提供自身位置、工房位置、读取背包、统计背包物品和搜索箱子。`DollOperations` 按工作步骤计算读数依赖和费用上限，`DollReadings` 在受派后按步骤复用并保存已付结果。固定读取 1 灵，搜索默认半径 4 格、取前 8 项、耗 3 灵。搜索只读已就绪范围，双箱按两格计。第四期可用 `list<position>` 的长度决定是否取第 1 项，读数等待和查询失败各有独立状态。
- 2026-12-15 [二期赋值与运算](../../openspec/changes/archive/2026-12-15-add-doll-variable-operations/acceptance.md) 使用图 v5。新增 `set_variable` 与 10 种运算卡（四则、拼接、坐标与物品构造拆分、列表构造/追加/长度/取项），声明仍用节点 ID 绑定；读取输出可接任意同类型输入。服务端按工作步骤（移动 + 赋值）预留，每次移动或成功赋值 1 灵，纯运算随消费步骤求值。当轮变量、流程位置、步骤阶段、锁定目标和赋值观察随执行存档；`Runtime` 保存当轮帧，旧 v4 存档无 `Runtime` 时从 `Inputs` 恢复。能力摘要 `graphVersion=5`、`operations=true`；旧 v3/v4 规则与移动执行不变。界面卡库分「行为 / 流程 / 运算」，运算卡与设置卡在独立对话框中编辑，执行记录展示赋值前后值。
- 2026-12-15 [一期任务变量](../../openspec/changes/archive/2026-12-15-add-doll-task-variables/acceptance.md) 使用图 v4。「流程 → 变量」放置声明和读取，读取以声明节点 ID 绑定。坐标输出可以接到多个移动目标，断开各自恢复手填位。任务页启动表单只显示显式入参。「查看编排」显示初值，运行详情与「执行记录」按当次取值回看。服务端从原图和可选 `Inputs` 重建不可变移动计划，每轮沿用该次启动值。
- 图 v3 继续用于纯移动任务。编辑副本首次添加变量时升到 v4。任务库 NBT 仍为 v3，单图和独立启动数据各限 8,128 UTF-8 字节，每图最多 32 个节点、32 条流程线、32 条数据线，每库 64 项合计 512 KiB。后续赋值和运算从 `DollVariables` 的声明、启动覆盖和目标解析接续。
- 2026-12-14 任务管理使用 v2 验收布局与实机反馈修订。未启动或结算完毕时，行尾可编辑和删除。更新沿用原身份和排序，上次执行按启动时的图查看。确认删除同时移除上次执行。「查看编排」在列表上方展示可平移、缩放的流程图，Esc 收起。新建编排自动保存到工房，点「任务」页签返回。悬停端口可读方向和参数名。移动卡分别输入 X、Y、Z，应用时采用工房所在维度。
- 任务库 v3 的可选 `Commits` 保存最近 256 次更新和删除的最小回执及原创建关联。迁移携带任务库和最近执行，回滚恢复原快照。提交时同时核验定义版本和执行修订。升级前留存世界快照，降级时配套恢复原模组和存档。
- `DollFlightObservers` 依据玩家已接收的区块同步本体。工位旁及沿线仅能看见提线的玩家接收低频端点校正，转向和停走立即同步。`ClientDollFlights` 按渲染时钟平滑播放已提交位置，本体和提线共用同一上身锚点。提线独立裁到相机有效视距，每条最多 16 段。沿途观察复用玩家已加载区块，目标加载和费用由账本结算。
- [任务管理与远行验收](../../openspec/changes/archive/2026-12-15-improve-doll-task-management-and-flight-visibility/acceptance.md) 记录终端实机截图、任务版本、双端接力、重启、跟飞与集中可见压测。[运行与远程移动验收](../../openspec/changes/archive/2026-12-13-enable-doll-runtime-and-remote-movement/acceptance.md) 记录迁移与目标加载压测。[共享任务库与终端验收](../../openspec/changes/archive/2026-12-12-bind-doll-terminal-to-ritual-state/acceptance.md) 记录编辑器和工坊升阶接入。
- 操演阵成型后即可派工。从核心「编排任务」创建同维度移动图，在任务页启动一次或轮班任务。按流程边依次飞行，每轮预留全部费用，每个移动节点开始时消耗 1 灵力。完成即释放指派，返航途中可接单。暂停保留位置、指派和库存，停止退还未用预留。
- `DollJobLedger` 在每维度的 `gensokyou_doll_jobs.dat` 保存任务、余额、托管栈与代次。`DollWorkshop` 在派工者离线、工房卸载后继续推进。每维度每 tick 最多轮转 16 座工房。暂停、缺灵和无人可派的任务等命令或资源变化唤醒，`HOME_PENDING` 等核心与工位重新可用后对账。
- `DollJourney` 以 6.4 格/秒飞行，64 格后使用分段开方时间，两端各保留 4 格演出。`DollTickets` 全服按维度和目标区块去重，最多同时持有 8 个目标，每 tick 新增 1 个。单次加载限 1200 运行 tick，超时后间隔 40、80 tick 自动重试。`DollFlights` 在可追踪的近端维护唯一投影。
- 物品、坐台、终端头像和外勤人形共用七色外观和四组配饰。离台工位显示同色丝光，提线从本台 locator 连接上身。双手和九格背包在封存、出勤、归台、迁移和真实撤销时按同一身份交接。
- 灵仪工坊三阶成本为 45 / 49 / 81 件。3～5 阶仪式石依次由 T2 / T3 / T4 造化的 24 / 32 / 40 供位接续。升阶保留任务库、绝对世界目标、原凭证、组件和结余，迁移后重新部署人形并启动。高阶选材按 `provisional-high-tier` 登记。

三阶布局由 `design/doll-orchestration/export_runtime.py` 导出到 `doll_orchestration_t{3,4,5}.json`。`BuiltinModelRituals.dollOrchestration()` 声明 `toggleable=false`，`ModBlocks.DOLL_ORCHESTRATION*` 和 `ModBlockEntities` 登记共享核心、代理与工位。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/doll-orchestration/build_doll_orchestration.py`
  - 源模型：`design/doll-orchestration/doll_orchestration_t3.bbmodel`（T3 爱丽丝提线工房）、`doll_orchestration_t4.bbmodel`（T4 魔导傀儡剧场）、`doll_orchestration_t5.bbmodel`（T5 七色大歌剧院）、`doll_orchestration_all_tiers_lineup.bbmodel`
  - 共享图集：`design/doll-orchestration/doll_orchestration_atlas.png`（256×256 RGBA）
  - 预览与定位图：`preview_t3.png`、`preview_t4.png`、`preview_t5.png`、`preview_all_tiers_lineup.png`、`preview_t5_interior.png`、`preview_architecture.png`（楼梯剖看/屋面特写）、`slot_map.png`、`slot_map_floors.png`、`stats.json`
  - 原点/朝向：16 单位/格，Y 向上，Anchor `(0,0,0)` 在中央指挥台基座底面中心，`+Z` 为南侧主入口正面。
  - 分区契约：
    - **静态主体**：底座台基、中央指挥谱台（核心菜单可达）、欧式白墙木构柱廊与蓝绿铜瓦屋顶、分层回廊楼板与护栏、东西侧宽体楼梯、全部工位台体 `pedestal_body_<id>`（每台底座+立柱+八角丝绒托盘+小丝结归入同一 authored 槽组，供导出单个完整长方体选中框）。
    - **动画装饰**（不占世界格碰撞，均位于高空净空之上）：七色绕线轴架（T3 1 组 7 轴 / T4 2 组 14 轴 / T5 7 组 49 轴，往复卷绕 ±22°）、悬吊傀儡操偶十字木架（T3 6 枚 / T4 8 枚 / T5 12 枚，±6.5° 倾摆）、剧场暖灯（T3 2 盏 / T4 4 盏）、T5 中央七色华盖主吊灯（±1.6 单位呼吸微浮）。
    - **真实供物与净空**：`slot_<id>` 位于各工位托盘正上方（`floor_y + 20`，静止零位移轨道），盘面上方保留 ≥ 2 格净空供真实人形展示；预览假物统一命名 `preview_item_*` 仅用于满盘渲染对比，不作为真实槽位。七色丝线仅为视觉装饰，不限制任何工位任务类型。
    - **行走碰撞与可达性（源设计）**：保留南侧主入口。T4 / T5 东西外翼楼梯宽均为 **28u**（1.75 格），每层高差 56u，以 **7 级 × 8u** 半格踏步连接；T4 梯道中心 R=152u、T5 R=166u，转向平台位于 ±150°（1F）、±90°（2F）、T5 ±42°（3F），平台/入廊桥道等高。桥道只覆盖回廊外沿至楼梯平台内缘的净隙，踏步在平台分界处衔接。主行走带为 T3 R=50u，T4 1F R=80u / 2F R=90u，T5 1F R=80u / 2F R=92u / 3F R=108u。楼梯出口的外栏杆让位，回廊内栏杆连续；工位与支柱避开通道。`circulation.json` 给出真实路径和行走表面名称，楼梯踏步/平台/桥道/楼板需单独导出简化碰撞，不能把整翼或纯视觉件填成整格实体。
    - **屋面衔接**：檐口、坡面与中央采光鼓座采用同组八角控制边；每阶共 6 条坡面→鼓座接缝精确重合，封闭屋面网格零敞口；青铜压脊沿实际共边布置。保留前方舞台开口与 T5 灯楼尖顶。
- 每个工位只接收一只人形，手动、核心代理、模型代理与业务写入共用许可。台体选中框覆盖底座、立柱与托盘，跨格保持完整。模型 `idle` 和人形姿态分别由布局与实体控制器驱动。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T3 | `gensokyou:doll_orchestration_t3` / v1 | 16 / `slot_0..15`，1F 马蹄弧 | `idle` (6.0s 无缝循环) | `doll_orchestration_t3.bbmodel` + runtime export |
| T4 | `gensokyou:doll_orchestration_t4` / v1 | 32 / `slot_0..15` 1F + `16..31` 2F | `idle` (6.0s 无缝循环) | `doll_orchestration_t4.bbmodel` + runtime export |
| T5 | `gensokyou:doll_orchestration_t5` / v1 | 64 / `slot_0..15` 1F + `16..39` 2F + `40..63` 3F | `idle` (6.0s 无缝循环) | `doll_orchestration_t5.bbmodel` + runtime export |

## 接入待办（按实际范围勾选）

- [x] 三阶 `slotOrder` 为 `0..15 / 0..31 / 0..63`，核心位于中央指挥台。运行资产含三阶工位 locator、碰撞采样、完整台体选中框、背包 OBJ 与缩略图。
- [x] 独立 RitualRules、四角色方块、共享核心组件、创造栏、三阶工坊配方与升级已登记。
- [x] JEI 通过 `RitualWorkbenchCategory` 读取服务端配方。指导书含派工、远行、迁移、三阶参数和配方页，已核对语言键与各阶进度门槛。
- [x] T3 / T4 / T5 部署、指派、托管、票据、移动、多人命令、迁移故障与重启恢复已有运行证据。
- [x] 三阶四朝向空台与各层满台、坐姿、起飞、悬停、归台、近远提线和终端截图已核对。
- [ ] 另验 T4 / T5 楼梯行走、逐层步行到达工位和收回再放的完整玩家操作。`circulation.json` 保留 `runtime_collision_verified=false`。

## 模型源与工具定位

- `build_doll_orchestration.py` / `architecture.py`：重建三阶屋面，替换 T4/T5 外翼楼梯，修正墙段端点与柱线错位；T4 二层、T5 二/三层调整工位分布以留门洞，不改 16/32/64 数量、ID 分组或 6s `idle`。上层回廊楼板使用连续闭合网格，桥道止于主楼板边缘和楼梯平台内缘、踏步端点贴合平台分界；重新生成模型、并排图、特写和按真实路线绘制的楼层图。
- `circulation.json` 提供简化行走碰撞来源、玩家动线路径与屋面接缝。
- `test_architecture.py`：回归覆盖墙堵楼梯入口、入口桥道缺失、屋面/鼓座接缝张开、上层楼板连续性与楼梯桥道边界；以上几何缺陷必须使校验失败。
- 已有用户工作：保留 `design/doll-orchestration/` 原有旧阵蓝图、任务编辑器与人形预览图（未修改/未删除）。
- 输入变化检查：已将 `docs/model-ritual-design-briefs.md` 中 `doll_orchestration_circle` 从待建模主表移至“已有模型源”。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| 五期组合与有界循环 `test --tests '*Doll*' verifyNoTestContent`、`runDollTerminalGameTest`、`runDollRuntimeProbe`（`subroutine-save` → `subroutine-resume`）、`lang_audit.py`、`openspec validate ... --strict` | 25 套件 147 项单测与 31 项 required GameTest 通过；新进程恢复第 2/3 项并完成第 3 项，`spent=7 reserved=0`；综合图 4,030 字节 | T3 实机与专服重启、T3–T5 回归 | [五期验收](../../openspec/changes/archive/2026-12-15-add-doll-subroutines-and-loops/acceptance.md) |
| 四期条件与逻辑 `test --tests '*Doll*'`、`verifyNoTestContent`、`runDollTerminalGameTest`、`conditions`、`condition-save` → `condition-resume` | 20 套件 121 项单测与 30 项必测 GameTest 通过。实机有箱与无箱均 5 步 9 灵，未就绪停在第 2 步。移走箱子后新进程沿原路径完成 | T3 实机、专服重启与账本回归 | [四期验收](../../openspec/changes/archive/2026-12-15-add-doll-conditional-flow/acceptance.md) |
| 二期赋值与运算 `test --tests '*Doll*'`、`runDollTerminalGameTest`、`verifyNoTestContent`、`lang_audit.py`、`openspec validate add-doll-variable-operations --strict` | 18 套件 92 项单测全通过；28 项 required GameTest 全通过（0 跳过）；资源检查、语言审计与规格严格校验通过。实机 `variables` 回归与 `operations`（卡库/运算卡对话框、覆盖 90→106、默认 80→96、执行记录 `PASS`）通过，日志 `20261215-153740-runClient.log` | 服务端全量、T3 实机 | [二期验收](../../openspec/changes/archive/2026-12-15-add-doll-variable-operations/acceptance.md), [运算卡对话框](../../openspec/changes/archive/2026-12-15-add-doll-variable-operations/evidence/operations-card.png), [执行记录](../../openspec/changes/archive/2026-12-15-add-doll-variable-operations/evidence/operations-record.png), [默认路线](../../openspec/changes/archive/2026-12-15-add-doll-variable-operations/evidence/operations-default.png) |
| 一期任务变量 `test --tests '*Doll*' runDollTerminalGameTest verifyNoTestContent`、客户端 `variables` 与双端、专服 `save` → `resume` | 70 项单测、27 项 required 全通过，0 跳过。六类入参、同版本重派、两端争用及 v3/v4 同世界重启通过 | T3 实机、T3–T5 回归 | [一期验收与截图](../../openspec/changes/archive/2026-12-15-add-doll-task-variables/acceptance.md) |
| `python design/doll-orchestration/build_doll_orchestration.py` | 源模型生成，绕序/选中框分组双射/同层间距/`idle` 无缝断言；通行校验覆盖楼梯、平台、桥道和各层回廊，玩家宽 0.6 格、高 1.8 格，横向额外留 1u 余量，按脚印支撑面检查全身与约 30u 头顶空间；结果见本轮 `stats.json` | T3 / T4 / T5 | `stats.json`, `circulation.json`, `preview_t3.png`, `preview_t4.png`, `preview_t5.png`, `preview_all_tiers_lineup.png`, `preview_t5_interior.png`, `preview_architecture.png`, `slot_map.png`, `slot_map_floors.png` |
| `python design/doll-orchestration/build_doll_orchestration.py --check` | 只读复核已生成模型、图集、统计和动线交接与生成器一致，并重跑几何通行/屋面接缝校验 | T3 / T4 / T5 | `stats.json`, `circulation.json` |
| `python -m unittest discover -s design/doll-orchestration -p test_architecture.py -v` | 6 项回归通过：堵墙、断桥、屋面接缝偏移检测及楼板/桥道/踏步边界检查 | T4 / T5（通用建筑检查） | `test_architecture.py` |
| `python design/doll-orchestration/export_runtime.py` 与 `--check` | T3/T4/T5 layout、OBJ、选中框、图集与 GUI 缩略图已生成并通过逐字节校验；槽数、locator、selection ID 等断言通过 | T3 / T4 / T5 | `src/main/resources/data/gensokyou/model_rituals/doll_orchestration_t{3,4,5}.json` |
| `python tools/model_ritual_items.py --check` | 93 个变体、71 条配方及共享物品检查通过 | 含 T3 / T4 / T5 | `assets/gensokyou/models/item/{model_ritual_core,packed_ritual}.json` |
| `python tools/model_ritual_selection.py --check --only doll_orchestration_t3 doll_orchestration_t4 doll_orchestration_t5` | 112 个单一完整选中框通过 | T3 / T4 / T5 | 三阶台体导出 |
| `compileJava,processResources,verifyNoTestContent,test` 经 Gradle wrapper | 人形 49 项、书页与配方 9 项 JUnit 全通过，0 跳过。发布包检查通过 | 运行与资源 | `build/agent-logs/20261213-180257-compileJava_processResources_verifyNoTestContent_test.log` |
| `runDollTerminalGameTest` | 原世界复跑通过全部 25 项 required，含同 tick 去重、迁移回滚和多方共享票 | T3 / T4 / T5 | `build/agent-logs/20261213-180401-runDollTerminalGameTest.log` |
| `runDollRuntimeProbe` 的 `save` → `resume` | `handoff4` 两个独立进程完成离线飞行、票据重建、归台唤醒和两份 11 格库存对账，余额保持 17 | T3 | `build/doll-runtime-probe/{save,resume}.txt` |
| `runDollRuntimeProbe` 的 `stress` 阶段 | 9 组共 336 次抵达，每次实耗 1，结束时队列和持票均为 0 | 16 / 32 / 64 | `build/doll-arrival-probe/stress.txt` |
| 客户端 `visual`、`controls`、`hands` 和 `runtime` → `reload` | 四朝向、物品、近远移动、七色头像、暂停与界面状态、重启接续通过 | T3 / T4 / T5 | `build/doll-terminal-acceptance-*/doll-terminal-report.json` |
| `dual-host` 与 `runDollTerminalGuest` | 双端同核竞争、命令回执、停止标记、任务选择、缓存和人形更新通过 | 两个真实 TCP 客户端 | `build/doll-terminal-dual/{host.pass,guest.pass,guest.synced}` |

## 剩余风险与交付边界

- 已实现：修正后的 T3/T4/T5 三阶 `.bbmodel` 源模型、原 256×256 共享图集、全套渲染预览与楼层动线图、建筑特写和离线通行/屋面共边检查。静态尺寸以 `stats.json` 的 X/Y/Z 为准；其中 `anim_max_blocks` 是预览器固定余量估计，非逐帧采样的最大动画包络，实际导出须按装饰轨道复核。
- 自动验证：源模型绕序、选中框分组双射、同层最小间距（T5 ≥20.08u）与 `idle` 首尾无缝；新增玩家脚印支撑/全身净空及屋面共边断言，并附 3 项缺陷注入回归。
- 任务库现开放同维度移动。跨维度目标保留原坐标，启动时提示对应节点。未来工作动作、机器交互和人形生存合成配方由后续变更处理。
- 目标区块在接近时按需加载。首次生成地形时存在长 tick，实测范围、采样口径与复测命令见运行验收。实际楼梯动线、JEI 和指导书逐页实机截图仍待单独核对。
