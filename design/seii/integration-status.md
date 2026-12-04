# 星移之仪 模型接入状态

<!-- 首次接入按 model-ritual-integration 模板填写；续接只维护这一个文件。 -->

更新时间/对应提交：2026-12-04；`design/seii/` 下生成器、图集砖、三阶 bbmodel、预览与 stats.json 均为本次新增、尚未提交
目标范围：业务 ID `seii_circle`；model family `seii_circle`；此次阶级 T1/T3/T5（累计供位 4/12/20）；已有业务接入
开发模式：已有业务接入；模型设计阶段未读业务源码与旧 pattern，槽序映射、碰撞/点击/净空范围待开发核定

## 下一步（续接先读）

- 当前任务：把三阶源模型导出为运行资产并接线（导出器、layout、独立规则、选中框）。
- 文件/符号：`design/seii/build_seii_model.py`（生成器）、`design/seii/seii_circle_t{1,3,5}.bbmodel`、`design/seii/seii_circle_atlas.png`；目标尚无 `export_runtime.py`。
- 完成判据：导出器 `python design/seii/export_runtime.py --check` 逐字节通过；layout 的 slots/slotOrder 与下表一致；`python tools/model_ritual_selection.py --check` 通过。
- 阻塞/未知：业务逻辑索引→authored ID 的映射未交接；运行时是否支持骨骼静态旋转（`*_axis` 外层骨骼）待核对。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：见上。图集砖源 `design/seii/seii_atlas_tiles.py`（ASCII，由 `tools/gen_tex.py::render` 渲染后拼进 256×256；未放 `tools/textures/`，免得 `--write-assets` 全量扫描写进 assets）。
- 导出器与核验：无；本次未写。
- 行为/业务 spec：未读；按 `docs/model-ritual-design-briefs.md` 目标行：T1/T3/T5、累计供位 4/12/20。
- 规则：未读（模型设计不拟定配方、材料、进度门槛）。
- 特殊接口：增幅核在核心 GUI 额外槽 0，模型内不设；所有供盘留给催化剂；采纳/保留在 GUI，模型装饰不做功能台；核心上方留光柱通道。
- 配方开发：模型设计阶段无配方源。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | 未导出 / 未定 | 4 / [0,1,2,3] | idle（24 s 循环） | `design/seii/stats.json` |
| T3 | 未导出 / 未定 | 12 / [0…11] | idle（24 s 循环） | `design/seii/stats.json` |
| T5 | 未导出 / 未定 | 20 / [0…19] | idle（24 s 循环） | `design/seii/stats.json` |

## 交接事实（开发直接照用）

- 坐标：16 模型单位/格，Y 向上，+Z 正面；原点 = 核心（anchor）方块底面中心，核心占 x,z∈[-8,8]、y∈[0,16]（与 `design/_model_ritual_selection.py` 的 `vertices/16 + [.5,0,.5]` 一致）。核心格内无任何模型几何。
- 供位：authored ID = 0…n-1，顺序为「先内圈后外圈，每圈自正面右前 (+X,+Z) 起、俯视顺时针」。逐槽台格、locator、选中框 AABB 见 `stats.json` 的 `pedestal_cells / locators / checks.pedestal_selection_bounds`，图见 `slot_map.png`。台体归入静态组 `pedestal_body_<id>`，locator 组 `slot_<id>` 是它的兄弟组。
- 台格：外圈台立在 4 单位高的台基上，整台落在台格内；T3/T5 内圈台立在 12 单位高的内台上，台格取台体中点所在格（y=1），台体 AABB 向下溢出 0.25 格，按契约整框不切分。
- 动画：只有 `idle`，24 s。轨道：`ecliptic_spin`（黄道弧绕自身斜轴 1 圈）、`inner_spin`（内环绕竖轴 −2 圈，T5 为 +2）、`ring_b_spin`（仅 T5，斜环 −1 圈）、`fate_spin`（T3/T5 命轨环，走一格停 1.5 s、12 步一圈）、`slot_<id>` 零位移。最大动画包络 = 静态包围盒（`checks.anim_envelope_*`）。
- 体积（碰撞/点击/净空为设计建议，待核定）：
  - 视觉：面数 T1 1216 / T3 2400 / T5 3608（静态与动画分列见 `stats.json`）。
  - 碰撞：台基与内台按台面高度铺（外台 0.25 格、内台 0.75 格），踏步石 0.5 格；星柱、紫晶、尖峰、星钉为纯视觉不占位；星环为动画装饰，不占位、不碰撞。
  - 点击：核心 = 真实方块（模型留空）；每台一个台格；盘区可点击范围建议取台体 AABB 并向上扩 0.5 格覆盖供物悬浮区。
  - 净空：核心正上方 y>16、半径 ≥ 11.3 的竖直通道无几何（自检最小半径 T1 16 / T3 20 / T5 23）；台基与内台每级 ≤ 0.5 格，在 0.6 格步高内可直接走上，正四方向另设踏步石。

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：明确玩法/供位/费用契约（本次不适用，已有业务）。
- [ ] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确。
- [ ] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [ ] 共享核心 layout 组件、背包外观及创造栏；配方/升级仅在另行确认玩法成本并纳入本次任务时实现。
- [ ] 非 idle 客户端绑定（如需要）；JEI/指导书/中文翻译入口。
- [ ] 目标相关 JUnit/GameTest 通过，确实覆盖目标阶级与真实业务。
- [ ] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [ ] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/seii/build_seii_model.py`：新增生成器；`python design/seii/build_seii_model.py` 一键重建全部产物并跑设计侧自检。
- `design/seii/seii_atlas_tiles.py`：新增图集 ASCII 砖（12 块）。
- 产物：`seii_circle_t{1,3,5}.bbmodel`、`seii_circle_atlas.png`、`preview_*.png`、`slot_map.png`、`stats.json`。
- 已有用户工作：`design/seii/gen_seii.py` 是旧 pattern 生成器，未读未改。
- 输入变化检查：业务阶级、台数或核心宿主若变，改 `build_t1/t3/t5` 的台位与环参数后重跑生成器。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/seii/build_seii_model.py` | 通过：槽数 4/12/20，绕序需翻面 0，`problems=[]` | T1/T3/T5 | `design/seii/stats.json` |
| `python tools/gen_tex.py design/seii/seii_atlas_tiles.py` | 通过：12 块砖，0 failed | 共享图集 | `tools/textures/_preview/`（gitignore） |
| 预览图人工查看 | 已打开检查（含 idle 0/6/12/18 s 采样） | T1/T3/T5 | `preview_*.png`、`slot_map.png` |
| 导出器 `--check`、JUnit/GameTest、实机 | 未测 | — | — |

## 剩余风险与交付边界

- 已实现：三阶源模型、共享图集、供位编号图、idle、生成器与设计侧自检。
- 自动测试通过：仅生成器自检（绕序、台格与选中框、核心格、光柱通道、动画包络）。
- 实机验证：无（未做运行导出与客户端验收）。
- 未测/后续待办：导出与接线；槽序映射核定；骨骼静态旋转与线性关键帧在运行时的表现；台体 AABB 跨格显示；碰撞/点击/净空按建议核定；图集相邻砖无留白，运行时采样是否渗色待实机看。
