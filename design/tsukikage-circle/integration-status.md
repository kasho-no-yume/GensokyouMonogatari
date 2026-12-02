# 月影水镜 模型接入状态

更新时间/对应提交：2026-12-02（工作树新增设计资产，未提交）
目标范围：`gensokyou:tsukikage_circle`，model family 待开发确定（建议 `tsukikage_circle`），当前业务阶级 T0 / T1；复用已有业务
开发模式：已有业务接入（当前仅完成模型设计交付，尚未进入代码导出与接入）

## 下一步（续接先读）

- 当前任务：核对业务阶级范围（当前为 T0/T1；原速查表提及的 `design/tsukikage-monument/` 在当前工作树不存在），编写/复用运行导出器（含 `--check`），核定 T1 逻辑 `slotOrder` 并生成运行资产。
- 文件/符号：`design/tsukikage-circle/tsukikage_circle_tier_{0,1}.bbmodel`、`design/tsukikage-circle/tsukikage_circle_atlas.png`、运行导出脚本（待建）、`BuiltinModelRituals`（待接）
- 完成判据：导出器 `--check` 通过，运行 layout / 网格 / 四类体积与包围盒核对无误，完成核心登记与实机验收。
- 阻塞/未知：原速查表记录的 T2/T3 源模型去向（当前仓库不存在 `design/tsukikage-monument/`）；T1 四供位与既有业务槽序的精确映射（`slotOrder`）；是否需要夜间产灵工作态客户端特效绑定，待开发核对。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/tsukikage-circle/design-spec.md`、`tsukikage_circle_tier_{0,1}.bbmodel`、`tsukikage_circle_atlas.png`（256×256，全 mesh 已通过 `_mesh_winding.outward_mesh` 校验）
- 导出器与核验：未创建（待开发接入阶段补齐并支持 `--check`）
- 行为/业务 spec：按 `docs/model-ritual-design-briefs.md` 核对——按月时运转，日落始明、夜半盈满、破晓隐没；具体 Java 行为类待开发核实。
- 规则：当前业务允许阶级 T0 / T1；累计供位 0 / 4；toggleable 与祭品细节待开发核实。
- 特殊接口：无（不另加额外玩法门槛；T0 严格无供盘）。
- 配方开发：不在本次模型设计范围内，待独立玩法/代码任务确认。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | 待开发确定 | 0 / `[]` | `idle` (10.0s) | `design/tsukikage-circle/tsukikage_circle_tier_0.bbmodel` |
| T1 | 待开发确定 | 4 / 待开发核定（源 ID：`slot_0..slot_3`） | `idle` (12.0s) | `design/tsukikage-circle/tsukikage_circle_tier_1.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入本次任务时实现。
- [ ] 非 idle 客户端绑定（如需要）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖目标阶级与真实业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/tsukikage-circle/build_tsukikage_circle.py`：完成当前业务 T0/T1 模型、共享图集、供位编号图、5 合 1 审阅图、1:1 排布图与 `stats.json` 的可复现生成；下一改动由开发侧核对阶级范围、编写运行导出器并接入 `BuiltinModelRituals`。
- 已有用户工作：无冲突；未改动任何 Java 源码、配方或旧 pattern。
- 输入变化检查：以 `docs/model-ritual-design-briefs.md`（核对日期 2026-12-01）第 46 行为准，并补记 `design/tsukikage-monument/` 缺失事实。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/tsukikage-circle/build_tsukikage_circle.py` | 通过 / 0（全 mesh 绕序归一化无错误） | T0, T1 | `design/tsukikage-circle/preview_tier_{0,1}.png`、`slot_map.png`、`lineup_preview.png` |
| 运行导出 / Gradle 测试 / 实机截图 | 未测 | T0, T1 | 待开发接入阶段补齐 |

## 剩余风险与交付边界

- 已实现：当前业务 T0/T1 可编辑 `.bbmodel` 源、共享图集、`idle` 循环、供位定位图、设计交接单与本状态文件。
- 自动测试通过：无（纯模型设计交付）。
- 实机验证：未测（仅通过离线软件渲染 5 合 1 审阅图与 1:1 排布图目视核验）。
- 未测/失败/后续待办：核对是否还需补做 T2/T3 模型、运行资产导出器、逻辑 `slotOrder` 核定、Java 登记、自动化测试与客户端实机验收。
