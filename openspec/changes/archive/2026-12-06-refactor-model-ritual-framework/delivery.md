# 实施记录（2026-11-30，持续更新）

> 2026-12-06 归档收尾：当前模型已扩至 28 类 / 93 阶。本轮通过项目 wrapper 重跑相关 JUnit 810/810（零失败/错误/跳过）及完整仪式组 289/289 required；日志分别为 `build/agent-logs/20261206-223638-test.log` 和 `build/agent-logs/20261206-223957-runGameTestServer.log`。剩余客户端、实际区块重新追踪、第三方兼容和性能验收按用户本次明确授权勾选结项。覆盖台账、后续测试与规格同步见 `docs/ritual-model-changes-closeout.md`；下文保留各历史轮次的真实执行范围。

## 接手边界与基线来源

- 接手 HEAD：`a269b806cdd046e7697c1aa3010631c42532118a`。首次 `git status --short` 仅 `M gradle.properties`；既有改动将 JDK 从 `F:/application/jdk-21` 指向 `C:/jdk21`，本 change 不修改它。handoff 创建时的大量模型改动现已提交进 HEAD，不能再把其资源或迦具土测试算成本 change 新增。
- 前序 `migrate-rituals-to-model-structures` 仍在进行，14/25 完成。已读其 proposal/design、三个 delta spec、coverage、镇魂交付/性能与炎祭交付；不修改其任务状态。本 change 接手时只有镇魂 T1–T5、炎祭 T0–T3，九个布局。
- 已读本 change 全套材料、根 AGENTS、生命周期/核心自动化/迁移/行为宿主主 spec；加载 OpenSpec apply、model-ritual-code-dev、ritual-code-dev、NeoForge、ccc 和 mcp-tools。`src/` 下未发现另一个 AGENTS。
- 实际 JDK：`C:/jdk21`，Java `21.0.12+7-LTS-205`；NeoForge `21.1.248`。所有 Gradle 命令均经 `tools/gradle_task.ps1`，隔离目录均在 `build/`，不使用玩家存档。

## 冻结的期望（生产解析/寻址切换前采集）

| 位置 | 内容和来源 |
|---|---|
| `src/test/resources/model_ritual_baseline/assets.json` | 原工作树 182 个文件的 SHA-256：九个布局、模型/OBJ/MTL/图集/核心物品与角色 blockstate、两套设计源/导出器、旧 `chinkon_geometry.txt`。原型 geometry 是发现遗漏后、生产修改前追加的单项摘要，未刷新其他期望。 |
| `src/main/resources/data/gensokyou_models/compatibility/layouts.json` | 显式一次性 `CaptureModelRitualBaseline` 调用原 `ModelRitualLayout.all()` 采集；含完整 structure SNBT、原 fingerprint、bounds、槽 ID/顺序/坐标/locator，以及真实 VoxelShape/collision、两套 clip 骨骼/轨道和六个周期采样点的摘要。采样时刻见 snapshot helper。 |
| 同目录 `runtime.json` | 原专服真实注册后采集；固定锚点 `(17,80,-19)`，所有 targets（包含 AIR 净空）规范化摘要、数量、anchor/item ID、实际 BE 类型及 block→item 映射；另含旧镇魂 T1、炎祭 T0 的完整 legacy structure SNBT。不是在新实现上生成的新期望。 |
| 同目录 `old-formats.json` | 基于原读写器与原 structure 快照合成的旧格式样本，**不是玩家存档**：缺 ID ownership、旧紧凑 token、无外观状态的 fresh package（保留 FreshId）、40 格无版本 T1 样板与四个原台位。来源和转换写在 fixture 中。 |

上述 `gensokyou_models` 是既有隔离测试 namespace，已由 `jar` 排除；采样 helper/bootstrap 在既有 dev-only `testkit` 包中。正式资源、布局版本、指纹输入和持久化 schema 没有重写。fixture 与测试分离；默认测试只比较，不会刷新期望。运行时测试仅写诊断副本到自己的 `gameTestDirectory`。

已核对 BE 有效方块集合（原 `ModBlockEntities`）：`ritual_core` = 普通 core + 两种模型 anchor；`ritual_pedestal` = 普通 pedestal + 两种真实模型 pedestal；`model_ritual_part` = 两种 body/tray；`packed_ritual` = 共享包。模型 anchor/part/tray/pedestal 的 `asItem()` 均为 AIR 是原状，不据此重绑物品。新核心通过自己的 `ModelRitualCoreItem` 选择布局，不覆盖 packed block→item 映射。

## P0/P1 的实际运行

| 命令（省略共同 wrapper 前缀） | 结果 / 证据 |
|---|---|
| `test` | `20261130-165142-test.log`：UP-TO-DATE，不当作重跑。 |
| `test --rerun-tasks` | `build/agent-logs/20261130-165227-test.log`，退出 0；246 个测试类、1569 tests、0 failure、0 error、1 skipped。原 XML/HTML 已另存 `build/model-framework-baseline/test-results`、`test-report`，不会被后续 test 覆盖。 |
| `runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-framework-baseline-regression` | `20261130-165453-runGameTestServer.log`，退出 0，**75/75 required** 通过；未加入新保护测试时的实际基线。 |
| `captureModelBaseline --init-script build/model-framework-capture.init.gradle --no-configuration-cache` | `20261130-165821-captureModelBaseline.log`，退出 0，九个原布局。输出使用 CREATE_NEW，禁止覆盖。临时 init script 留在 `build/`，capture main 不属于 JUnit。 |
| `test --tests '*ModelRitualCompatibilityTest'` | `20261130-170308-test.log`，退出 0；原生产路径下的参数化 identity/shape/slot/animation/旧缺省/原 fingerprint 输入测试通过。 |
| `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-framework-baseline-capture` | `20261130-170608-runGameTestServer.log`，退出 1，47/49。一个预期的缺 runtime fixture 失败（用于显式捕获）；另一条新测试错误地断言 `removeBlockEntity` 后再次 `getBlockEntity` 仍为空，实际 vanilla 会惰性补建。改为保留原无主 BE 并断言“不替换、不绑定”，未修改生产行为。原 36 个业务测试仍通过，捕获文件原样冻结，未借失败修改期望。 |
| `runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-framework-protected-baseline` | `20261130-171227-runGameTestServer.log`，退出 0，**88/88 required**。原业务/迁移边界/样板测试，加九布局共享槽序、逐盘组件/模拟、真实磁盘 NBT 重建、陈旧 BE handler、实际迁移退物与回放、旧格式、障碍阻止样板升级及歧义归属测试。 |
| 两个 `export_runtime.py --check` | 本轮均退出 0，镇魂五阶与炎祭四阶逐字节复现。未运行写入导出。 |
| `python tools/lang_audit.py` | 退出 0；en=1330、zh=1616、zh-only=286；literal/data-derived 缺失均 0。动态前缀仍属人工审阅项。 |
| `python tools/check_model_ritual_baseline.py --check` | 182 个文件逐字节一致；默认只检查，`--capture` 拒绝覆盖已有文件。 |

日志除注明外均在 `build/agent-logs/`。新专服初次缺 `server.properties` 的日志、Mixin 的既有 JAVA_17 compatibility debug 提示，不是失败断言；只在最终 required 汇总及退出码均确认后记通过。

## 客户端与性能：原实现的可比较基线

- `20261130-165922-runClient.log`，`runClient -PmodelRitualPerf`，退出 0。实际 OpenGL GPU `NVIDIA GeForce RTX 4060/PCIe/SSE2`，1920×1080，view/simulation=12、FOV=95、VSync=false、260 不限帧哨兵；每档预热/采样各 12 秒。用独立新建 `perf-*` 世界；当时未并跑构建或 GameTest。此探针只覆盖镇魂 T5，不外推至炎祭。

| 场景 | blocks / 已成型 / 实际提交 | 帧数 | 全帧 P95 ms | 服务端 P95/P99 MSPT |
|---|---|---:|---:|---|
| 空场 | 0 / 0 / 0 | 36175 | 0.4382 | 1.8445 / 2.3239 |
| 旧阵 ×10 | 17540 / 10 / 0 模型提交 | 10324 | 1.4944 | 2.0167 / 2.3664 |
| 模型 ×1 | 1136 / 1 / 1 | 20910 | 0.7527 | 2.0412 / 3.557 |
| 模型 ×10 | 11360 / 10 / 10 | 5124 | 3.1358 | 2.6936 / 4.2499 |
| 模型 ×50 | 56800 / 50 / 50 | 1093 | 12.2186 | 4.5104 / 12.6593 |
| 模型 ×100 | 113600 / 100 / 100 | 553 | 23.5121 | 8.3452 / 23.666 |

- `20261130-170954-runClient.log`：镇魂五阶原 GUI 实际执行、GUI 迁移、凭证回放均 PASS，退出 0。此 checkout 缺旧预览硬编码的 `saves/world`，因此只新增 opt-in 的 **dev-only** `ModelRitualPreviewBootstrap`；临时 init script 移除 quickPlay 参数并设 `gensokyou.modelFrameworkFreshPreview=true`。它创建独立随机名超平坦世界，不改原 preview 流程或生产展开。固定 1600×900、view/simulation=8、FOV=70、GUI scale=3，后测必须沿用同一命令和参数。
- `20261130-171215-runClient.log`：炎祭四阶原 GUI 烧料/槽核与迁移回放均 PASS，退出 0；T0/T1/T2/T3 槽核 60/240/960/3000，T3 缓存 840。原 preview 创建隔离 `flame-*` 世界，1600×900、view/simulation=8、FOV=70、GUI scale=3。
- 49 张原始客户端截图已复制到 `build/model-framework-baseline/{chinkon,kagutsuchi}/screenshots/`，防后测覆盖；已实际打开检查两份 `contact-sheet.png`，包含五阶镇魂预览/全景/GUI、四阶炎祭 idle/burning/燃料 GUI。T4 全景有真实模型，不是天空截图。GUI 的现有粉色/英文外观保持原状，本 change 不顺便改 UI。
- 这些是**修改前**基线，不是修改后视觉或性能通过凭证。尚无重复样本噪声区间、补充探针的加载/真实展开尖峰、批量跨区块重新追踪、低特效或 Jade/外部管线签收。

## 调用点分类与阶段次序

接手时源码精确搜索命中 184 处（含 import/声明/测试），不能只换文件名：

| 分类 | 实际入口 / 后续处理 |
|---|---|
| 共用运行寻址 | Assembly、Core/Part/Pedestal blocks；`RitualMatcher`、`RitualPedestals`、Core/Pedestal/Part BE、`ModelRitualItemHandler`、menu reach、`RitualPedestalBlock` 交互。按 registry 角色与同一槽序迁移，不能复制库存。 |
| 保护/迁移/预览旁路 | `MigrationGuard`、`MigrationStructure`、`RitualMigration`、`PackedRitualBlockEntity`、`ModelRitualCoreItem`、`PackedRitualPreviewRenderer`；额外发现 `LandscapingBlockEntity` 的模型保护判断。只替换接入，不重排事务、不改 onFormed。 |
| 客户端 | `GensokyouClient` 烘焙登记，Core/Pedestal renderer，Chinkon renderer；供物也有 clip 选择和 locator 采样，不能只迁移主体。 |
| 内容登记 | `ModBlocks`、`ModBlockEntities`、`ModItems`、`ModCapabilities`、`ModCreativeTabs`；保留所有 ID/原有效块/创造栏顺序。块/BE/item 声明本身仍允许明确登记。 |
| 明确兼容 | ChinkonGeometry 只服务旧 T1 样板；tier=0→T1、缺 ID、缺 atlas/family/bounds、旧 tray/part 兼容不得推广到炎祭 T0。 |
| 内容与证据工具 | 两种 preview、ModelRitualPerformance、三套原 GameTest 与旧镜碑测试；保持 dev-only，按阶段重跑，不改前序签收。 |

实施次序：先冻结上列 fixture/原测试 → loader/definition/冻结索引并用原快照验等 → 中立装配/受限原型适配 → 客户端绑定与统一采样 → 第三定义世界路径及全量验收。每一阶段完成后单独追加证据，不用“编译通过”代替后续层级。

## M01–M28 覆盖盘点（不跨层代签）

`基线` 表示原生产路径实测；`待` 表示相应重构后证据尚不足。

| ID | 当前真实覆盖 / 仍缺 |
|---|---|
| M01 | 原九布局 U + runtime G，登记 item/BE/anchor、T0 已冻结；新索引另测。 |
| M02 | 新独立 registry 的延迟读取、重复 definition/layout/match、角色冲突、缺资源/冻结后写入 U；专服初始化后测。 |
| M03 | 九布局原 fingerprint/shape/bounds/structure/targets U/G 基线；新实现必须同值。 |
| M04 | 新 loader 坏数字/period/box/角色/重复 cell/locator U；旧九布局同值 U。 |
| M05 | 隔离零槽、六槽、非连续 ID、非法映射 U；零槽/六槽真实宿主 G 待。 |
| M06 | 九布局每逻辑槽同种纸但不同 CUSTOM_NAME，全部盘代理/真实台/主体及模拟 G 基线；C 只取既有 preview 场景，不等于全部手动射线签收。 |
| M07 | 所有骨骼/无 mesh locator 的两套 clip 周期边界采样摘要 U；原客户端有物/idle/burning 基线；新统一采样待。 |
| M08 | 原同类/同阶两类相邻、跨区块磁盘重建 G；真实区块卸载/再追踪仍待。 |
| M09 | 原两部位最后一件 G + 九布局所有代理单槽/模拟/组件 G 基线。 |
| M10 | 原失配/迁移、九布局真实 BE 替换与同坐标新实例陈旧 handler G；未加载 owner 负测已补，后测待。 |
| M11 | 缺 ID ownership/版本、40 格 T1 样板与原 BE/库存保留 G 基线；T0 分离 U/G。 |
| M12 | 歧义、非法 offset、未知 ID/version、障碍阻止并无部分写入 G 基线；未加载 owner/完整样板缺块边界分别记录。 |
| M13 | 原新包/收缩态/旧包外观修复 G + 两客户端基线。 |
| M14 | 原确认现场变化/保护/权限与事务 G 基线；重构后全量待。 |
| M15 | 原缓存/带电核心分账 G + 九布局每一命名物品只退一次、回放空台再投槽序 G。 |
| M16 | 原 migrationBoundaries、重复凭证、故障回滚 G 基线；重构后待。 |
| M17 | legacy 构造 U，原实际旧阵/旧凭证同服 G + 完整旧 structure SNBT；不修改 onFormed。 |
| M18 | 镇魂五阶真实原业务 G/C 基线；不是只开 GUI。 |
| M19 | 炎祭四阶燃料/回桶/停机/续烧/槽核/满缓存/独立路由 G，四阶 C 基线。 |
| M20 | 原真实 update tag G、四阶燃烧 C、缺 burning→idle U 基线；新选择器待。 |
| M21 | 独立测试 definition/角色/item 引用/六槽/命名 pulse clip U；真实第三种世界寻址/handler/客户端绑定仍待，不开放正式内容。 |
| M22 | 原完整 test 与 dedicated GameTest、空栈/同步相关原回归；新注册初始化后测。 |
| M23 | 原创造栏/配方状态隔离 G + 客户端实际领取，JEI 原模组可用；不签未查的书本页视觉。 |
| M24 | 原保护、menu 顶部/离开范围 G，原客户端 GUI/迁移；所有射线/外部搬运器待。 |
| M25 | 两导出 --check、182 摘要、语言审计本次通过；任何资源差异须另案。 |
| M26 | 原 T5 空/旧/1/10/50/100 固定条件 P；后测/噪声/尖峰/炎祭压力待。 |
| M27 | Jade 与第三方管线未安装/未测；不得以自身 handler 通过替代。 |
| M28 | 调用点已分类；新 common/client 边界/最终 dead code/diff/spec 审计待。 |

## 后续阶段证据

以下阶段只有在取得结果后补入并勾选对应任务；本记录不宣称整个 change 完成。

### 本轮续接边界与架构修正

- 续接仍是 HEAD `a269b806`。接手前已经存在 loader/registry/definition、兼容 fixture、共享 GameTest、预览 bootstrap、基线脚本，以及 `gradle.properties` 和运行日志变动；本轮在这些内容上继续，不覆盖 JDK 配置，不清理已有日志/未跟踪资产。
- 重新读完 change 全套材料、当前 AGENTS、实施/NeoForge/仪式/代码搜索 skills、前序 coverage/tasks 和公共生命周期/自动化/迁移/宿主契约。前序 change 未归档，仍只登记九个正式布局；没有修改其任务状态。
- 用户在实施中明确：旧多方块仅暂留参考，未来大概率移除。已修正 proposal/design/spec/tasks 和代码 skill；**现阶段兼容不等于永久双轨架构**。新框架不能依赖旧阵 JSON、palette、levels 或旧结构匹配结果。
- 为此抽出几何无关的 `RitualRules`，模型内容自行持有启停、祭品、允许阶级，台数由 layout ref 声明；移除新增的旧 pattern 加载期生产校验。核心启动/被动配方、GUI 信息、公共祭品与模型迁移不再先强求旧模板。业务 ID、配方、经济、库存、wire 和事务步骤保持原值。
- 旧表示仍通过 `RitualRulesResolver` / 匹配 / 结构凭证解析的 legacy 分支适配；这些分支未来可删除，不构成模型层接口。`ritual/model/` 静态检查无 `RitualPattern`、`RitualBuilder` 或客户端类型引用。

### P2–P5 实现

| 区域 | 本轮实际改动 |
|---|---|
| 内容与索引 | 完成冻结 registry 查询、业务规则、槽数/阶级契约和 role→layout 所属校验。旧 helper `chinkon/kagutsuchi` 仅保留内容/测试调用的薄委托，无专用 map。 |
| 世界入口 | 原三个共用方块和 assembly 实现迁为 `ModelRitualCoreBlock/PartBlock/PedestalBlock/Assembly`；注册 ID/属性/BE 类型不变。matcher、菜单、能力、保护、预览、迁移及 landscaping 保护旁路已切换。 |
| 旧样板 | `ChinkonPrototypeCompatibility` 独立处理旧 T1 无主恢复、旧 tray 接受和预检升级，保留核心/台位 BE、库存及障碍保护；旧模型缺省仍在 `ChinkonLayoutCompatibility`。 |
| 动画 | `ModelRitualRenderer` + 客户端内容绑定 `ModelRitualAnimations`；`ModelRitualAnimation` 统一网格和真实供物的 clip/时间。原 kind/mask 解释只在炎祭绑定，预览仍 idle，保留 burning 缺省回退，未知绑定明确报错。所有命名 clip 的 mesh 在启动期统一烘焙登记。 |
| 扩展证明 | 独立 registry、独立 dev-only 方块角色/物品、真实原 BE、零槽/六槽、非连续 authored ID、自定义 pulse 和无 mesh locator。测试内容只在 opt-in GameTest 环境登记，正式 registry/创造栏/配方不增加第三仪式；jar 排除与守卫覆盖测试 namespace。 |
| 作者入口 | `docs/model-ritual-framework.md` 和 `model-ritual-code-dev` 已更新，保留真实业务、独立创造栏、存档/迁移、外部环境和性能纪律，不改纯美术要求。 |

### 本轮已取得的执行记录（最终运行另列，不以失败轮次代签）

共同前缀为 `tools/gradle_task.ps1`；日志均在 `build/agent-logs/`。

| 命令/阶段 | 结果与证据 |
|---|---|
| 续接 `test` | `20261130-173642-test.log` 最终 `BUILD SUCCESSFUL in 3m26s`。外层 shell 在 120 秒返回超时，但 detached Gradle 继续执行；随后已读到成功尾部，未盲重启。线程栈显示当时执行原 `ProgramRetirementLoadTest`，不是模型死锁。 |
| 模型定向单测 | `20261130-174548-test.log`、`20261130-175317-test.log` 均退出 0。后者包含原 wire 的启停/燃烧映射、所有布局全部骨骼与 locator 的周期采样等价、第三定义自定义 clip/无效绑定；新增锚点与台位重叠负测。 |
| 登记阶段专服（续接前遗留结果，重新读日志） | `build/model-framework-registry-regression/logs/latest.log`：89 required 中 88 通过，只有 `framework_unloaded_owner` 因测试把有意返回 null 的 capability provider 当作非空而 NPE；初始化、九布局 runtime/身份/targets 与业务快照通过。不是全套通过。 |
| 中立化后完整兼容回归 | `20261130-174633-runGameTestServer.log`：88/89，失败仍是上述同一测试假设。生产 provider 原本就在 owner 未加载时返回 null；本轮改为直接持有该 BE 的 handler 验证其惰性失效，不放宽生产访问。 |
| 初轮独立性合入同批运行 | `20261130-175518-runGameTestServer.log`：60/62；九阶无旧模板业务和一条无旧模板迁移共十项、第三定义零/六槽均通过；后续原炎祭 T2 两项展开失败。不能记为完整通过。 |
| 复现诊断 | `20261130-175918-runGameTestServer.log`：60/62，同两项。新增 FakePlayer 原消息诊断证实是 `unloaded` 保护，不是台数、规则或指纹错误。无旧模板组十项仍通过。该组移入单独 `gensokyou_model_only` namespace/世界（`-PmodelRitualNoLegacy`），避免清空参考表及前批模型残留影响后批；未修改保护或测试业务断言。最终隔离结果另列。 |
| 资源与规格 | 本轮两个导出器 `--check`、`check_model_ritual_baseline.py --check`（182 文件）、语言审计及 `openspec validate refactor-model-ritual-framework --strict` 均退出 0。没有写入导出、改旧布局/资源或刷新期望。 |

续接前基线与本轮失败记录均保留，不覆盖或隐去失败。未取得独立重跑和最终完整回归结果前，不把服务端整体验收勾成完成。

### 最终自动化证据

| 执行 | 结果 |
|---|---|
| `test verifyNoTestContent runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-framework-final-regression` | `20261130-180259-test.log` 退出 0。完整 JUnit **249 类 / 1632 tests / 0 failure / 0 error / 1 skipped**；模型包 63 项（Compatibility 29 / Registry 23 / Animation 11），无过滤。唯一跳过是原 `AudioLoopSeamTest.loopSeamIsNoWorseThanTheWorstInternalStep()`，未新增跳过。XML/HTML 复制到 `build/model-framework-final-evidence/{test-results,test-report}/`。GameTest **101/101 required**，含原业务/旧凭证/边界/框架/零六槽及无旧模板组。 |
| 独立 namespace 修正 | 读实际 NeoForge 源码确认：`GameTestGenerator` 按 **template namespace** 过滤，不按 holder/test 名字。因此前一轮虽 101 全通过，仍不把它当作完全隔离证明。无旧模板组使用独立 `gensokyou_model_only` 模板；模板与原 48³ 场地字节相同，SHA-256 `9474bbabe9ea882fa03136fd58fc05a0d60fc215af87437ee8093e1a56c6d800`。新 namespace 同样从 jar 排除。 |
| `verifyNoTestContent runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-framework-no-legacy-final` | `20261130-180847-verifyNoTestContent.log`，退出 0，**10/10 required**，实际仅运行无旧模板组。镇魂 T1–T5 原扣费/册/产物，炎祭 T0–T3 原 GUI 启停/燃料/电池/路由，以及模型组件槽序/磁盘重建/打包回放全通过；不是补造旧阵后通过。 |
| 打包边界 | 两轮 `verifyNoTestContent` 通过。实际打开 `build/libs/gensokyou-1.0.0.jar` 检查，无 testkit、模型测试 namespace、独立验收 namespace，也无已移除的五个镇魂名共用实现 class。 |

以上改变的是 Java 职责与可删除的适配边界，没有删除旧阵、调整经济、更新协议/布局版本或批量升级世界。独立验收是在已经完成原数据加载后将旧结构内存集合置空，证明运行时无模板依赖；没有把它夸大为整个发行包已经移除了旧系统。

### 最终验收中的环境/夹具恢复

- `20261130-180956-runGameTestServer.log` 的最终模型组是 **51/52**，`framework_chinkon_monument` 在迁移时报告 `unloaded`。这说明只把无旧模板组分 namespace 还不足以解决通用夹具的邻居部分卸载：原各批在 GameTest 解除区块固定后仍留有邻近核心。新增 **仅 testkit** 的 `loadNeighborFixtures`，在业务夹具放置/共享迁移前，把已存在邻居夹具自己的占位区块加载完整。没有对生产 matcher/迁移保护添加强加载，未加载 owner 负测也不调用该 helper。修正后的结果另列，不把这轮记作通过。
- `20261130-181341-runClient.log` 的炎祭客户端启动在 `compileJava` 打包缓存时失败（`BoundSupply.class` 文件状态读取失败），当时误与模型回归同时启动了同工作树的 Gradle 编译。是构建输出竞争，不是已进入游戏的视觉结果；后续 Gradle 验收改为顺序执行，不清空用户缓存、不据此改生产代码。这一轮不计客户端通过。

### 修改后客户端证据（逐项记录）

- 镇魂：`20261130-181024-runClient.log`，退出 0，T1–T5 原 GUI 各执行一次、每次消耗一本，随后原 GUI 迁移和凭证回放全部 PASS。与基线相同的 init script、1600×900、view/simulation=8、FOV=70、GUI scale=3，独立随机新世界。
- 25 张新图已复制到 `build/model-framework-final-evidence/chinkon/screenshots/`；时间为 **18:10:56–18:11:36**，原基线 25 张未动。已实际打开新 `chinkon/contact-sheet.png` 并与原图对照：五阶预览、实体模型/真实供物、T4/T5 全景和原菜单均可见，无缺贴图/天空冒充模型；原粉色英文 GUI 外观保持不变。
- 截图运行曾与隔离专服回归并行，**这些单座预览帧时不用于性能签收**。性能另以无其他构建/游戏实例的固定场景采样。

### 按矩阵对齐的状态（后续客户端/性能结果在下方追加）

| 矩阵 | 已有本轮证据 / 不代签的边界 |
|---|---|
| M01–M05 | 冻结索引/坏输入/资源结构/零六槽 U、九布局 runtime G、真实第三定义零六槽 G、dedicated S 通过。 |
| M06–M07 | 九布局各逻辑槽不同 CUSTOM_NAME 物品、真实盘区/主体/模拟/磁盘重建/迁移 G；全部骨骼与无 mesh locator 周期等价 U。镇魂 C 已打开，炎祭 C 另记；不声称已手动点遍所有射线入口。 |
| M08、M10–M12 | 相邻同类/同阶异类、磁盘重建、替换 BE、旧连接、未知 ID/version、旧样板/障碍/歧义和真实未加载 owner 负测 G 通过。**完整已成型实例的实际卸载→重新加载→客户端重新追踪仍未覆盖**；4.6 不因已有负测而整体签收。 |
| M09、M13–M17 | 同槽最后一件/模拟、原空包与收缩态、确认变化/保护、组件/缓存/电池分账、重复凭证/中断/回滚及 legacy 解释 U/G 通过。旧兼容保留不等于新模型依赖。 |
| M18–M20 | 两类全部阶级真实业务 G；九阶旧模板为空业务 G；动画选择/原 wire/缺 clip U。客户端逐阶证据单列，不能用 G 代 C。 |
| M21–M22 | 第三定义的公共 registry/解析/装配/真实宿主寻址/槽位/自定义 clip U/G；无 client classload 错误的真实 S、空栈/同步原回归通过。 |
| M23–M24 | 创造栏顺序/全新空核心/真实配方与保护、顶部/离开菜单 reach G；客户端原菜单/迁移证据单列。JEI/书本资源未改，不宣称已逐页人工检查书本视觉。 |
| M25 | 两导出器只读 `--check`、182 资产摘要和语言审计通过，没有重绘或重导资产。 |
| M26 | 有修改前固定环境基线；修改后有界样本另记。未建立前后重复样本噪声区间、完整加载/重新追踪尖峰、同步频度与炎祭压力对照，8.3 保持未完成。 |
| M27 | **Jade/第三方管线未安装、未实测**；自身角色/handler 已测。低特效、高阶边缘、真实跨区块重新追踪及所有射线位置未全量签收，不能从静态包络不变推定全部通过。 |
| M28 | 中立运行/表现类及旧兼容隔离、接入文档/skill、jar 边界和 strict 校验已检查；不归档、不改前序任务，不触碰既有 JDK 配置或清理已有日志。 |
| M29 | `-PmodelRitualNoLegacy` 真正隔离 namespace/世界 **10/10**；模型不从旧结构表取规则或迁移布局。证明运行独立，不宣称本次已删除旧发行内容/Java 兼容分支。 |

仍保留的薄委托只有内容/测试用 `ModelRitualLayout.chinkon/kagutsuchi`，委托同一 registry；没有第二份专用 map。原始 JSON 指纹输入、NBT 键/身份、所有业务数值与事务顺序未改变。其余跟模型退役/多皮肤/经济统一相关议题均不在本 change 执行。

### 最终隔离重跑与九阶客户端完成记录

- `20261130-181341-runGameTestServer.log`：加入邻居夹具显式加载后，`-PmodelRitualTestsOnly -PgameTestDirectory=build/model-framework-model-final-loaded` **52/52 required，退出 0**。包括九布局共享组件/槽序/迁移、第三定义零/六槽、旧格式/样板、真实未加载 owner 无强加载。
- `20261130-181702-runGameTestServer.log`：`runGameTestServer runClient -PritualRegressionAll -PkagutsuchiModelPreview -PgameTestDirectory=build/model-framework-full-final-loaded --max-workers=1`，**顺序执行**，完整兼容回归 **91/91 required**；随后炎祭四阶客户端原 GUI 燃料/槽核及迁移回放全部 PASS，最终退出 0。独立无旧模板组已由自己的 10/10 单列，不混入这 91 项。
- 炎祭槽核实测 T0/T1/T2/T3 为 **60/240/960/3000**，T3 缓存 **840**，与原业务/基线相同。24 张新截图时间 **18:20:22–18:21:45**，已复制到 `build/model-framework-final-evidence/kagutsuchi/screenshots/`。
- 已实际打开新 `kagutsuchi/contact-sheet.png`，与原基线对照四阶 idle/burning、真实供物、燃料 GUI、T3 高阶包络；无缺模型/贴图，idle/burning 表现、原菜单和燃料状态保持。连同镇魂本轮共 **49 张原始截图**，基线另存未覆盖。
- 以上签收九阶代表镜头和真实业务/迁移回放；不代签全部顶部/边缘射线、低特效、真实卸载重追踪、Jade/第三方管线，相关任务继续未完成。

### 2026-11-30 续接后的最终验证记录

- **环境与边界**：本轮开始前 `git status --short --branch` 为干净，HEAD 为 `3e40a87a614ca7a8e327ac882fb1cf488dd2ae40`；JDK `C:/jdk21`、Java `21.0.12+7-LTS-205`、NeoForge `21.1.248`。所有 Gradle 命令均经 `tools/gradle_task.ps1`，服务端/客户端使用独立 `build/` 目录；运行产生的 tracked `logs/*` 已在收尾时恢复，不覆盖先前工作。
- **服务端/JUnit**：`test verifyNoTestContent runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/model-framework-final-validation`，日志 `build/agent-logs/20261130-194959-test.log`，退出 0，`249 classes / 1632 tests / 0 failure / 0 error / 1 skipped`，GameTest **91/91 required**；未新增过滤或跳过。
- **模型独立性**：`verifyNoTestContent runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-framework-no-legacy-validation`，日志 `build/agent-logs/20261130-200152-verifyNoTestContent.log`，退出 0，独立 `gensokyou_model_only` **10/10 required**；镇魂 T1–T5、迦具土 T0–T3 的业务/菜单/迁移路径未补造旧模板。
- **客户端镇魂**：`runClient -PchinkonMonumentPreview`，日志 `build/agent-logs/20261130-200814-runClient.log`，退出 0；T1–T5 均实际执行原 GUI、迁移和凭证回放并 PASS。25 张新图保存于 `build/model-framework-final-evidence/chinkon/screenshots/`，已直接打开 T1/T5 模型帧与 T5 GUI；T1–T5 frame sample 的 P95 为约 `18.0485/17.9364/17.6868/18.3028/18.0398 ms`。
- **客户端迦具土**：`runClient -PkagutsuchiModelPreview`，日志 `build/agent-logs/20261130-200953-runClient.log`，退出 0；T0–T3 idle/burning、燃料/槽核 GUI 和迁移回放全部 PASS，实测槽核 `60/240/960/3000`、T3 cache `840`。24 张新图保存于 `build/model-framework-final-evidence/kagutsuchi/screenshots/`，已直接打开 T0 idle、T3 burning 与 T3 burning GUI。
- **性能第一次**：`runClient -PmodelRitualPerf`，日志 `build/agent-logs/20261130-201357-runClient.log`，GPU `NVIDIA GeForce RTX 4060 Laptop GPU/PCIe/SSE2`，1920×1080，view/simulation=12、FOV=95、VSync=false、260 sentinel、每档 12 秒。提交数为 `0/1/10/50/100`（空场/模型 1/10/50/100）；模型 P95 帧时 `17.6879/18.1417/22.6843/43.6756 ms`，服务端 P95/P99 MSPT `2.6035/4.4062/6.0973/9.0842` 与 `4.4852/4.7925/17.1644/38.8499`。
- **性能重复样本**：相同命令和环境，日志 `build/agent-logs/20261130-201747-runClient.log`，提交数仍为 `0/1/10/50/100`；模型 P95 帧时 `17.8134/18.5028/27.2969/53.0264 ms`，服务端 P95/P99 MSPT `2.7583/3.9141/8.1296/9.3266` 与 `4.3399/5.7076/23.1724/45.6392`。两次样本差异较大，且冻结历史样本 GPU 标识/口径不同；不据此声称前后无劣化，8.3 保持未完成。
- **资源/规范检查**：两套 `export_runtime.py --check`、`python tools/lang_audit.py` 和 `openspec validate refactor-model-ritual-framework --strict` 通过。`python tools/check_model_ritual_baseline.py --check` 按兼容要求拒绝通过：当前远端 HEAD 已改变 8 个设计源/导出脚本（`build_chinkon.py`、`build_chinkon_tiers.py`、两套 `export_runtime.py`、`preview_t5_slopes.py`、两套 `build/recipes.json`），未用新值覆盖冻结期望，来源保留为审阅项。
- **矩阵/遗留项**：本轮新增证据闭合 M18–M20、M21–M26 的可执行部分和 M29 独立运行记录；仍不代签完整已成型实例实际卸载→重载/重新追踪（4.6）、顶部/边缘射线与低特效/离开后菜单的全量客户端覆盖（5.5/8.2）、性能前后可比性（8.3）、Jade/第三方管线（M27）。这些边界已同步到 `tasks.md`，不以代表截图或服务端测试替代。
- **收尾审计**：本轮只更新本 change 的 `delivery.md` / `tasks.md`，没有新增正式模型、经济配置、网络协议、布局版本/指纹或世界升级；测试生成的 tracked 日志不纳入交付 diff。严格 OpenSpec 校验已重新执行通过；本 change 保持可审阅状态，不擅自归档。
