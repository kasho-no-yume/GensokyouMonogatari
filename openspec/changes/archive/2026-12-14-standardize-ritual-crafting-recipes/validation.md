# 验证记录

## 归档复查（2026-12-14）

七色人形操演阵 T3、T4、T5 加入后，正式配方共 71 条（61 条低阶、10 条高阶选材待复核），21 个高阶待设计，赛尔能源 T0 创造专用。[配方主规格](../../../specs/ritual-crafting-guidelines/spec.md)与[灵仪工坊主规格](../../../specs/ritual-crafting-workbench/spec.md)按现行规则同步。起始通用核心严格校验空组件，升阶按同仪式上一可用阶身份匹配，保留核心组件与迁移凭证。

配方生成、来源审计和更新后的覆盖台账检查均通过。来源测试 8 项、`RitualWorkbenchRecipeResourceTest` 5 项、`runRitualWorkbenchGameTest` 22 项全部通过，包含逐条合成 71 条正式配方。工作区日志为 `build/agent-logs/20261214-091354-test.log` 和 `build/agent-logs/20261214-092008-runRitualWorkbenchGameTest.log`。

## 原始验收（2026-12-07）

2026-12-07 完成 `standardize-ritual-crafting-recipes`。正式配方 **68** 条：0 阶 15、1 阶 23、2 阶 23、既有高阶 7；待设计高阶 **24** 个；赛尔能源 T0 仍为创造专用。

## 自动检查

| 检查 | 结果 |
|---|---|
| `python tools/ritual_workbench_recipes.py --check` | 68 条生产配方、24 个待设计阶级；成本、前置核心、排布和书页一致 |
| `python tools/model_ritual_items.py --check` | 93 个模型外观、68 条配方，模型导出沿用正式成本 |
| `python tools/audit_ritual_crafting_sources.py --check` | 全部 61 个低阶核心及材料依赖可达，包含石材、信物、工具、精炼辅料和产灵入口 |
| `python -m unittest discover -s tools -p test_ritual_crafting_sources.py -v` | 4 项通过：当前链可达、0 阶下界材料拒绝、1 阶末地材料拒绝、造化/灵炭/精炼自依赖拒绝 |
| `python tools/audit_model_ritual_coverage.py --check` | 28 类 / 93 阶，68 正式、24 待设计、1 创造专用 |
| `python tools/audit_legacy_ritual_retirement.py` | 93 布局、68 条工作台配方；旧运行入口审计通过 |
| `python tools/lang_audit.py --quiet` | 中文优先、Java 字面量键和数据派生键通过 |
| `python tools/audit_patchouli_book_pages.py` | 96 个条目、7 个模板、143 个正文键通过 |
| `openspec validate standardize-ritual-crafting-recipes --strict` | 通过 |
| `git diff --check` | 通过 |

## Java 与游戏内回归

所有 Gradle 调用经 `tools/gradle_task.ps1`。

- `test --tests com.bitsson.gensokyou.ritual.RitualWorkbenchRecipeResourceTest`：**5 项通过**。验证全阶登记、生产成本与输出、中心连通布局、严格前置核心、同阶石材及唯一发现入口。原本地日志 `build/agent-logs/20261207-003155-test.log`。
- `runRitualWorkbenchGameTest`：**16 项通过**，包括逐条实际合成全部 **68** 个配方。共享及旧独立核心均覆盖正确空物品、改名、自定义数据、方块实体数据、库存、迁移凭证、错误仪式和错误阶级；验证手动合成与自动填料拒绝后输入守恒，并验证满潜影盒材料受保护。原本地日志 `build/agent-logs/20261207-002751-runRitualWorkbenchGameTest.log`。

## 交付入口

- [配方制定规范](../../../../docs/ritual-crafting-guidelines.md)
- [材料获取链审计](../../../../docs/ritual-crafting-material-audit.md)
- [逐阶成本及核心链](../../../../tools/data/ritual_workbench_costs.json)
- [模型仪式覆盖台账](../../../../docs/model-ritual-coverage.md)

高阶最终材料政策待后续确定。既有 7 条高阶配方保留主题材料并登记为 `provisional-high-tier`；另外 24 个高阶保留 `pending-independent-design`，已记录上一可用阶核心链。
