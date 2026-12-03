# 丰穰神的献礼 模型接入状态

更新时间/对应提交：2026-12-03（纯模型设计交付，未提交）
目标范围：`gensokyou:houjouno_teihou_circle`、model family `houjouno_teihou`（待开发定名）、T0/T1/T2；复用仓库已有业务
开发模式：已有业务接入（当前仅完成模型设计交付，尚未开始运行导出与 Java 接入）

## 下一步（续接先读）

- 当前任务：编写运行资产导出脚本（参照 `design/tsukumogami-mound/export_runtime.py` 或通用导出器），校验槽序与四类体积，并开始 `BuiltinModelRituals` 接入
- 文件/符号：`design/houjouno-teihou/houjouno_tier_{0,1,2}.bbmodel`、`design/houjouno-teihou/design-spec.md`、`src/main/java/com/bitsson/gensokyou/ritual/model/BuiltinModelRituals.java`
- 完成判据：导出脚本 `--check` 通过，运行资产布局/网格/图集就绪，且三阶槽序与现有 `houjouno_teihou_circle` 业务核对一致
- 阻塞/未知：业务侧精确 `slotOrder` 与旧 pattern 槽序映射待开发核定；运行态催产特效是否需要额外非 `idle` clip 待开发核定

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/houjouno-teihou/design-spec.md`、`houjouno_tier_{0,1,2}.bbmodel`、`houjouno_atlas.png`（256×256）、`slot_map.png`、`stats.json`（构建脚本 `build_houjouno.py` 已复现并完成五视图/1:1 排列肉眼核检）
- 导出器与核验：待编写运行导出器（`--check` 尚未实现）
- 行为/业务 spec：待开发核对 `houjouno_teihou_circle` 对应行为类与 spec（设计阶段按速查表硬约束完成：母种持续保留、周期催产、留取放与产物落出空间、不按分组限制作物）
- 规则：待开发核对（允许阶级 T0/T1/T2，累计供位 4/8/12）
- 特殊接口：无特殊世界方块宿主；每盘为普通单件种子供位，需保证 `preview_item_*` 导出剔除及上方落物空间
- 配方开发：不在本次模型设计范围内（模型设计不拟定配方或材料成本）

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | 待定 | 4 / `[slot_0..slot_3]`（业务映射待核定） | `idle` (6.0s) | `design/houjouno-teihou/houjouno_tier_0.bbmodel` |
| T1 | 待定 | 8 / `[slot_0..slot_7]`（业务映射待核定） | `idle` (6.0s) | `design/houjouno-teihou/houjouno_tier_1.bbmodel` |
| T2 | 待定 | 12 / `[slot_0..slot_11]`（业务映射待核定） | `idle` (8.0s) | `design/houjouno-teihou/houjouno_tier_2.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：不适用（复用已有 `houjouno_teihou_circle` 业务）。
- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入本次任务时实现。
- [ ] 非 idle 客户端绑定（如需要）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖目标阶级与真实业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/houjouno-teihou/*`：已完成 T0/T1/T2 源模型、256×256 共享图集、五视图预览、1:1 对比排列、稳定供位图、`stats.json` 与设计交接文档；下一步由开发侧走 `model-ritual-integration` 编写导出器并完成代码登记。
- 已有用户工作：无冲突修改。
- 输入变化检查：首次建立模型源。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/houjouno-teihou/build_houjouno.py` | 通过 / 0（离线建模与五视图/1:1 渲染，已逐张打开检查） | T0/T1/T2 | `design/houjouno-teihou/preview_tier_{0,1,2}.png`, `preview_all_tiers_lineup.png`, `slot_map.png` |
| 运行导出 / Gradle / GameTest / 实机客户端 | 未测（纯模型设计阶段未进入代码接入） | — | — |

## 剩余风险与交付边界

- 已实现：T0（4 位）、T1（8 位）、T2（12 位）可编辑 `.bbmodel` 源、共享图集、无缝 `idle` 动画、稳定供位编号图、设计交接与本状态单。
- 自动测试通过：无（未运行 Java/Gradle 测试）。
- 实机验证：未测。
- 未测/失败/后续待办：运行导出器与 `--check`、槽序与既有业务核对、`BuiltinModelRituals` 登记、规则/创造栏/客户端渲染与实机母种催产验收均待开发侧按 `model-ritual-integration` 续接。
