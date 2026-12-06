# 退役实施记录（2026-12-06）

## 接手状态和保留清单

首次实施接手时 `git status --short` 仅有本 change 目录未跟踪，已跟踪文件没有既有未提交改动。先将保留资源与全部 `gensokyou.book.*` 中英文文案存入 `build/legacy-retirement-before.json`，用于当时的逐字节/逐键核对。

晚间收尾接手基于 `aa21dcc0`：主体退役已提交，任务表仍为 4/31。当前另有 37 个已修改/删除的指导书、语言、`GuidePathProgress` 与 advancement 文件，属于接手前正在进行的书本修订；本轮保留其现状并记录 SHA-256，未将这些改动计入退役交付。

保留：通用核心 block/item/recipe 与六档 blockstate/模型/贴图；仪式石全部装饰族；祭品台；两根杖 item ID/名称/图标；93 个模型布局及模型、图集、动画；模型核心注册/BE/能力/菜单；模型预览/迁移与世界账本；30 条工作台配方及 62 个待设计阶级。114 个 Patchouli 资源和全部书本文案原样保留。

## 引用分类与处置

| 原消费者 | 当前事实源/处置 |
|---|---|
| `RitualPedestals`、核心 `pedestalPositions`、`RitualOfferings` | `ModelRitualLayout.slotOrder/slot/pedestalPositions`，逻辑槽序统一 |
| `BousenLanterns`、忘川位掩码与客户端定位 | authored support slot 上方，服务器/客户端共用逻辑顺序 |
| `RitualFxLayout`、`RitualCoreRenderer` 的旧水面生成 | 删除旧 block-grid 水面；使用现有模型水面、布局范围和命名动画，保留灵气/火焰/业务特效 |
| 八方归元激光/台位缓存、付丧烟源 | 模型 slotOrder 与既有 `burn_origin` locator |
| `RitualRulesResolver`、百鬼业务存在性、调试命令 | 模型 definition 的 `RitualRules` / 模型 assembly |
| `RitualDataSyncPayload`、`ClientRitualData`、JEI | 同步 recipe/smelt/brew/loot/special/fuel；停止同步、解析和回填 pattern JSON；旧磁盘快照落盘前移除旧通道 |
| `MigrationStructure`、迁移半径/共享范围、packed 展开 | 精确 model layout ID/version/fingerprint；范围来自模型 cells/clearance；旧表示拒绝 |
| 通用 `RitualCoreBlock` | 无 `EntityBlock`、无 BE/ticker/仪式交互的装饰材料；原模型运行生命周期迁入 `ModelRitualCoreBlock` |
| `BoundSupplySyncServer`、绑定供料、两杖 item/menu/payload/附件/组件/创造栏入口 | 随旧功能删除；item ID 与图标保留为普通物品 |
| `ritual/editor/JobMarkerHelper` | 移到 `ritual/doll`；保留真实人偶编辑与标记功能 |
| 旧 `RitualPreviewRenderer` 的共用绘制函数、冲突红框 | 迁入/保留模型预览与模型迁移流程，删除旧 builder 状态入口 |
| `ModelRitualPerformance` | 删除 legacy 建阵场景，保留模型性能场景；放入 `testkit/client` 明确客户端边界 |
| 旧 pattern 生成器、validator、捕获、自测、编辑 fixture | 删除专属代码/数据；模型基线与布局、动画、业务、迁移事务测试保留 |
| 工作台成本 capture、容量审计、通用目录脚本 | 冻结已审核成本记录；容量和名称取模型布局；删除旧 pattern 输入路径 |
| `gen_ritual_book_entries.py` / `book_preview.py` | 保留通用物品/战利品生成与预览能力；停止按旧 pattern 生成仪式页，现有仪式页由后续书本变更维护 |
| 7 个仪式石/祭品台 block tag | 未修改静态书页仍有引用，保留到书本独立修订；生产代码停止用它们匹配/搭建 |

## 首次实施验收证据（历史记录）

- `python tools/audit_legacy_ritual_retirement.py --baseline build/legacy-retirement-before.json`：通过；93 布局、30 工作台配方、114 个书本资源字节一致，所有书本文案键值一致。
- `python tools/lang_audit.py`：通过。
- `python tools/check_model_ritual_baseline.py`：通过；157 冻结文件不变。
- `python tools/model_ritual_items.py --check`：通过；93 模型变体、30 配方。
- `python tools/ritual_workbench_recipes.py --check`：通过；30 正式配方、62 待独立设计阶级。
- 本 change 及三个协调中的 active changes 均已执行 `openspec validate <name> --strict`，通过。
- Java 编译已通过；后续单测与隔离 GameTest 的最终收尾结果见末节。

初次全量单测的 4 项失败分别为性能探针原有客户端包边界、红石测试仍反射装饰核心（2 项）、工作台资源测试仍枚举旧 pattern；均已更新为当前模型契约。初轮隔离 GameTest 的模板双命名空间错误已修正。第二轮运行 289 项，214 项通过，73 项因测试基线 classpath 读取失败，另 2 项为旧世界夹具假设；已改用服务器资源视图读取冻结基线，并将夹具改为真实模型部件和实际供位。

首次导出器检查保持只读。镇魂和炎祭的几何检查执行到 recipe 阶段后，因已存在的 compact/pretty JSON 字节格式差异报 stale；统一物品/工作台语义检查与冻结资产检查均通过。该轮完整记录见 `build/legacy-retirement-export-checks.json`；这两处格式问题在晚间收尾中处理，结果另记，不覆盖原失败证据。

## 发布和指导书交接

旧多方块停止识别/迁移，旧式凭证停止展开；升级前备份完整存档。玩家向说明见 `docs/legacy-ritual-retirement.md`。

退役主体及本轮收尾均未编辑指导书 entries/templates/categories 或中英文书本文字。动态阶级组件仅做规则类型/模型台数 API 适配。旧 builder 的服务端进度检查和 advancement 物品条件已在主体实施时移除，后续书本修订继续持有这些页面与进度条件。

后续逐项位置完整保留在 `tasks.md` 第 7 节：仪式入门、旧构建器条目、27 个仪式页、模型操作文案、《成神之路》1–4 步与门槛、仪式分类及全书旧流程内链；按模型核心 → 放置预览 → 确认展开 → 供位/业务 → 工作台配方修订。该清单是退役时的交接快照，独立书本修订按其当前结果逐项核对。

## 最终回归结果

### 收尾修正

- 无尽藏六阶首次展开被 `template_changed` 拒绝：`useFresh` 将真实藏晶加入目标，而 `expand` 的计划复验仍将其视为空气。现统一通过 `freshTargets` 计算首次展开和账本计划，真实藏晶同时参与预检、写入、复验、保存及失败回滚。六阶真实业务专项已复验。
- 造化迁移飞行物用例传反供位与核心坐标，导致动画供位查找 `No value present`。修正用例构造参数，保留投入物不返还及重载后不可重复领取的原断言。
- 镇魂五份、炎祭四份配方恢复为既有生成器的 compact JSON 格式。与 HEAD 逐项解析比对，全部配方材料、数量、组件、门槛及输出均相同；模型布局、源模型、网格、图集和配方成本保持原值。证据为 `build/legacy-retirement-recipe-format.json`。
- 补齐模型界面 `RitualRules`、退役编辑杖例外、模型库存分账/方块实体归属、模型投影与首次展开计划一致性的 delta。11 个完全退役能力域保留明确的退役约束，避免删光旧 requirements 后形成无法通过严格校验的空 spec。同步评估涵盖 16 个能力域：新增 16、修改 10、移除 60 条要求。
- 在框架兼容基线及工作台配方归属中标明旧多方块/旧凭证要求已被本 change 取代；保留其他 active changes 的未完成客户端、区块重载、外部兼容和性能验收。

### 已完成验证

所有 Gradle 调用均经 `powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/gradle_task.ps1`。GameTest 各进程串行运行；本轮复验使用本轮已编译输出时加 `-x compileJava -x processResources`，避免与完整 JUnit 构建争用输出目录。

| 命令/范围 | 本轮结果 | 日志/证据 |
|---|---|---|
| `test`（含 `compileJava`） | 1986 tests / 0 failures / 0 errors / 0 skipped；262 suites；退出码 0 | `build/agent-logs/20261206-214808-test.log`、`build/test-results/test` |
| `runGameTestServer -PwujinzangModelTestsOnly -PgameTestDirectory=build/legacy-retirement-closeout-wujinzang-fixed` | 27/27 required；六阶首次展开、平地、真实库存、重载、迁移、保护及回滚；退出码 0 | `build/agent-logs/20261206-215211-runGameTestServer.log` |
| `runGameTestServer -PwujinzangTestsOnly -PgameTestDirectory=build/legacy-retirement-closeout-custody` | 9/9 required；世界账本、托管、重载、票据、故障保全；退出码 0 | `build/agent-logs/20261206-215454-runGameTestServer.log` |
| `runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/legacy-retirement-closeout-regression` | 289/289 required；全部已登记模型框架、实际业务、迁移边界、玩家安全与自动化；退出码 0 | `build/agent-logs/20261206-215608-runGameTestServer.log` |
| `runRitualWorkbenchGameTest` | 15/15 required；工作台材料、库存、真实配方与结果保全；退出码 0 | `build/agent-logs/20261206-221456-runRitualWorkbenchGameTest.log` |

最终结果为 JUnit 1986 项通过，四组 GameTest 共 340 次 required 执行全部通过。已逐份回读通过标记及退出码文件，四组均退出码 0、无失败标记。完整汇总、源码 SHA-256、37 个既有改动文件的保护校验及配方语义核对见 `build/legacy-retirement-closeout-evidence.json`；既有改动 0 漂移、全体配方 0 语义差异。

资源检查已通过：退役入口审计（93 布局/30 工作台配方）、语言审计、冻结模型基线（157 文件）、物品选择器（93 变体）、工作台（30 配方/62 待设计阶级）、93 张 64×64 RGBA 缩略图及祭品台选中框（80 布局/1140 单盒）。本轮全部 28 套模型导出器 `--check` 均通过，包含此前失败的镇魂/炎祭；逐个命令、退出码、耗时、脚本 SHA-256 和输出见 `build/legacy-retirement-closeout-export-checks.json`。

本轮命令：`python tools/audit_legacy_ritual_retirement.py`、`python tools/lang_audit.py`、`python tools/check_model_ritual_baseline.py --check`、`python tools/model_ritual_items.py --check`、`python tools/ritual_workbench_recipes.py --check`、`python tools/model_ritual_selection.py --check`、`python tools/model_ritual_thumbnails.py --check`，以及每个 `design/*/export_runtime.py --check`。模型/网格/图集和原始布局均按只读检查验证。

### 删除与保留清单

主体提交 `aa21dcc0` 共 238 个文件操作：120 删除、25 新增、91 修改、2 重命名。完整逐文件清单可由 `git show --name-status aa21dcc0` 回查，消费迁移对应上表。

- 已删除：28 份 `data/gensokyou/rituals/*.json`；`RitualPattern`、loader、matcher、placement、capture；旧 builder/editor item 行为、组件、附件、菜单、screen、payload、交互与预览/HUD；`ritual/editor/` 专用实现及其测试；旧 pattern 生成/校验工具和构建器配方。
- 已迁移：`JobMarkerHelper` 至 `ritual/doll`；性能探针至 `testkit/client`；真实模型生命周期至 `ModelRitualCoreBlock`；模型台位、特效范围、规则、快照与迁移几何转由 layout/definition/rules 提供。
- 已保留：通用核心及六档颜色、仪式石族、祭品台和材料配方；两杖 ID/名称/模型/贴图；93 个模型布局及其 BE、业务、能力、菜单、命名动画、预览与迁移账本；30 条工作台配方及 62 个待独立设计阶级。

本轮以资源/动画单测、真实供位/菜单/能力/迁移回归及原模型交付记录核对保留路径。专门的客户端边缘射线、低特效、区块重新追踪、Jade/第三方管线及同条件性能对照仍由原模型迁移/框架 change 记录，未以本轮服务端通过代签。

### 规格同步

已通过 OpenSpec 的 `applySpecs` 将全部 16 个能力域写入 `openspec/specs/`：新增 16、修改 10、移除 60 条要求。主规格 Purpose 同步更新，旧能力域以当前退役约束替代已移除的运行要求；新建 `legacy-ritual-retirement` 的 Purpose 已补齐。任务表经回读为 31/31 完成。

16 份主规格均已执行 `openspec validate <capability> --type spec --strict --no-interactive`，本 change 与三个协调中的 active changes 也重新执行严格校验，全部通过。归档时使用 `--skip-specs`，因为主规格已完成实际同步和严格回读验证。

归档命令 `openspec archive retire-legacy-multiblock-rituals --yes --skip-specs` 已成功完成，目录为 `openspec/changes/archive/2026-12-06-retire-legacy-multiblock-rituals/`，`.openspec.yaml` 随目录保留。CLI 对移除型 delta 的 SHALL/Scenario 形式打印了非阻塞提示；本 change 与全部已同步主规格的独立严格校验均通过。发布说明的交接链接已指向归档目录。
