# 模型仪式三项变更收尾记录

日期：2026-12-06。

范围：`add-ritual-crafting-workbench`、`refactor-model-ritual-framework`、`migrate-rituals-to-model-structures`。用户要求检查、补齐收尾并归档，并明确授权实机验收任务勾选结项。

## 归属与收尾

- 灵仪工坊负责持久 9×9 容器、填料、合成、UI、模型与既有 30 条正式配方；框架重构负责权威登记、角色、槽序、动画和共享运行接线；模型迁移负责逐阶内容与原业务/迁移接入。
- 当前共 28 类、93 个模型阶级。新增[逐阶覆盖台账](model-ritual-coverage.md)与 `tools/audit_model_ritual_coverage.py`，逐项核对布局、业务/阶级身份、92 个生存获取状态、实际正式配方、发现书页、物品外观枚举与交付入口。运行注册集合另由 JUnit 的 `ModelRitualCompatibilityTest` 核对。
- 现有 30 条正式核心配方继续使用灵仪工坊；62 个生存阶级保留待独立配方设计状态；赛尔能源 T0 为创造专用。后续配方成本按已确认的独立设计方向推进。
- 归档规格以当前模型运行和已完成的 `retire-legacy-multiblock-rituals` 为准，修正早期双轨长期共存、旧凭证展开与普通工作台无序核心配方的要求；保留模型布局身份、库存分账、公共接口和迁移事务要求。
- 保留接手时工作树中已有的退役、配方、书本、语言和运行代码修改。本轮新增覆盖审计并整理文档/规格；资产与业务经济沿用当前实现。

## 实机验收授权

框架的 4.6（实际区块卸载/重新追踪部分）、5.5、8.2、8.3，以及迁移的 2.4/2.5 中外部搬运与实机交互部分、3.4、3.7、4.5 的压力/第三方兼容部分，按用户本次授权勾选结项。逐阶记录中剩余的客户端外观、步行、顶部/边缘交互、低特效/远距、Jade 与第三方管线、固定环境性能对照同样按该授权处理。

本轮未启动游戏客户端、安装第三方模组或采集新性能数据。历史截图和性能样本保留原有覆盖范围；任务状态表示本次授权结项，不新增“实测通过”证据。原接入记录中的未测说明作为历史证据保留。

## 自动验证

所有 Gradle 验证均通过项目 wrapper；完整仪式组与模型独立业务组使用独立 `build/ritual-changes-closeout-*` 世界，灵仪工坊专项使用其既定隔离目录 `build/ritual-workbench-gametest`。

| 检查 | 本轮结果 | 证据 |
|---|---|---|
| `test --tests 'com.bitsson.gensokyou.ritual.*' --tests '*RitualWorkbench*'` | 810 tests，0 failures/errors/skipped；退出 0 | `build/agent-logs/20261206-223638-test.log`；`build/test-results/test/TEST-*.xml`，75 份报告 |
| `runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/ritual-changes-closeout-regression` | 289/289 required 全部通过；退出 0 | `build/agent-logs/20261206-223957-runGameTestServer.log`；全部模型共享契约、实际业务、迁移持久化、特殊库存及防卡边界 |
| `runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/ritual-changes-closeout-independent` | 238/238 required 全部通过；退出 0 | `build/agent-logs/20261206-230038-runGameTestServer.log`；模型独立业务、特殊库存、冲突与回滚 |
| `runRitualWorkbenchGameTest` | 15/15 required 全部通过；退出 0 | `build/agent-logs/20261206-231919-runRitualWorkbenchGameTest.log`；灵仪工坊配方、持久容器、材料守恒与整体模型交互 |
| 覆盖审计 `--write` 后 `--check` | 28 类 / 93 阶；30 正式配方、62 待设计、1 创造专用；退出 0 | `docs/model-ritual-coverage.md` |
| `ritual_workbench_recipes.py --check` | 30 条正式配方、62 待设计；退出 0 | 实际 recipe 与已审查成本快照语义一致 |
| `model_ritual_items.py --check` | 93 个模型外观、30 配方、一个共享核心物品；退出 0 | 实际配方及核心/迁移物品模型选择器 |
| `audit_legacy_ritual_retirement.py` | 93 布局、30 配方，运行无旧 pattern/工具依赖；退出 0 | 退役审计 |
| `check_model_ritual_baseline.py --check` | 157 份冻结文件保持原值；退出 0 | 原冻结基线；3064 份后续资产、11 项已核实显示修订、14 份可选预览缺省独立列出 |
| 人偶、共鸣塔、梦渡三套 `export_runtime.py --check` | 全部退出 0；分别覆盖 T3/T4/T5、T2–T5、T0–T2 | 现有源模型与运行布局/网格/动画资源可复现，本轮只读核对 |
| `model_ritual_selection.py --check` | 80 个有供位布局、1140 个完整单盒选框通过；退出 0 | 零供位布局按工具契约跳过，无拆分选框 |
| `lang_audit.py` | 中英/代码/数据导出语言键审计通过；退出 0 | en 1516、zh 1760，既有 zh-only 244 和动态前缀另列人工范围 |
| OpenSpec 严格校验 | 归档前三项 change、归档后五项主规格均通过；退出 0 | 四份新增主规格及既有 `ritual-migration` |
| 归档与文档检查 | 32/32、51/51、25/25，无未勾选任务；三份 `.openspec.yaml` 保留，活跃目录已移除；当前文档链接与 `git diff --check` 通过 | 三个 `2026-12-06-*` 归档目录、当前框架/逐阶台账/收尾文档及镇魂/炎祭入口 |

本轮自动验证全部完成。三组世界测试分别以最终 289、238、15 项 required 全部通过及 wrapper 退出 0 结案；回滚用例主动注入的预期异常保留在原始日志中。

## 归档与规格同步

已通过 `openspec archive <change> --yes` 同步并归档：

- [灵仪工坊：32/32](../openspec/changes/archive/2026-12-06-add-ritual-crafting-workbench/tasks.md)
- [模型框架重构：51/51](../openspec/changes/archive/2026-12-06-refactor-model-ritual-framework/tasks.md)
- [逐阶模型迁移：25/25](../openspec/changes/archive/2026-12-06-migrate-rituals-to-model-structures/tasks.md)

新增主规格 `model-ritual-authoring`（6 条要求）、`model-ritual-structures`（3 条）、`model-ritual-framework`（15 条）、`ritual-crafting-workbench`（8 条），向既有 `ritual-migration` 追加 3 条模型迁移要求；四份新规格的 Purpose 已补齐。镇魂/炎祭运行交付入口及性能归档中的关联路径已更新。

## 任务对齐

- 工作台 32/32 原已完成；本轮核对现有正式配方、逐阶获取状态和物品外观。
- 框架剩余 4 项结合本轮自动回归与上述实机授权结项，原 `delivery.md` 和 M01–M28 矩阵继续保留历史证据。
- 模型迁移的 2.4/2.5、3.3 依共享模型世界契约、已有发电/额外槽/路由测试及特殊库存迁移证据收口；4.1 用全部 93 阶的逐行接入记录取代早期仅签镇魂/炎祭的台账；4.2 核对无尽藏六阶与人形程序/随身库存分账；4.3 增加当前布局与获取台账自动审计。客户端、外部兼容及性能部分按授权结项。
- 本次只归档指定的三项变更；其他活跃变更继续保留其自身任务与状态。
