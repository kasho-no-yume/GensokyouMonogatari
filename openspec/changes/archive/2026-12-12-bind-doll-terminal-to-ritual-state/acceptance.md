# 验收计划与证据记录

本文逐项保留验收计划和实际证据。未标记通过的检查继续待验收。

## 1. 本轮交付判定

本轮完成表示：现有七色 GUI 使用真实仪式数据；可持久创建、查看和编辑移动占位任务；任务随迁移和升级保留；所有世界目标均有明确绝对含义；执行待接入的状态在客户端与服务端一致。

本轮新任务没有移动执行、返航或世界提线。不得以按钮在客户端变为「运行中」证明实际运行。后续运行层采用 `design.md` 第 10 节的已确认契约单独验收。

## 2. 推荐验收样本

| 样本 | 数据设置 | 用途 |
|---|---|---|
| A：T3 操演阵 | 16 台，逻辑台位 1／4／16 有真实人形；各自不同外观和库存 | 空台、逻辑编号、真实详情 |
| B：独立 T3 操演阵 | 独立空任务库，缓存与 A 不同 | 仪式隔离 |
| C：T4／T5 操演阵 | 32／64 台，存在中间空台及首末台人形 | 台数、分页、编号和有界同步 |
| 占位任务甲 | 一次模式，开始→移动→结束，已知维度的世界目标 | 单任务持久化 |
| 占位任务乙 | 轮班模式，两个移动节点、不同世界目标，图位置刻意错开 | 多节点、连接、模式及图布局保留 |
| v1 输入 | 带原宿主来源的相对目标草稿、已完成记录、真实实耗 | 旧数据导入 |
| 待处理输入 | 缺失来源、未知节点或超过新编辑限长的原文 | 原文保全与错误反馈 |
| 两位查看者 | 均有 A 交互权限；另准备权限／距离失效状态 | 同步、冲突和访问生命周期 |

样本中的物品由测试准备或真实玩家放入，不由正式终端自行生成。世界目标选择明确值并在记录中保留原维度、位置和面向；不以核心相对位置描述预期。

## 3. 数据与占位卡矩阵

| ID | 操作／触发 | 预期 | 证据 |
|---|---|---|---|
| S01 | 从新核心的编排入口进入 | 空任务库、空白结构图、只有移动工作卡 | 实机截图＋服务端摘要 |
| S02 | 创建任务甲和乙，关闭重开 | 同 ID、版本、模式、节点位置、连接和目标 | 创建回执＋重开比对 |
| S03 | 保存后退出世界并重载 | 最后确认的草稿和任务逐项相同 | NBT 往返或 GameTest＋实机 |
| S04 | 在 A 创建后打开 B | B 保持自己的空库及缓存 | 双核心截图／断言 |
| S05 | 甲创建，乙正查看 A | 两端自动收敛到同一任务及计数 | 双客户端记录 |
| S06 | 两人基于同 revision 保存不同草稿 | 首次成功；后次冲突且本地缓冲保留 | 两端回执＋缓冲截图 |
| S07 | 重发同一创建请求，再跨重载重发 | 只生成一个任务，返回同 ID | 持久化／协议测试 |
| S08 | 任务库达到容量，再创建 | 拒绝新建，原定义全部保留 | 服务端断言 |
| S09 | 点击启动或直接发送启动请求 | 执行待接入，任务未启动，实体／占用／缓存不变 | 前后状态快照 |
| S10 | 查看占位预估和记录 | 实耗 0，运行上界待接入；无假执行步骤 | 界面＋服务端值 |
| S11 | 拖动节点、缩放、输入时收到刷新 | 相机、焦点、选择及未提交输入保留 | 实际输入记录 |
| S12 | 待处理旧文档存在时打开其他任务 | 错误局限于对应内容，其他摘要／详情正常 | 专项输入测试 |

## 4. 人形与世界目标矩阵

| ID | 操作／触发 | 预期 | 证据 |
|---|---|---|---|
| D01 | A 部署台位 1／4／16 | 人形数 3／16，编号与 layout 逻辑槽序一致 | 台位／快照对照 |
| D02 | 查看不同真实人形 | 真实身份、颜色与外观说明，不按台号轮换 | 物品组件＋界面 |
| D03 | 查看真实双手和九格背包 | 十一格、数量和组件一致，读取不改库存 | 前后 ItemStack 对照 |
| D04 | 另一玩家增减部署或补充缓存 | 查看者在刷新边界内显示真实值 | 双客户端记录 |
| D05 | C 在 32／64 台含中间空台 | 台号稳定，分页／滚动可达，有界同步 | 实机＋包体检查 |
| W01 | 导入主世界 `(120,64,-30)` 标记 | 图／协议／存档保存该绝对位置及维度 | 文档及包解析断言 |
| W02 | 输入 `(0,0,0)` | 目标为世界原点，不代表核心／空值 | 校验用例 |
| W03 | 导入另一维度标记 | 保存原维度，原区域可辨识该维度 | 文档＋界面 |
| W04 | 保存未加载区块目标 | 保存合法文档，目标区块未被加载 | 加载状态断言 |
| W05 | 输入未绑定「工房入口」 | 明确要求世界目标，不接受为真实位置 | 错误回执 |
| W06 | 旧核心 `(100,64,-30)`、旧偏移 `(20,0,0)` 导入 | 目标仅一次转为 `(120,64,-30)`，原文保留 | 兼容往返测试 |
| W07 | 转换后搬到 `(500,64,500)` 再重载 | 目标仍为原维度 `(120,64,-30)` | 转换标志＋恢复断言 |

## 5. 迁移与升级矩阵

验证前保存源任务库的规范化快照，内容包括实例／任务 ID、图、模式、目标、草稿及定义版本。展开后忽略合法变化的 layout／台数，对这些持久字段逐项比较。

| ID | 操作／触发 | 预期 | 证据 |
|---|---|---|---|
| M01 | 只预览迁移，再取消 | 库、草稿、真实执行、库存和结构原值保留 | 前后快照 |
| M02 | A 打包后同维度平移展开 | 同一长期任务库，停止态，无旧租约 | 事务记录＋恢复断言 |
| M03 | 搬家并改变朝向 | 图与世界目标不平移／旋转 | 字段对照 |
| M04 | 跨维度展开 | 目标仍为源维度原位置 | 字段对照 |
| M05 | 旧活跃执行打包 | 中断记录可查，定义保留，人形库存仅掉一份 | GameTest／守恒检查 |
| M06 | T3→T4 后展开 | 任务完整继承，32 台，新空台不生成假人形 | 升级凭证＋实机 |
| M07 | 未展开连续 T3→T4→T5 | 同凭证任务归属，最终 64 台，原任务字段不变 | 连续升级测试 |
| M08 | 预览结果、结果槽占用或输入失效 | 预览纯读，失败保全输入及任务库 | 制作回归 |
| M09 | 打包／展开／恢复配置故障点回滚 | 原库保全，单一有效仪式，无可用副本 | 故障注入回归 |
| M10 | 同坐标放另一核心后旧窗口提交 | 实例校验拒绝，不修改新仪式 | 陈旧会话测试 |

## 6. 视觉与真实入口验收

- 主基准：物理 1920×1080 全屏、GUI 缩放 2，并记录操作系统缩放及 framebuffer；原终端使用 960×540 设计坐标。
- 复核原有自动 GUI 缩放和另一窗口比例，验证面板等比显示及鼠标命中。
- 从游戏中真实核心面板进入，分别捕获任务页、操形页、坐标输入、人形详情与原有浮层；开发 preview 只作为辅助基准。
- 对照固定区域：顶栏和页签位置、三栏边界、面板素材、固定按钮、头像框、卡框、端口、scissor 和画布缩放。
- 对照数据区域：空库、移动卡、真实库存和待接入反馈属于预期内容变化，不能用恢复假样本来凑相同截图。
- 缺少银色头像／完整外观展示、世界提线和模型外勤表现分别登记；资源或布局需要改变时向用户报告。

## 7. 验证命令与记录要求

应用阶段所有 Gradle 调用使用仓库 wrapper，例如：

```pwsh
.\tools\gradle_task.ps1 compileJava -Filter 'error:|BUILD'
.\tools\gradle_task.ps1 test -Filter 'FAILED|error:|BUILD'
.\tools\gradle_task.ps1 runClient -NoWait
```

定向测试、专服和 GameTest 参数按届时 wrapper 与现有测试入口调用。记录实际完整命令、退出码和 `build/agent-logs/` 路径；wrapper 超时返回 124 时跟进已有后台日志，不重复启动。

下方分别记录提案时的基线和应用阶段的实际验证。截图、日志及测试报告均来自隔离的验收目录。

## 8. 后续运行层交接

| 后续能力 | 必须验证的行为 |
|---|---|
| 通用移动 | 世界动作自动前往绝对工作点，玩家无需另放正式移动卡 |
| 到达即完成 | 临时移动执行到达后完成任务并释放调度占用 |
| 空闲返航 | 返回原台途中仍可被分派，UI 空闲与调度一致 |
| 途中接单 | 原投影从当前位置改向新目标，同一 doll ID 不生成第二本体 |
| 无人值守 | 玩家关闭界面、离开、离线后加载中的仪式继续工作 |
| 卸载恢复 | 冻结／恢复按动作类别处理，无 GUI 强加载和离线补算 |
| 模型外勤 | 飞行时台上隐藏本体，实际位置和物品提取边界一致 |
| 世界提线 | 按实际人形和仪式关系表现，独立于任务画布连线 |

这些条目在本轮占位验收中保持「后续」，不以已有直飞函数或开发样例替代实际结果。

## 9. 已有验证记录

### 实施输入与基线（2026-12-12）

- 源码基线：`9088d5239c9c837d0c3432076a14e119a2d2f3f1`，保全开工时其他功能的未提交改动。
- `DollTerminalAcceptance` 经真实形成的 T3 模型核心、服务端右键交互、传统 `RitualCoreScreen` 的实际编排按钮及网络打开终端，捕获任务／操形两页。已打开两张 PNG 核对。
- 环境：MC 1.21.1、NeoForge 21.1.248，framebuffer 1920×1080，GUI scale 2，logical 960×540，`zh_cn`；窗口模式 `fullscreen=false`。本轮前后对比使用同条件，物理全屏仍待单独复核。
- 命令：`& .\tools\gradle_task.ps1 compileJava -Filter 'error:|BUILD'`，退出 0；日志 `build/agent-logs/20261212-170939-compileJava.log`。
- 命令：`& .\tools\gradle_task.ps1 runClient -PdollTerminalAcceptance=baseline -TimeoutSec 300 -Filter 'error:|BUILD|DOLL-TERMINAL|FAIL|PASS'`，退出 0，`[DOLL-TERMINAL] PASS`；日志 `build/agent-logs/20261212-171111-runClient.log`。
- 证据目录：`build/doll-terminal-acceptance-baseline/`，报告 `doll-terminal-report.json`，截图 `screenshots/doll-terminal-baseline-{core,tasks,editor}.png`。
- 实际输入：新建隔离世界的 T3 核心长期库为空；真实台位 1、4、16 部署三个人形。正式 GUI 仍构造九条演练任务、补货示例图和本地状态，作为待替换的内容证据。
- 旧数据事实：当前 `DollWorkshopState` 为 v1，正常存档有 `Draft/Revision/Tasks`，迁移只保留 `Draft/Revision`，没有可从旧迁移凭证恢复的任务列表。已存在的 v1 测试源和旧文档保留，以原始 source 构造兼容回归；本轮未读取或修改用户正在游玩的世界。
- 槽序：layout T3/T4/T5 authored `slotOrder` 为 0..15 / 0..31 / 0..63；旧 runner 的世界位置排序须移除，GUI／摘要使用 layout 逻辑序。
- 实现边界：新建仅 move + start/end；图／任务库管理和真实状态读取可用，执行声明 false；启动／继续／重试由服务端拒绝。运行层交接沿用第 8 节。

- 2026-12-12：`openspec validate bind-doll-terminal-to-ritual-state --strict` 通过。
- 提案时 OpenSpec 状态：proposal、design、specs、tasks 四项产物均完成，满足进入应用阶段的文档依赖；当时 48 项实现任务尚未开始。
- 文档检查：9 份 Markdown、5 份 delta spec、24 条 Requirement、68 个 Scenario；场景格式、任务编号唯一性、UTF-8 BOM 和行尾空白检查通过。

### 应用与续接验证（2026-12-12）

| 验证 | 结果 | 日志／证据 |
|---|---|---|
| `& .\tools\gradle_task.ps1 compileJava -Filter 'error:|BUILD'` | 退出 0，服务端与客户端源码编译通过 | `build/agent-logs/20261212-191449-compileJava.log` |
| `& .\tools\gradle_task.ps1 test --tests '*Doll*' --tests '*Migration*' --tests '*RitualWorkbenchRecipeResourceTest' -Filter 'FAILED|error:|BUILD'` | 退出 0；21 个 suite、72 个测试、0 failure/error/skipped | `build/agent-logs/20261212-191633-test.log`；`build/test-results/test/` |
| `& .\tools\gradle_task.ps1 runDollTerminalGameTest -Filter 'error:|BUILD|DOLL-TEST|required tests|failed|FAIL'` | 退出 0；专服加载并通过全部 9 个 required 测试 | `build/agent-logs/20261212-191632-runDollTerminalGameTest.log` |
| `& .\tools\gradle_task.ps1 runClient -PdollTerminalAcceptance=dual-host -Filter 'error:|BUILD|DOLL-DUAL|FAIL|PASS'` 与 `& .\tools\gradle_task.ps1 runDollTerminalGuest -Filter 'error:|BUILD|DOLL-DUAL|FAIL|PASS'` | 两个进程均退出 0，真实 TCP LAN 客户端两端 PASS | `build/agent-logs/20261212-191251-{runClient,runDollTerminalGuest}.log`；`build/doll-terminal-dual/{host,guest}.pass` |
| `& .\tools\gradle_task.ps1 runClient -PdollTerminalAcceptance=state -Filter '\[DOLL-TERMINAL\]|^BUILD |error:|^FAILURE'` | 退出 0；真实入口与新增刷新回归全部 PASS，1920×1080、GUI scale 2、zh_cn | `build/agent-logs/20261212-192457-runClient.log`；`build/doll-terminal-acceptance-state/screenshots/` |
| `& .\tools\gradle_task.ps1 runDollTerminalReload -Filter '\[DOLL-TERMINAL\]|^BUILD |error:|^FAILURE'` | 退出 0；新客户端进程实际重载上一阶段世界，`actualWorldSaveReload=PASS` | `build/agent-logs/20261212-192715-runDollTerminalReload.log`；`build/doll-terminal-acceptance-state/doll-terminal-report.json` |
| `& .\tools\gradle_task.ps1 verifyNoTestContent -Filter '^BUILD |error:|^FAILURE|test content'` | 退出 0；发布 jar 的测试代码／资源排除检查通过 | `build/agent-logs/20261212-192638-verifyNoTestContent.log` |
| `python tools/lang_audit.py` | 退出 0；静态 Java／数据键完整，动态前缀按现有方式人工核对 | 本次工具输出 |
| `openspec validate bind-doll-terminal-to-ritual-state --strict` 与范围内 `git diff --check` | 均退出 0；15 个本变更文档／新增源码 UTF-8、BOM、行尾空白检查通过，48 个任务编号唯一 | 本次工具输出；前后续规格衔接见下方交接 |

专服 9 项包括：共享草稿与冲突、权限／距离／超时／旧实例、占位执行拒绝和真实库存、T3/T4/T5 槽序与满容量包体、迁移与工坊连续升阶回滚、跨维度转向、旧执行清理与人形库存一次性掉落。连续升阶测试通过 `RitualWorkbenchRecipe.assemble()` 和实际 `RitualCraftingWorkbenchMenu.act()`，逐项比较完整 Library NBT、凭证、组件和账本；覆盖预览纯读、结果槽占用、缺料、打包／展开故障和已结算重复凭证拒绝。

双客户端覆盖 S04/S05/D04、查看者离线、权限／距离失效与重开。外部缓存由 5000 变为 5777，台位 1 清空、台位 4 新部署；另一端经摘要心跳收敛。截图 `build/doll-terminal-acceptance-dual-guest/screenshots/doll-dual-guest-{received-host-task,external-deployment-cache,independent-core,permission-expired,distance-expired}.png` 和 host 对应截图已留存；已打开核对外部部署／缓存与距离失效两张截图。

首次真实入口流程已有 PASS：`build/agent-logs/20261212-181332-runClient.log`，覆盖新建、目标 `(120,64,-30)`、创建、关闭／重开、只读任务图、副本、十一格详情、当前 Screen／相机／参数焦点保留。续接增加了选中库存外部编辑／换人形自动刷新、任务搜索与视图保留、延迟响应拒绝，以及真正退出进程后的世界重载验收。

续接真实入口回归 `20261212-192457-runClient.log` 验证：选中人形 4，实际点击「未启动／已停止」筛选并输入「移动」，收到外部缓存和库存刷新后 Screen、页签、任务／人形选择、筛选、搜索控件本身／焦点、各滚动值保持；相机和未提交参数在前序步骤保持。背包钻石 17→19 的外部修改自动刷新，同台更换人形后显示新身份与绿宝石库存。旧序号摘要、其他实例响应和未知 request ID 的回执均未改变当前视图。截图 `doll-terminal-state-{input-refresh,search-inventory-refresh}.png` 已打开核对。

世界重载回归 `20261212-192715-runDollTerminalReload.log` 由新 JVM 读取上一阶段实际存盘的世界，从真实核心入口打开，核对 2 个长期定义及草稿目标主世界 `(120,64,-30)`。截图 `screenshots/doll-terminal-reload-disk-reload.png` 已打开核对，重载报告及原 state 阶段的完整日志分别留存。两阶段共用报告路径，当前 JSON 是 reload 阶段；state 阶段结果以 `20261212-192457-runClient.log` 为准。

历史失败已分别复核：早期双客户端在距离失效阶段访问空窗口引用，续接改为保留原 Screen 并显式断言，当前双端 PASS；旧重载停在首次无障碍引导页，续接处理该页和实验世界确认并保存测试选项，当前真实重载 PASS。此前失败日志保留，不作为通过证据。

### 上一轮配方缺口（本轮已接续）与后续运行交接

上一轮任务 7.4 保持未完成：当时唯一成本源 `tools/data/ritual_workbench_costs.json` 中三个人形 layout 均为 `recipe_status=pending-independent-design`、`costs=[]`，正式资源中没有人形 T4/T5 工坊配方。上一轮用 GameTest 内存配方覆盖原有升级事务；本轮续接后改为读取已发布的正式配方，结果见下一节。

旧真实任务通过 `legacy=true`、原 ID 对照、原文、实际 Status/Pc/CostSpent 与迁移中断记录展示；新占位定义为 UNSTARTED，实耗为 0。已完成旧任务保留实际结果，活跃旧执行在迁移导出时形成 CANCELLED / migration_interrupted 记录，展开后执行队列和租约为空。

后续运行层继续由 `add-doll-orchestration` 承接，具体入口与缺口如下：

| 入口 | 当前事实 | 后续验收 |
|---|---|---|
| `DollWorkshopState` 的 `WAITING_OWNER` 分支 | 旧运行器仍依赖原派工者在线 | 使用持久仪式作业上下文，玩家离线时加载中的仪式继续推进 |
| `DollWorkshopState.complete()`、`DollFlights.release()` | 现有完成路径释放并删除投影 | 完成时释放任务占用，保留同一人形空闲返航，途中可从实际位置接单 |
| 公共图与 `DollWorldTarget` | 仅开放绝对目标移动占位管理 | 世界动作自带前往目标能力，移动到达即完成 |
| `RitualPedestalRenderer` 的模型台位分支 | 早于 `dollWorking` 判断直接渲染 held 并返回 | 外勤时隐藏台面本体，区分可接单与可提取，保证同一 doll ID 单库存／单投影 |
| 世界提线与区块卸载 | 本轮登记表现和生命周期契约 | 按真实实体关系绘制提线；卸载冻结，恢复按动作类别重验 |

前置 `replace-doll-terminal-ui` 的布局、素材、相机和手势继续作为视觉基线；正式入口的演练条款由本变更的真实状态能力接续，显式 preview 仍可使用旧演练。该前置变更及后续运行变更的原文保留。

视觉验收边界：物理全屏及其他宽高比的独立复测仍按视觉章节登记，当前实机证据使用 1920×1080 窗口、GUI scale 2、zh_cn。头像银色／完整外观、无人值守运行、返航途中接单、提线与模型外勤按后续交接推进。

### 正式配方续接（2026-12-12，任务 7.4）

用户继续最后一项后，目标配方与必需的石材生产来源纳入本变更。正式配方以 `tools/data/ritual_workbench_costs.json` 为唯一成本源，高阶均登记为 `provisional-high-tier`；其余仪式的待设计阶级维持原状态。

| 配方身份 | 件数／中心输入 | 来源与发现入口 |
|---|---|---|
| `gensokyou:doll_orchestration_t3` | 45 件，严格空组件通用核心 | 7×7 去四角，同阶石材／变种、祭品台、线／白羊毛／魔木／星银；工坊与指导书 |
| `gensokyou:doll_orchestration_t4` | 49 件，同仪式 T3 核心身份 | 7×7，同阶石材／变种、祭品台、线／魔木／星银／紫水晶；工坊与指导书 |
| `gensokyou:doll_orchestration_t5` | 81 件，同仪式 T4 核心身份 | 9×9，同阶石材／变种、祭品台及提线／布偶主题材料；工坊与指导书 |

来源核实发现 3～5 阶石原先缺生产入口，故接通 `zaohua_stone_t3/t4/t5`：分别 24／32／40 供位、60000／180000／540000 灵力，每次产 4 件；原料使用前一阶石与当前资源／精炼／大妖精碎星链可得材料。造化生产按容量完整匹配，先制石再升造化，来源图覆盖循环依赖反例。新增线的原版来源登记，碎符卡星来源复核 `BigFairyEntity.starDropCount()` 和父类的真实掉落调用。

| 命令 | 结果 | 证据 |
|---|---|---|
| `python tools/ritual_workbench_recipes.py` 与 `--check` | 生成及校验通过，71 条正式配方、21 个待设计阶级 | 三条 `data/gensokyou/recipe/doll_orchestration_t*.json`，目标书页 |
| `python tools/audit_ritual_crafting_sources.py --write` 与 `--check` | 全部 71 条正式配方逐阶段可达 | `docs/ritual-crafting-material-audit.md` |
| `python -m unittest discover -s tools -p test_ritual_crafting_sources.py -v` | 8 项通过，含高阶来源与自身前置循环反例 | 本轮工具输出 |
| `& .\tools\gradle_task.ps1 runDollTerminalGameTest -Filter 'DOLL-TEST|^BUILD |error:|required tests|^FAILURE'` | 退出 0，全部 13 个 required 测试通过 | `build/agent-logs/20261212-201119-runDollTerminalGameTest.log` |
| `& .\tools\gradle_task.ps1 runRitualWorkbenchGameTest -Filter '^BUILD |error:|required tests|^FAILURE|FAILED|ERROR'` | 退出 0，全部 22 个 required 测试通过，加载并合成 71 条正式配方 | `build/agent-logs/20261212-201119-runRitualWorkbenchGameTest.log` |
| `& .\tools\gradle_task.ps1 test --tests '*RitualWorkbench*' --tests '*RitualRecipe*' --tests '*DollTaskLibrary*' --tests '*ZaohuaModelTest*' -Filter 'FAILED|error:|^BUILD |^FAILURE'` | 串行重跑退出 0，7 个 suite、54 项测试，0 failure/error/skipped | `build/agent-logs/20261212-201616-test.log`；`build/test-results/test/` |
| `& .\tools\gradle_task.ps1 verifyNoTestContent -Filter '^BUILD |error:|^FAILURE'` | 退出 0，发布产物测试内容排除检查通过 | `build/agent-logs/20261212-202200-verifyNoTestContent.log` |
| `python tools/lang_audit.py`、`openspec validate bind-doll-terminal-to-ritual-state --strict`、范围内 `git diff --check` | 全部退出 0；正式配方、书页、中英文与规格衔接校验通过 | 本轮工具输出 |

正式配方回归同时验证：每种材料由工坊真实自动填料；多任务／草稿经过 T3→T4 或 T3→T4→T5 后 Library NBT 逐项相同；5000 缓存原值保留；原凭证和自定义名保留；展开分别 32／64 台且新台为空；未启动占位任务仍无执行帧；预览纯读、缺料／结果占用拒绝、打包／展开故障回滚和已结算重复凭证均有断言。新增石材测试使用原造化业务，在对应 24／32／40 供位实际支付完整费用并仅产出一次 4 件石材。

本轮初次编译因新增测试的 `SpiritCoreItem` 包路径写错失败，修正为已有 `spirit` 包后，两组专服与后续编译均通过；初次 JUnit 因多个 Gradle 同步 `build/resources` 发生文件哈希冲突中断，串行重跑通过，来源 OBJ 保持完整。对应失败日志保留，以上表格仅引用最终成功证据。

实现任务最终进度 **48／48**。本轮新增配方沿既有高阶暂定选材状态发布；完整实际执行、无人值守、返航与提线继续按后续运行交接验收。
