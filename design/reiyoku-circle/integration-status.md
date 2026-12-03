# 灵浴 模型接入状态

更新时间/对应提交：2026-12-03（模型设计首次交付，尚未代码接入）
目标范围：`gensokyou:reiyoku_circle`，model family `reiyoku_circle`，T1 / T2 / T3 / T4 / T5（无 T0）；复用已有灵浴业务
开发模式：已有业务接入（当前仅完成美术与模型源设计，代码与实机接入待开发续接）

## 下一步（续接先读）

- 当前任务：核定灵浴模型的运行时导出方式（含 `visual_water` 纯视觉无碰撞与半透明渲染层需求）及 `r <= 3` 浴区/核心点击碰撞映射
- 文件/符号：设计源位于 `design/reiyoku-circle/reiyoku_circle_tier_{1..5}.bbmodel`；运行侧接入路径待开发定位 `reiyoku_circle` 现有定义与行为类
- 完成判据：确认导出器 `--check` 与四类体积（碰撞/净空/点击/纯视觉水）方案，产出可复现运行资产并完成 `reiyoku_circle` 定义登记
- 阻塞/未知：池面是否保持纯模型视觉水面或联动真实水方块、水体半透明渲染层支持、以及 `reiyoku_circle` 现有 Java/JSON 规则字段待开发核定

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/reiyoku-circle/DESIGN.md`、`reiyoku_circle_tier_{1..5}.bbmodel`、`reiyoku_circle_atlas.png`、`bath_zone_map.png`、`stats.json`、`build_reiyoku_models.py`
- 导出器与核验：待开发核定（需确认是否支持 `visual_water` 纯视觉无碰撞分组及连续弧檐网格导出）
- 行为/业务 spec：已有业务（速查表已核：玩家站入浴区注灵，默认距核心水平半径 3 格、脚底方块 Y 在核心 Y 到 Y+2，不随模型或阶级自动放大；合格玩家阶级 ≤ 仪式阶级）；具体 Java 路径待开发核定
- 规则：待开发核定（累计供位全 0，允许阶级 T1–T5，外部/槽核供能）
- 特殊接口：**⚠ 玩家站入浴区注灵**（核心 `(0,0,0)` 露出可达，内圈 `r <= 3` 格池底可站立且 `+Z` 畅通出入；池面与新模型几何适配待开发核定）
- 配方开发：模型设计阶段不拟定配方、材料成本或进度门槛（待独立玩法/代码任务确认）

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | 待开发核定 | `0 / []` | `idle` | `docs/model-ritual-design-briefs.md`、`design/reiyoku-circle/reiyoku_circle_tier_1.bbmodel` |
| T2 | 待开发核定 | `0 / []` | `idle` | `docs/model-ritual-design-briefs.md`、`design/reiyoku-circle/reiyoku_circle_tier_2.bbmodel` |
| T3 | 待开发核定 | `0 / []` | `idle` | `docs/model-ritual-design-briefs.md`、`design/reiyoku-circle/reiyoku_circle_tier_3.bbmodel` |
| T4 | 待开发核定 | `0 / []` | `idle` | `docs/model-ritual-design-briefs.md`、`design/reiyoku-circle/reiyoku_circle_tier_4.bbmodel` |
| T5 | 待开发核定 | `0 / []` | `idle` | `docs/model-ritual-design-briefs.md`、`design/reiyoku-circle/reiyoku_circle_tier_5.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 源→运行资产可复现；`visual_water`/`anim_*` 纯视觉无碰撞、内池可站立碰撞与四类体积/包围盒正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记（核对 T1–T5 无 T0、0 供位）。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入本次任务时实现。
- [ ] 核对注灵工作态特效绑定（不替代 `idle`）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T1–T5 与真实玩家站入浴区注灵业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观、进入内池站立注灵、核心菜单交互、收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/reiyoku-circle/`：已完成 T1–T5 可编辑 `.bbmodel`、共享 256×256 图集、浴区与动线定位图、逐阶 5 视图及 1:1 全阶排布预览、`DESIGN.md` 与本状态表；下一步由开发侧按 `model-ritual-integration` 接管导出与业务接线。
- 已有用户工作：无（新建独立设计目录，未触碰任何源码/配方/旧 pattern）。
- 输入变化检查：首次设计交付，输入基线为 `docs/model-ritual-design-briefs.md`（2026-12-03 核对版）。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/reiyoku-circle/build_reiyoku_models.py` | 通过（退出码 0；5 阶均 0 供位、1 `idle` 动画） | T1–T5 | `design/reiyoku-circle/preview_all_tiers_lineup.png`、`design/reiyoku-circle/bath_zone_map.png`、`design/reiyoku-circle/preview_tier_{1..5}.png` |
| 运行导出 / 编译 / GameTest / 实机截图 | 未测（模型设计阶段边界外） | T1–T5 | — |

## 剩余风险与交付边界

- 已实现：T1–T5 模型源、共享图集、`idle` 循环、浴区定位图、软件渲染预览自检、设计交接文档。
- 自动测试通过：无（未进入代码接入阶段）。
- 实机验证：未测（需开发接入后实机确认玩家走入内池、碰撞台阶、核心点击与水体渲染效果）。
- 未测/失败/后续待办：运行导出与碰撞/净空生成、池面渲染与真实水方块适配策略、核心/业务接线与 T1–T5 实机验收。
