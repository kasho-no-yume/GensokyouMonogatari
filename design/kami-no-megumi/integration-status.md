# 八百万神恩 模型接入状态

更新时间/对应提交：2026-12-05（模型导出与运行时接入、无伤害雷光和进阶/洗练动画；未提交）
目标范围：`gensokyou:kami_no_megumi_circle`，model family 建议 `kami_no_megumi`，阶级 **T1 / T2 / T3 / T4 / T5**（无 T0）；复用已有业务
开发模式：已有业务模型设计交付；导出、注册与演出联动已接入

## 下一步（续接先读）

- 当前任务：逐阶客户端实机验收（模型空/满供台、升阶/洗练约 5 秒 blessing 演出、悬浮、雷光与回收重放）。
- 文件/符号：导出器 `design/kami-no-megumi/export_runtime.py`；联动入口 `YaoyorozuGraceBehavior.buildRenderState`、`ModelRitualAnimations.graceClip`、`YaoyorozuGraceService.performTick/strikeVisualLightning`。
- 已核实槽序：运行布局按模型 authored ID `0..N-1`；八百万神恩 recipe pools 无序收集，并按世界位置排序匹配/结算，没有供位专属配方角色，不需要从旧结构坐标迁移单独槽位身份。
- 未完成：本轮自动导出、选择框和目标 JUnit 已过；真实客户端逐阶外观、5 秒动作与玩家悬浮仍需实机验收。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/kami-no-megumi/build_kami_no_megumi.py`
  - 源模型：`design/kami-no-megumi/kami_no_megumi_t1.bbmodel` ~ `kami_no_megumi_t5.bbmodel`
  - 共享图集：`design/kami-no-megumi/kami_no_megumi_atlas.png`（256×256 RGBA，16 块 64×64 像素风材质）
  - 预览与定位：`preview_t[1-5].png`、`preview_all_tiers_lineup.png`、`slot_map.png`、`blessing_storyboard_t5.png`、`stats.json`
  - 坐标系：16 模型单位 = 1 方块，Y 向上，正面 +Z，核心锚点位于原点 `(0, 0, 0)`（核心顶面 Y=12 模型单位 = 0.75 格，可直接走上并右键核心）。
  - 绕序自检：全 5 阶共 354 个 mesh 元素已通过 `_mesh_winding.outward_mesh` 检查，`reversed_faces=0, repaired_caps=0, errors=0`。
- 导出器与核验：`export_runtime.py`；五阶运行时布局、动画轨道与选中框均由源资产可复现导出。
- 行为/业务：复用现有 `gensokyou:kami_no_megumi_circle` / `YaoyorozuGraceBehavior`；没有更改配方与材料成本。
- 规则：阶级 T1–T5，供位数 4 / 8 / 12 / 16 / 20；复用核心库存与供位；仪式自己的 GUI action 启停，不启用红石 toggle。
- 特殊接口：
  - **玩家升阶/洗练演出净空（⚠）**：核心正上方 `Y+1…Y+8`（模型 `Y=16..144`）保持直通苍穹的露天降神天井，中央半径 `R >= 20` 模型单位（≥ 2.5 格直径）无任何静态实心顶盖、横梁或横穿构件；正面 `+Z` 设宽敞斜坡石阶参道直达核心。
  - **祭品台完整选中框**：每阶全部祭品台静态台体（底座/八角柱/托盘/金沿）均独立归入 `pedestal_body_<id>` 组，供物定位器独立为 `slot_<id>`，预览假物统一命名 `preview_item_*`；两个 clip 均包含全部 `slot_<id>` 轨道。
  - **四类体积拆分建议**：
    - 静态主体：`static_structure`、`core_altar`、`sanctum_backdrop` 静态柱墙屋檐。
    - 动画装饰：`shide_*`、`banner_*`、`wing_*_lamp_*`、`mirror_*`、`wing_door_*`、`gohei_*`、`blessing_sigil_*`（纯视觉，不生成碰撞/世界占位）。
    - 行走碰撞：基坛两级八角台（Y=0..4 / Y=4..8）、正面 +Z 参道斜坡台阶与核心底座（Y=0..12）；避免将神镜/纸垂/神幡/光符纳入碰撞。
    - 最大动画包络：`blessing` 演出时 `blessing_sigil_*` 最高升至 Y ≈ 45（T1）~ Y ≈ 90（T5），始终位于半径 `>= 28` 外圈（绝不侵入中央玩家包络）；主神镜上浮 +7..+16 模型单位，顶部高度仍低于主神门/飞檐顶高。
- 配方开发：本阶段不涉及（待独立玩法任务确认）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `kami_no_megumi` / v1 | 4 / `0..3` | `idle` (6.0s loop), `blessing` (5.0s once) | Source `.bbmodel`, generated layout and selection JSON |
| T2 | `kami_no_megumi_t2` / v1 | 8 / `0..7` | `idle` (6.0s loop), `blessing` (5.0s once) | Source `.bbmodel`, generated layout and selection JSON |
| T3 | `kami_no_megumi_t3` / v1 | 12 / `0..11` | `idle` (6.0s loop), `blessing` (5.0s once) | Source `.bbmodel`, generated layout and selection JSON |
| T4 | `kami_no_megumi_t4` / v1 | 16 / `0..15` | `idle` (6.0s loop), `blessing` (5.0s once) | Source `.bbmodel`, generated layout and selection JSON |
| T5 | `kami_no_megumi_t5` / v1 | 20 / `0..19` | `idle` (6.0s loop), `blessing` (5.0s once) | Source `.bbmodel`, generated layout and selection JSON |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；五阶 locator / animation clip / 包围盒导出；完整台体选择框通过 `--check`。
- [x] definition、独立 T1–T5 rules、四角色与既有 BE 有效方块集合登记。
- [x] 共享核心 layout 组件、五阶背包缩略图/模型选择器、创造栏注册；没有添加生存配方。
- [x] 客户端把服务端 PERFORM 起始时间对齐至 `blessing` clip；升阶、洗练共用一次性动作并在会话完成后回到 `idle`。
- [x] 演出雷光使用外圈无伤害粒子和既有雷声；不创建闪电实体，也不再执行演出伤害/治疗 tick。
- [x] 五阶布局净空资源为玩家悬浮保留核心上方 Y+1..Y+8 中央列；自动化校验目标相关槽位、动画和状态。
- [x] 目标相关 JUnit 通过，覆盖 T1–T5、选中框/供位/动画同步。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/升阶洗练 5 秒演出/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/kami-no-megumi/build_kami_no_megumi.py` | PASS；全阶 `reversed_faces=0, repaired_caps=0, errors=0` | T1–T5 | `stats.json`, previews, `slot_map.png`, `blessing_storyboard_t5.png` |
| `python design/kami-no-megumi/export_runtime.py --check` | PASS；零差异，动画 clip、净空与 bounds 断言通过 | T1–T5 | generated layout / block / item assets |
| `python tools/model_ritual_selection.py --only kami_no_megumi ... --check` | PASS；60 个完整单台选中框 | T1–T5 | `assets/gensokyou/model_ritual_selection/` |
| `python tools/model_ritual_items.py --check` | PASS；五阶物品模型选择器一致 | T1–T5 | `model_ritual_core.json`, `packed_ritual.json` |
| `python tools/lang_audit.py` | PASS | T1–T5 | zh/en keys aligned |
| `python -m unittest tools.test_model_ritual_thumbnails` | PASS；6 tests | all model thumbnails | stdout |
| Gradle `test --tests ...KamiNoMegumiModelTest ...ModelRitualAnimationTest ...ModelRitualCompatibilityTest ...RitualRenderStateTest` (through wrapper) | PASS | T1–T5 + compatibility/render state | `build/agent-logs/20261205-001807-test.log` |

## 剩余风险与交付边界

- 已实现：模型布局和内容登记、非破坏性运行导出、共享库存物品显示、一次性动画绑定，以及无伤害粒子雷光表现。
- 自动验证：目标 JUnit、layout export、选中框生成、物品选择器与语言审计通过。
- 实机验证：未测。
- 未测/后续待办：逐阶外观与空/满供台检查；升阶/洗练真实 5 秒动作、玩家悬浮与回切；旧结构迁移和重载流程实机验收。
