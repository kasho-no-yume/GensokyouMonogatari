# 星移之仪 模型接入状态

<!-- 首次接入按 model-ritual-integration 模板填写；续接只维护这一个文件。 -->

更新时间/对应提交：2026-12-04；三阶运行导出、内容接线、自动回归与客户端验收完成；后续已将中央星盘拆为独立 idle 骨骼并重建资源
目标范围：业务 ID `seii_circle`；model family `seii_circle`；此次阶级 T1/T3/T5（累计供位 4/12/20）；已有业务接入
开发模式：已有业务接入；复用 SeiiBehavior / SeiiService，保留已有源模型与图集

## 下一步（续接先读）

- 当前任务：原接入已完成；最新外观修改仅让核心刻度星盘独立缓转，源与运行资源已重建。本轮按用户要求未重跑测试。后续业务配方/生存核心合成若另行确认成本，再独立开发。
- 文件/符号：`export_runtime.py::SeiiExporter / flatten_axes`；`BuiltinModelRituals.seiiCircle()`；`SeiiModelGameTests`、`SeiiModelPreview`。
- `core_visual` 已并入 body；`core_dial_spin` 是独立 idle 骨骼；四角色 blockstate 使用空壳模型，原核心晶体由现有 renderer 的模型分支隐藏。
- 完成判据：目标导出与全库物品/缩略图/选中框检查；三阶真实洗练、迁移与客户端截图检查。
- 无实现阻塞；生存核心合成成本不在本次任务中，未新增配方。现有业务数据只有 `seii_core_1`，不推测二/三阶核配方。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：见上。图集砖源 `design/seii/seii_atlas_tiles.py`（ASCII，由 `tools/gen_tex.py::render` 渲染后拼进 256×256；未放 `tools/textures/`，免得 `--write-assets` 全量扫描写进 assets）。
- 导出器与核验：`python design/seii/export_runtime.py [--check]`；`tools/test_seii_model_export.py` 对比实际骨骼/背包 OBJ 与源模型层级变换、UV 和包围盒。
- 行为：`SeiiBehavior`、`SeiiService`；T1/T3/T5，累计供位 4/12/20；催化剂配方按物品池匹配，不依赖台位坐标排序。
- 独立规则：`RitualRules.Settings(seii_circle, [], false, [1,3,5])`。此处 `toggleable=false` 保留原有自定义开始/取消按钮，避免额外通用启停按钮；已核对 `RitualCoreBlockEntity.serverTick` 在 enabled 时直接推进行为，不以 toggleable 门控。实际业务测试覆盖 enabled 推进。
- 特殊接口：增幅核在核心 GUI 额外槽 0，模型内不设；所有供盘留给催化剂；采纳/保留在 GUI，模型装饰不做功能台；核心上方留光柱通道。
- 配方开发：模型设计阶段无配方源。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `gensokyou:seii_circle` / v1 | 4 / [0,1,2,3] | idle（24 s 循环） | 源模型 + `stats.json` + 运行导出 |
| T3 | `gensokyou:seii_circle_t3` / v1 | 12 / [0…11] | idle（24 s 循环） | 同上 |
| T5 | `gensokyou:seii_circle_t5` / v1 | 20 / [0…19] | idle（24 s 循环） | 同上 |

## 交接事实（开发直接照用）

- 坐标：16 模型单位/格，Y 向上，+Z 正面；原点 = 核心（anchor）方块底面中心，核心占 x,z∈[-8,8]、y∈[0,16]（与 `design/_model_ritual_selection.py` 的 `vertices/16 + [.5,0,.5]` 一致）。核心格内仅允许 `core_visual` 与 `core_dial_spin` 的视觉几何，其他主体与动画装饰仍避开这一格。
- 视觉中心：铜绿方台、金边刻度星盘与低位紫晶星核填补原方框空洞，四根铜绿晶冠柱围住中心；T1/T3/T5 冠顶逐阶增高，台脚分别落在 y=4/12/12 的已有台面。中央星核最高 y=16，上方仍为贯通的光柱通道；仅刻度星盘作为独立视觉骨骼旋转，不新增供位或功能台，材质完全复用原图集。
- 供位：authored ID = 0…n-1，顺序为「先内圈后外圈，每圈自正面右前 (+X,+Z) 起、俯视顺时针」。逐槽台格、locator、选中框 AABB 见 `stats.json` 的 `pedestal_cells / locators / checks.pedestal_selection_bounds`，图见 `slot_map.png`。台体归入静态组 `pedestal_body_<id>`，locator 组 `slot_<id>` 是它的兄弟组。
- 台格：外圈台立在 4 单位高的台基上，整台落在台格内；T3/T5 内圈台立在 12 单位高的内台上，台格取台体中点所在格（y=1），台体 AABB 向下溢出 0.25 格，按契约整框不切分。
- 动画：只有 `idle`，24 s。轨道：`core_dial_spin`（核心刻度星盘绕竖轴 1 圈）、`ecliptic_spin`（黄道弧绕自身斜轴 1 圈）、`inner_spin`（内环绕竖轴 −2 圈，T5 为 +2）、`ring_b_spin`（仅 T5，斜环 −1 圈）、`fate_spin`（T3/T5 命轨环，走一格停 1.5 s、12 步一圈）、`slot_<id>` 零位移。采样动画包络见 `checks.anim_envelope_*`，本轮新增中心未扩大原包络。
- 体积（碰撞/点击/净空为设计建议，待核定）：
  - 视觉：面数 T1 1620 / T3 2804 / T5 4036；整体尺寸与原动画包络保持一致，视觉中心自身范围见 `checks.visual_core_bounds_units`。
  - 碰撞：台基与内台按台面高度铺（外台 0.25 格、内台 0.75 格），踏步石 0.5 格；星柱、紫晶、尖峰、星钉为纯视觉不占位；星环为动画装饰，不占位、不碰撞。
  - 点击：核心菜单入口仍在真实核心方块格，视觉中心不增加功能入口；每台一个台格；盘区可点击范围建议取台体 AABB 并向上扩 0.5 格覆盖供物悬浮区（台体选中框仍只覆盖完整台体，不包含供物空间）。
  - 净空：核心正上方 y>16、半径 ≥ 11.3 的竖直通道无几何（自检最小半径 T1 13 / T3 13.6 / T5 15.6）；台基与内台每级 ≤ 0.5 格，在 0.6 格步高内可直接走上，正四方向另设踏步石。

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：明确玩法/供位/费用契约（本次不适用，已有业务）。
- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观及创造栏；未添加未确认的核心合成配方。
- [x] 仅 idle，无需新增 clip 绑定；原星移业务演出继续使用；指导书添加模型入口和中文操作说明，JEI 沿用共享 layout 子类型。
- [x] 目标相关 JUnit/GameTest 通过，确实覆盖目标阶级与真实业务。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [x] 外部兼容/性能不作未实测结论，未测项在末尾明确列出。

## 本次改动与续接定位

- `design/seii/build_seii_model.py`：`add_visual_core` 构建三阶中心，并将 `core_star_dial` 拆为 root-level `core_dial_spin` idle 骨骼，每个 24 s 循环旋转一周；自检区分正式视觉中心与误入核心格的其他构件，继续检查光柱通道与动画包络；`python design/seii/build_seii_model.py` 一键重建全部产物。
- `design/seii/seii_atlas_tiles.py` 与共享图集：沿用原有 12 块图集砖，本轮未改配色或像素。
- 产物：`seii_circle_t{1,3,5}.bbmodel`、`seii_circle_atlas.png`、`preview_*.png`、`slot_map.png`、`stats.json`；新增近景 `preview_center_details.png`，`preview_core_t{1,3,5}.png` 改用正式中心而非临时方块占位。
- 已有用户工作：`design/seii/gen_seii.py` 是旧 pattern 生成器，未读未改。
- 输入变化检查：业务阶级、台数或核心宿主若变，改 `build_t1/t3/t5` 的台位与环参数后重跑生成器。
- `export_runtime.py`：只读源文件；去除静态轴包装并合成绝对旋转轨道，静态倾角只应用一次；T5 的 90° 父轴以 20 Hz 线性轨道烘焙，40 Hz 中间点矩阵误差 < 1e-4。背包 OBJ 使用 idle=0 的真实姿态。
- 真实台格由台体包围盒中点核对 `stats.json`，不是悬浮 locator 所在格；供物点击区域与完整台体外框分别导出。台基顶面量化不向上溢出；星柱、晶簇、冠柱和星环不生成碰撞。
- 共用导出器仅增加非连续阶级、真实台格与背包姿态三个扩展点；已有内容默认路径保持原样。
- `SeiiBehavior.appendOfferingChecklist` 改用 `RitualRulesResolver`；物品/迁移物品选择器、三阶 GUI 缩略图与四角色资源由生成链路维护。
- 语言键补正：补齐中英文 `item.gensokyou.seii_circle{,_t3,_t5}` 和四角色 `block.gensokyou.seii_circle{,_part,_tray,_pedestal}`。此前客户端只比较核心/凭证名称一致性，未验证译文存在；`SeiiModelPreview` 现会拒绝原始键名，`lang_audit.py` 新增从 layout ID 推导全部模型核心名称键的审计，已先复现缺失三键再验证修复。
- 源模型/图集核对摘要：`build/seii-model-evidence/source-sha256.json`；缩略图拼图 `build/seii-model-evidence/thumbnails.png` 已打开检查。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/seii/build_seii_model.py` | 通过：槽数 4/12/20，绕序需翻面 0，`problems=[]` | T1/T3/T5 | `design/seii/stats.json` |
| `python tools/gen_tex.py design/seii/seii_atlas_tiles.py` | 通过：12 块砖，0 failed | 共享图集 | `tools/textures/_preview/`（gitignore） |
| 预览图人工查看 | 已打开检查（含 idle 0/6/12/18 s 采样） | T1/T3/T5 | `preview_*.png`、`slot_map.png` |
| 本轮中心预览人工查看 | 已打开三阶整体、中心近景及 T1 idle 采样检查；台脚衔接、中心轮廓与光柱通道正常 | T1/T3/T5 | `preview_core_t{1,3,5}.png`、`preview_center_details.png`、`preview_idle_t1.png` |
| 与修改前模型逐项比对 | 通过：仅新增 core_visual 的 16/16/20 个构件；原构件及 UUID、层级、供位、选中框、idle、整体尺寸与动画包络完全一致，图集逐字节一致 | T1/T3/T5 | 与本轮修改前 HEAD 对比；生成器自检 `problems=[]`、绕序需翻面 0 |
| `python design/seii/export_runtime.py --check` | 通过；槽数 4/12/20、面数 1620/2804/4036，绕序翻面/封盖修复均为 0；代理格 65/175/313 | T1/T3/T5 | 运行 layout 与导出摘要 |
| `python -m unittest tools.test_seii_model_export tools.test_model_ritual_thumbnails` | 8 tests，0 failed | 三阶 + 全库缩略图 | 命令输出 |
| 目标 JUnit（registry/compatibility/animation/selection/Seii） | 最终 267 tests，0 failed/0 skipped | 三阶 + 原兼容基线 | `build/test-results/test/`；`build/agent-logs/20261204-203437-test_--tests__SeiiModelTest_--tests__ModelRitualRegistryTest.log` |
| `runGameTestServer -PseiiModelTestsOnly -PgameTestDirectory=build/seii-model-gametest-focused` | 最终 16 required 全通过；三阶各含真实洗练、迁移、保护/回滚、步行、共享库存契约，另测创造栏 | T1/T3/T5 | 同上（最终 false 启停规则）；首轮 `20261204-202936-runGameTestServer.log` |
| 物品/缩略图/选中框 `--check` | 74 变体、74 缩略图；62 个有台布局/688 个完整外框，全通过 | 全库 | 各生成器 |
| 冻结基线 + lang audit | 157 个冻结文件不变；语言检查通过 | 全库 | `tools/check_model_ritual_baseline.py --check`、`tools/lang_audit.py` |
| 模型名称键修复 | 中英文各补 7 键，无重复；扩展后的 lang audit 已先复现缺三键再通过；`compileJava processResources` 成功并同步运行资源 | 三阶核心 + 四角色 | `build/agent-logs/20261204-205239-compileJava_processResources.log`；客户端名称断言已补，本轮未重跑完整客户端流程 |
| 旧导出器 `--check` | 思兼 T1–T3、造化 T0–T5 逐资源通过，共用导出器默认输出不变 | 原有 9 阶 | 对应旧导出器 |
| `runClient -PseiiModelPreview` | `SEII_CLIENT PASS layouts=3`；真实 GUI 开始/采纳/保留、精确灵力结算、GUI 迁移/再展开、核心与凭证外观/缩略图/非 GUI 三维模型 | T1/T3/T5 | `build/seii-model-preview/seii-client-pass.txt`；`build/agent-logs/20261204-203130-runClient.log`；`build/seii-model-preview/screenshots/` |
| 选中框客户端专项（pattern=`gensokyou:seii_circle`） | 3 阶各抽一个外圈台，空/满共 6 场景全部通过，实际 highlight 事件均观察到完整台体框 | T1/T3/T5 | `build/model-ritual-selection-preview/pedestal-selection-report.json`；截图 `seii_circle*-{empty,full}.png` |
| 截图人工检查 | 已打开三阶总览/空满台/演出/恢复/后视与待决 GUI 拼图、T5 创造栏，以及三阶台体外框；未见缺图、双重核心或台体外框包含悬浮物品的问题 | T1/T3/T5 | `build/seii-model-evidence/client-contact-sheet.png`；两处截图目录 |

## 剩余风险与交付边界

- 已实现：三阶运行资源、独立 definition/规则、原业务/库存/迁移接线、共享核心/创造栏/GUI 缩略图、完整台体外框与指导书入口。
- 自动测试通过：源层级→实际 OBJ/轨道、真实台格、空中无碰撞、独立业务与存档/迁移/回滚。业务测试使用当前唯一正式的一阶核洗练配方，每次精确消耗 30000 灵力与四件催化剂。
- 实机验证：三阶模型、空满供盘、星轨/原业务演出、待决按钮、真实 GUI 迁移再展开、创造栏与迁移物品外观均通过；截图已实际打开检查。选中框专项逐阶抽一个外圈台，全部 36 个台体的数据和跨格框由生成检查/JUnit覆盖，全部台位存取由 GameTest 覆盖，不冒充逐台实机取景。
- 未纳入：模型核心生存合成成本、二/三阶增幅核的新洗练配方。未单独实测低特效档、远距全视角裁剪、Jade/其他渲染管线兼容或性能，不对这些范围作通过结论；JEI 在开发环境正常加载，但未单独遍历其全部界面。
