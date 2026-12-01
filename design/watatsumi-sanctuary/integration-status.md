# 绵津见神之藏模型接入状态

更新时间：2026-12-01；代码接入、自动测试及本次隔离客户端验收已完成。
目标范围：`gensokyou:watatsumi_circle`，模型 family `watatsumi_sanctuary`，T0–T2；复用既有业务。
开发模式：已有业务接入（`WatatsumiBehavior` 已实现，走 `model-ritual-integration`）。

## 下一步（续接先读）

- 2026-12-01 续修渲染剔除：导出链路已接入 `design/_mesh_winding.py`，仅修正渲染网格；布局/源模型/贴图不变。测试、客户端证据与未测范围见 `design/model-winding-fix.md`。
- 当前任务：本次接入已完成；后续按需补第三方管线、负载性能与完整动线。共享证据见 `design/resource-model-integration.md`。
- 文件/符号：`design/watatsumi-sanctuary/build_watatsumi.py`、`design/watatsumi-sanctuary/recipes.json`、`ritual/behavior/WatatsumiBehavior.java`。
- 完成判据：可复现导出 `--check`、编译/目标 JUnit、逐阶真实业务与无旧模板 GameTest、客户端截图核验通过。
- 阻塞/未知：无。

## 已核实输入

- 设计交接/源模型/图集：`design/watatsumi-sanctuary/design-spec.md`、`watatsumi_tier_0..2.bbmodel`、`watatsumi_atlas.png`（256×256）；所有 `slot_i` 为 root 直属骨骼，假物统一命名 `preview_item_*`。
- 导出器与核验：`export_runtime.py` 已实现，三阶 `--check` 逐字节通过；源模型与图集未改动。
- 行为/业务：`ritual/behavior/WatatsumiBehavior.java`（独立实现 `RitualBehavior`，不继承 `ToolSacrificeBehavior`，不改钓鱼池/海洋特产池/埋藏宝藏逻辑）。
- 规则：`watatsumi_circle`、`toggleable: true`、无启动祭品、允许阶级 `[0, 1, 2]`。
- 特殊接口：原灵力核心插槽、原祭品台库存与自动化；无新增专用库存。
- 配方源：`design/watatsumi-sanctuary/recipes.json`（每阶 9 格，0 阶纯主世界，高阶消耗上一阶空核心，已核对）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:watatsumi_sanctuary` / v1 | 4 / `[0..3]` | idle (6s) | `watatsumi_circle.json` & `stats.json` |
| T1 | `gensokyou:watatsumi_sanctuary_t1` / v1 | 4 / `[0..3]` | idle (8s) | `watatsumi_circle.json` & `stats.json` |
| T2 | `gensokyou:watatsumi_sanctuary_t2` / v1 | 4 / `[0..3]` | idle (12s) | `watatsumi_circle.json` & `stats.json` |

## 接入待办

- [x] 源→运行资产可复现（`export_runtime.py --check`）；槽序/locator/四类体积与包围盒。
- [x] Definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、全阶配方/升级、背包外观及创造栏。
- [x] 指导书/JEI 通用组件路径/中英文翻译入口更新。
- [x] 模型相关 JUnit 127 项、模型 GameTest 116 项及无旧模板 40 项通过，覆盖 T0–T2 四槽真实业务与迁移。
- [x] 逐阶客户端外观/空满台/idle/原菜单业务及迁移还原截图核验。

## 剩余风险与交付边界

- 已实现：0~2 阶 Blockbench 源模型、共享图集、空/满台预览图、`slot_map.png`、1:1 同框图、`recipes.json`、`stats.json` 与设计交接单。
- 验收完成：逐阶核心、真实献竿、扣费、原钓鱼/特产池对账、库存、迁移与截图通过；未测边界见共享验收记录。
- 额外修复：补原业务遗漏的水蓝光柱 `buildRenderState`；未改钓鱼池、产量、费用或冷却。
