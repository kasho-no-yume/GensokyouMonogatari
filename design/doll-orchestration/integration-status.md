# 七色人形操演阵 模型接入状态

更新时间/对应提交：2026-12-05（模型设计已交付，未提交）
目标范围：`gensokyou:doll_orchestration_circle`；model family `doll_orchestration`；真实业务阶级 **T3 / T4 / T5**（累计工位 **16 / 32 / 64**）；复用既有业务
开发模式：已有业务接入（设计阶段已完成三阶源模型、共享图集、编号定位图、绕序复检与交接；尚未编写运行导出器与 Java 代码）

## 下一步（续接先读）

- 当前任务：按 `model-ritual-integration` 编写运行导出器，核定 `doll_orchestration_circle` 的真实逻辑 `slotOrder`、核心菜单入口与人形实机展示交互，并导出三阶 runtime layout / 骨骼 OBJ / `model_ritual_selection` 选中框资源。
- 文件/符号：`design/doll-orchestration/build_doll_orchestration.py`（源生成器）、`design/doll-orchestration/doll_orchestration_t{3,4,5}.bbmodel`、`design/doll-orchestration/doll_orchestration_atlas.png`；待新增 `design/doll-orchestration/export_runtime.py` 与运行登记。
- 完成判据：导出器 `--check` 与 `python tools/model_ritual_selection.py --check` 通过；`BuiltinModelRituals` / 独立 `RitualRules` / 核心组件登记完成；相关 JUnit/GameTest 与 T3/T4/T5 客户端实机截图验收通过。
- 阻塞/未知：真实业务 `slotOrder` 映射（当前源模型工位按楼层马蹄弧顺次编号 `0..15 / 0..31 / 0..63`，需开发与既有任务/人形逻辑核定）、核心交互点击格是否仅限中央指挥台及与既有任务编辑器/蓝图的迁移边界（待开发核对）。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/doll-orchestration/build_doll_orchestration.py`
  - 源模型：`design/doll-orchestration/doll_orchestration_t3.bbmodel`（T3 爱丽丝提线工房）、`doll_orchestration_t4.bbmodel`（T4 魔导傀儡剧场）、`doll_orchestration_t5.bbmodel`（T5 七色大歌剧院）、`doll_orchestration_all_tiers_lineup.bbmodel`
  - 共享图集：`design/doll-orchestration/doll_orchestration_atlas.png`（256×256 RGBA）
  - 预览与定位图：`preview_t3.png`、`preview_t4.png`、`preview_t5.png`、`preview_all_tiers_lineup.png`、`preview_t5_interior.png`、`slot_map.png`、`slot_map_floors.png`、`stats.json`
  - 原点/朝向：16 单位/格，Y 向上，Anchor `(0,0,0)` 在中央指挥台基座底面中心，`+Z` 为南侧主入口正面。
  - 分区契约：
    - **静态主体**：底座台基、中央指挥谱台（核心菜单可达）、欧式白墙木构柱廊与蓝绿铜瓦屋顶、分层回廊楼板与护栏、东西侧宽体楼梯、全部工位台体 `pedestal_body_<id>`（每台底座+立柱+八角丝绒托盘+小丝结归入同一 authored 槽组，供导出单个完整长方体选中框）。
    - **动画装饰**（不占世界格碰撞，均位于高空净空之上）：七色绕线轴架（T3 1 组 7 轴 / T4 2 组 14 轴 / T5 7 组 49 轴，往复卷绕 ±22°）、悬吊傀儡操偶十字木架（T3 6 枚 / T4 8 枚 / T5 12 枚，±6.5° 倾摆）、剧场暖灯（T3 2 盏 / T4 4 盏）、T5 中央七色华盖主吊灯（±1.6 单位呼吸微浮）。
    - **真实供物与净空**：`slot_<id>` 位于各工位托盘正上方（`floor_y + 20`，静止零位移轨道），盘面上方保留 ≥ 2 格净空供真实人形展示；预览假物统一命名 `preview_item_*` 仅用于满盘渲染对比，不作为真实槽位。七色丝线仅为视觉装饰，不限制任何工位任务类型。
    - **行走碰撞与可达性**：南向宽石阶直通一层中央指挥台与 16 个一层工位；T4 东西外翼宽 24 单位楼梯直通二层 16 工位回廊（楼梯口外栏杆让位）；T5 东西外翼宽 22 单位两级楼梯（一层→二层、二层→三层）直通二层 24 工位与三层 24 工位回廊（出口栏杆让位，底层与二层净空均为 3 格不碰头）。
- 导出器与核验：未创建（待开发接入阶段实现 `export_runtime.py` 并纳入 `tools/model_ritual_selection.py --check`）。
- 行为/业务 spec：待开发核定（速查表确认已有生存业务：人形从台位接任务，支持等待/重复/通知/取放/合成）。
- 规则：待开发核定（允许阶级 T3/T4/T5；不按颜色限制任务种类）。
- 特殊接口：各工位承载真实人形展示与任务交互；无真实床/蜡烛宿主需求，无需在模型表面放置玩家方块。
- 配方开发：本次纯模型设计任务不含配方与材料成本。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T3 | 待导出（拟 `doll_orchestration_t3`） | 16 / 待开发核定（authored `slot_0..15`，1F 马蹄弧） | `idle` (6.0s 无缝循环) | `design/doll-orchestration/doll_orchestration_t3.bbmodel` |
| T4 | 待导出（拟 `doll_orchestration_t4`） | 32 / 待开发核定（authored `slot_0..15` 1F + `16..31` 2F） | `idle` (6.0s 无缝循环) | `design/doll-orchestration/doll_orchestration_t4.bbmodel` |
| T5 | 待导出（拟 `doll_orchestration_t5`） | 64 / 待开发核定（authored `slot_0..15` 1F + `16..39` 2F + `40..63` 3F） | `idle` (6.0s 无缝循环) | `design/doll-orchestration/doll_orchestration_t5.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 核定 `doll_orchestration_circle` 真实逻辑 `slotOrder`、核心交互锚点及与旧阵蓝图的兼容/迁移策略。
- [ ] 源→运行资产可复现；槽序/locator/四类体积、楼梯行走碰撞与 `pedestal_body_<id>` 完整选中框正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入任务时实现。
- [ ] 非 idle 客户端绑定（如需要）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖 T3/T4/T5 与真实人形任务业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/楼梯行走与各层工位可达性/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/doll-orchestration/build_doll_orchestration.py`：完成 T3/T4/T5 三阶模型、共享图集、五视图、并排图、分楼层供位动线图与自动绕序/间距/无缝循环断言；下一步由开发侧按本交接编写运行导出器并完成接入。
- 已有用户工作：保留 `design/doll-orchestration/` 原有旧阵蓝图、任务编辑器与人形预览图（未修改/未删除）。
- 输入变化检查：已将 `docs/model-ritual-design-briefs.md` 中 `doll_orchestration_circle` 从待建模主表移至“已有模型源”。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/doll-orchestration/build_doll_orchestration.py` | 通过 (exit 0)；绕序全部 `rev=0, cap=0, open=0`；同层工位最小间距 ≥ 21.49u；`pedestal_body_<id>`/`slot_<id>` 严格双射；`idle` 首尾帧无缝 | T3 / T4 / T5 | `stats.json`, `preview_t3.png`, `preview_t4.png`, `preview_t5.png`, `preview_all_tiers_lineup.png`, `preview_t5_interior.png`, `slot_map.png`, `slot_map_floors.png` |
| 运行导出 / `--check` / JUnit / 客户端实机 | 未测（待代码接入阶段执行） | T3 / T4 / T5 | — |

## 剩余风险与交付边界

- 已实现：T3/T4/T5 三阶 `.bbmodel` 源模型（静态尺寸 `12.6×7.8×12.6` / `17.6×13.0×17.4` / `19.7×18.0×19.9` 格，最大动画包络分别为 `13×9×14` / `18×14×18` / `21×19×21` 格）、256×256 共享图集、全套渲染预览与分楼层编号图、全零反转/零敞口绕序复检。
- 自动测试通过：生成器内建绕序、选中框分组双射、同层最小间距与 `idle` 无缝循环断言。
- 实机验证：未测（所有渲染预览图已肉眼打开核对；游戏内运行导出与实机尚未执行）。
- 未测/失败/后续待办：运行导出器与 `model_ritual_selection` 导出、真实逻辑 `slotOrder` 核定、Java 业务登记、JUnit/GameTest 与 T3/T4/T5 客户端实机截图验收。
