# 万象共鸣之仪 模型接入状态

更新时间/对应提交：2026-12-01（仅完成美术/模型源交付，未提交）
目标范围：业务 ID `gensokyou:resonance_relay`、model family `resonance_relay`、阶级 T2/T3/T4/T5；复用已有无线灵力路由塔业务
开发模式：已有业务接入（纯模型设计交付完成，待代码侧导出与接线）

## 下一步（续接先读）

- 当前任务：为 `design/resonance-relay/` 编写运行导出器 `export_runtime.py`（支持 `--check`），并核对客户端运行态动画 `active` 绑定与光束锚点高度。
- 文件/符号：`design/resonance-relay/export_runtime.py`（待新建）、`BuiltinModelRituals`、`resonance_relay` 对应行为/渲染绑定（待开发定位）
- 完成判据：`export_runtime.py --check` 零报错；4 个阶级运行布局/网格导出完成，核心 GUI 与光束显示经实机验收。
- 阻塞/未知：1) 运行态动画 `active` 的客户端状态判定源（是否有活跃路由流量/启停态）待开发核对；2) 既有路由光束起止点 Y 偏移是否需挂到塔顶发射核待开发核对；3) T2–T5 配方成本与材料进度尚未锁定；4) 60 格高塔在客户端渲染剔除包围盒（`getRenderBoundingBox`）需确认不提前裁切。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/resonance-relay/design-spec.md`、`resonance_relay_tier_{2,3,4,5}.bbmodel`、`resonance_relay_atlas.png`（256×256）、`build_resonance_relay.py`、`layout_map.png`、`preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`
- 导出器与核验：未创建（待开发按模型仪式框架补齐 `export_runtime.py` 及 `--check`）
- 行为/业务 spec：依据 `docs/model-ritual-design-briefs.md`，业务已存在（无线灵力路由塔，零缓存，GUI 配输入/输出链接）；具体 Java 符号待开发核对
- 规则：待开发核对（允许阶级 T2/T3/T4/T5，无供盘、无灵力核心槽）
- 特殊接口：既有无线路由光束可视空间（全中轴与塔顶发射冠已留空）；无祭品台、无 SpiritBank/电池仓
- 配方源：`design/resonance-relay/recipes.json`（仅美术建议草案，9 格无序，材料进度与升级输入待开发核定）

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T2 | `gensokyou:resonance_relay_t2` / 待定 | `0` / `[]` | `idle`, `active` | `design/resonance-relay/resonance_relay_tier_2.bbmodel` |
| T3 | `gensokyou:resonance_relay_t3` / 待定 | `0` / `[]` | `idle`, `active` | `design/resonance-relay/resonance_relay_tier_3.bbmodel` |
| T4 | `gensokyou:resonance_relay_t4` / 待定 | `0` / `[]` | `idle`, `active` | `design/resonance-relay/resonance_relay_tier_4.bbmodel` |
| T5 | `gensokyou:resonance_relay_t5` / 待定 | `0` / `[]` | `idle`, `active` | `design/resonance-relay/resonance_relay_tier_5.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 源→运行资产可复现；`export_runtime.py --check`、四类体积、60 格高塔渲染包围盒与碰撞代理正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、T2–T5 配方/升级、背包外观及创造栏。
- [ ] 非 idle 客户端运行态 `active` 动画绑定与既有路由光束视觉衔接；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，覆盖 T2–T5 与无线路由业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/核心菜单链接/光束/idle 与 active 切换/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/resonance-relay/`：完成魔导高塔版 T2–T5 源 `.bbmodel`（高度约 18/30/45/60 格，石砌尖拱廊+翘角飞檐+浮空碎石+盛放莲冠）、共享图集、双动画（`idle` + `active`）、预览图、定位图、`design-spec.md` 与 `recipes.json` 草案；下一步从编写 `export_runtime.py` 与核对 `resonance_relay` 业务渲染绑定续接。
- 已有用户工作：原 `design/wanxiang-resonance/integration-status.md` 存在与速查表冲突的旧草稿（误写为 T0–T5 与 1–6 供位），已保留文件并标注重定向至本目录。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/resonance-relay/build_resonance_relay.py`（含 `_mesh_winding.outward_mesh` 全量绕序校验） | 通过 / 退出码 0 | T2–T5 | `design/resonance-relay/preview_tier_{2,3,4,5}.png`, `preview_all_tiers_lineup.png`, `layout_map.png` |
| 运行导出 / Gradle / GameTest / 实机截图 | 未测（纯模型设计交付阶段） | — | — |

## 剩余风险与交付边界

- 已实现：T2–T5 源模型、共享图集、无缝 `idle`/`active` 双动画、渲染预览、定位图与设计交接单。
- 自动测试通过：仅源构建与 mesh 绕序校验；Java/GameTest 未跑。
- 实机验证：未测。
- 未测/失败/后续待办：运行资产导出、Java 登记与规则、客户端 `active` 动画状态接线、高塔渲染包围盒与光束起止点实机检查。
