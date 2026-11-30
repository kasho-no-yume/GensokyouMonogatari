# 新会话接手说明

> **实施续接提示（2026-11-30）**：下文保留原提案阶段的交接原文，不代表仍未实施。实际进度、原始 fixture、运行结果及失败记录以 `delivery.md` / `tasks.md` 为准。用户已进一步明确：旧多方块仅暂留参考，未来大概率删除，新模型不得依赖它。已新增几何无关的 `RitualRules`、模型中立运行/动画入口和独立 `-PmodelRitualNoLegacy` 验收，接口详见 `docs/model-ritual-framework.md`；不要恢复旧 pattern 台数/模板存在性生产门槛，也不要擅自删除玩家旧档。

> **入口更新（2026-12-01）**：从零开发/框架扩展用 `model-ritual-code-dev`，已有业务的模型接入用 `model-ritual-integration`；优先读目标 `integration-status.md`，不按下文历史框架重构的阅读顺序加载整套材料。只有继续本 change 的框架任务时才读取本交接相关部分。

## 1. 用户要做什么

整理**当前模型仪式的共享框架**，使新增模型主要通过统一定义登记、资源和少量内容绑定完成，而不是继续往镇魂名工具类里加分支。本会话只创建详细 OpenSpec change，未开始实现；`tasks.md` 全部保持未完成。

不要将此请求解释为整个仪式系统重设计。此前讨论中的全局宿主拆分、`SpiritPowerAccess` 分接口、集中补灵、经济规则统一和全系统 FX 类型化都已明确排除。

## 2. 建议给新会话的指令

> 请实现 OpenSpec change `refactor-model-ritual-framework`。先读取 `openspec/changes/refactor-model-ritual-framework/handoff.md`、proposal/design/specs/tasks，以及 compatibility.md 和 verification.md；加载相关实施 skills。先核对当前未提交工作与正在进行的模型迁移 change，冻结实际工作树兼容基线并补测试，再按阶段整理。不要改变现有模型资产、ID、布局版本/指纹、业务经济、旧阵或迁移事务；不要把 onFormed 改成自动展开入口。每阶段保存证据，不能只改名或只通过编译就签收。

可从 `/opsx-apply refactor-model-ritual-framework` 开始；若客户端命令语法不同，直接说明实施该 change 即可。

## 3. 阅读顺序与规范

1. 当前根 `AGENTS.md` 以及实际子目录约定；特别是 Gradle wrapper、禁止覆盖他人修改和大资源读取限制。
2. `proposal.md` → `design.md` → `specs/model-ritual-framework/spec.md`。
3. `compatibility.md` → `verification.md` → `tasks.md`。
4. 继续本 change 时使用 `openspec-apply-change`；模型开发/框架扩展入口为 `model-ritual-code-dev`，已有业务的模型接线用 `model-ritual-integration`。通用行为/API 手册只查实际修改的主题，不因修改 Java 一并全量加载；工具以当前会话可用工具为准。
5. `openspec/specs/ritual-lifecycle/spec.md`、`ritual-core-automation/spec.md`、`ritual-migration/spec.md`、`ritual-behavior-host/spec.md` 与相关仪式原能力契约。
6. `migrate-rituals-to-model-structures` 的 proposal/design/specs、coverage、镇魂/迦具土交付与性能记录；若已归档则寻找新位置及主 spec。

文档可能落后于代码：skill 中“无行为单测”等旧句不能替代实际测试盘点；`openspec/project.md` §8a 的旧 Gradle 启动建议与当前 AGENTS 冲突时，以当前 AGENTS 的 wrapper 硬性规则为准，不使用 Start-Process 或裸 Gradle。

## 4. 已确认的现状（接手时须复核）

- 已有共同核心宿主、`RitualBehavior` 策略和业务注册；模型只是另一种结构表示，不需要重做业务框架。
- 当前共享布局里有镇魂五阶、迦具土四阶，合计九个；迦具土 T0 合法。
- 迦具土也使用 `ChinkonMonumentBlock` / Part / Pedestal、Assembly 与 Renderer；不是两套独立实现。
- `ModelRitualLayout` 仍内建两张专用表、具体核心识别和固定四槽检查；`forMatch` 以缺 layout ID 的 match key 扫描查找。
- 共用 renderer 仍直接解释迦具土 burning kind/mask；实际供物定位也要随框架一并核对。
- 早期镇魂 T1 样板、缺 ID ownership 和缺省字段有实际兼容逻辑，不能直接删除。
- 已有模型/业务/迁移 GameTest 和不少 JUnit；需要补共用覆盖，而不是宣称从零建测试框架。
- 创建本 change 时大量模型相关文件已被其他工作修改，迦具土测试、资源和设计目录部分未跟踪；不能把它们当作垃圾、孤立试验或本 change 的新增文件。

## 5. 关键源码与资源入口

下列 Java 路径相对 `src/main/java/com/bitsson/gensokyou/`：

| 区域 | 起点 |
|---|---|
| 布局/能力代理 | `ritual/model/ModelRitualLayout.java`、`ModelRitualItemHandler.java` |
| 当前共用装配/方块 | `block/ChinkonMonumentAssembly.java`、`ChinkonMonumentBlock.java`、`ChinkonMonumentPartBlock.java`、`ChinkonMonumentPedestalBlock.java` |
| 原型几何 | `block/ChinkonGeometry.java`（先确认仅哪些兼容路径仍用它） |
| 身份/匹配/槽序 | `ritual/RitualMatch.java`、`RitualMatcher.java`、`RitualPedestals.java` |
| 宿主与包 | `block/entity/RitualCoreBlockEntity.java`、`RitualPedestalBlockEntity.java`、`ModelRitualPartBlockEntity.java`、`PackedRitualBlockEntity.java` |
| 新核心/预览/菜单 | `item/ModelRitualCoreItem.java`、`block/PackedRitualBlock.java`、`client/PackedRitualPreviewRenderer.java`、`menu/RitualCoreMenu.java` |
| 渲染/同步 | `client/renderer/ChinkonMonumentRenderer.java`、`RitualCoreRenderer.java`、`RitualPedestalRenderer.java`、`ritual/RitualRenderState.java` |
| 迁移 | `ritual/migration/MigrationStructure.java`、`RitualMigration.java` 及其既有账本/预览/guard |
| 注册 | `registry/ModBlocks.java`、`ModBlockEntities.java`、`ModItems.java`、`ModCapabilities.java`、`ModCreativeTabs.java`；客户端模型登记继续查 `client/GensokyouClient.java` |
| 业务原实现 | `ritual/behavior/ChinkonHanshouBehavior.java`、`KagutsuchiFlameBehavior.java` |
| 测试/客户端工具 | `testkit/scenario/ModelRitualGameTests.java`、`KagutsuchiModelGameTests.java`、`MigrationGameTests.java`；`testkit/ChinkonMonumentPreview.java`、`KagutsuchiModelPreview.java`、`ModelRitualPerformance.java` |

运行布局位于 `src/main/resources/data/gensokyou/model_rituals/`；源资产和可复现检查位于 `design/chinkon-monument/` 与 `design/kagutsuchi-flame/`。避免整读大 JSON/源模型；优先查字段、汇总摘要和指定采样。

表是起点不是穷尽清单。接手后按真实引用建立调用点清单，尤其检查 Jade、特殊能力与供物渲染的旁路，不能只改表中类名。

## 6. 第一阶段该交付什么

- 当前实际内容/工作树与前序 change 状态说明；清楚哪些改动在接手前就存在。
- 已登记布局与兼容快照、旧格式 fixture 和原有测试的本次运行结果。
- 共用调用点/具体内容登记/兼容适配入口分类。
- 验证矩阵的实际覆盖盘点及分阶段实现顺序。

如果这些没有准备好，不要先一口气重命名十几个类再靠编译补洞。后续按 tasks 分批推进，必要时使用只委托同一注册表的短期适配层。

## 7. 可以自行决定与必须停止的边界

**可自行决定：**内聚的小类如何组合、包内名称、测试 helper 名称、何时删除无用薄包装；使用当前项目约定，不新增依赖或配置。

**需停止并确认：**改 fingerprint/layoutVersion/NBT、支持多皮肤导致身份格式变化、重新导出改几何/占位、改变正式槽数/顺序、统一供能/扣费、扩张原型修复、删除旧阵入口、覆盖他人修改。这些不是本 change 的实现细节。

## 8. 完成标准

不是“类名通用了”或“注册表存在了”，而是：第三种隔离测试定义通过公共路径，现有全部布局与旧格式完全可读、各真实业务/迁移回归通过、供物与动画正常、没有新增运行开销模式，并有对应单测/服务端/客户端/性能证据。未执行的项目要明确保留，不能靠旧报告填满任务。

本会话只负责提案材料与 OpenSpec 校验；新会话负责执行上述工作，不应从本文件推断实现已完成。
