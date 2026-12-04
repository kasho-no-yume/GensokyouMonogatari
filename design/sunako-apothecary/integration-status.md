# 少名渡汤（sunako_circle）模型接入状态

更新时间/对应提交：2026-12-04（运行资产、代码、自动测试及三阶客户端验收完成；未提交）
目标范围：`gensokyou:sunako_circle`，model family `sunako_apothecary`，交付阶级 **T1 / T2 / T3**（复用已有业务）
开发模式：复用现有 `SunakoBehavior` / `SunakoBrewing`，按 `model-ritual-integration` 接入。

## 下一步（续接先读）

- 当前任务：本轮模型接入完成；继续修改时先按下方文件与证据复核受影响部分。
- 文件/符号：`export_runtime.py`、`BuiltinModelRituals`、`ModBlocks` / `ModBlockEntities`、`SunakoModelTest`、`SunakoModelGameTests`、`SunakoModelPreview`。
- 已完成：三阶 OBJ/图集/缩略图/布局、四角色登记、共享核心与迁移外观、JEI 炼药催化剂与指导书；JUnit 359 项通过，最终相关回归 184 项通过，Python 17 项通过，世界 GameTest 16/16 通过，客户端 `SUNAKO_CLIENT PASS layouts=3`。
- 证据入口：`evidence/runtime-summary.json`、`evidence/client-empty-full.png` / `client-partial-settled.png` / `client-rear-restored.png` / `client-gui.png`；31 张原始实机截图在 `evidence/client/`。上述拼图与创造栏原图均已实际打开检查。
- 本次未纳入：生存配方/升级、外部兼容/性能、专门的远距/顶部裁剪和低特效验证。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成脚本：`design/sunako-apothecary/build_sunako.py`
  - 源模型：`design/sunako-apothecary/sunako_apothecary_t1.bbmodel` / `t2.bbmodel` / `t3.bbmodel`
  - 共享图集：`design/sunako-apothecary/sunako_apothecary_atlas.png`（256×256 RGBA）
  - 预览与统计：`sunako_apothecary_t1..t3_preview.png`、`sunako_apothecary_slot_map.png`、`preview_all_tiers_lineup.png`、`stats.json`
  - 坐标系与朝向：16 模型单位 = 1 格，Y 向上，正面 `+Z`，仪式核心锚点 `(0, 0, 0)`。
- 导出器：`python design/sunako-apothecary/export_runtime.py [--check]`，只读取交付源；嵌套于静态无旋转父组的锅盖与添水 pivot 在内存中提升为运行骨骼，不重写源模型。
- 行为/业务 spec：依据 `docs/model-ritual-design-briefs.md` 目标行——台上每位放 1 瓶三途川水，产物原位替换；试剂在核心 GUI 额外槽，不占供盘；一次一批、灵力不足可部分产出；不新增真实酿造台/额外试剂盘依赖。
- 规则：独立 `RitualRules.Settings`，业务 `sunako_circle`，允许 T1/T2/T3，累计供位 4/4/8，无通用祭品要求，`toggleable=false`；一次性操作走 `BUTTON_ACTION_BASE + SunakoBehavior.ACTION_BREW`。
- 业务槽序：`RitualPedestals.positions(match)` 读取 layout 的 `slotOrder`；按设计 ID `[0..3]` / `[0..3]` / `[0..7]`。部分产出从逻辑序首个有效三途川水起，跳过其他物品；试剂为核心额外槽 index 0，真实 GUI menu index 1。
- 特殊接口：核心 GUI 额外试剂槽（非模型实体盘）；无真实宿主方块（百子药柜、药臼、添水、石缸均为纯视觉装饰）。
- 配方开发：本次为纯模型设计交付，未拟定配方或材料成本。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `gensokyou:sunako_apothecary` / v1 | 4 / `[0,1,2,3]` | `idle` (6.0s) | `sunako_apothecary_t1.bbmodel`、运行 layout |
| T2 | `gensokyou:sunako_apothecary_t2` / v1 | 4 / `[0,1,2,3]` | `idle` (8.0s) | `sunako_apothecary_t2.bbmodel`、运行 layout |
| T3 | `gensokyou:sunako_apothecary_t3` / v1 | 8 / `[0,1,2,3,4,5,6,7]` | `idle` (8.0s) | `sunako_apothecary_t3.bbmodel`、运行 layout |

## 空间分区与体积交接（供导出生成碰撞/净空/交互）

- **静态主体**：各阶玄石台基、汤青水池（T2/T3）、正面踏步/渡汤木桥与双侧短桥（T3）、中心药锅炉座与药锅本体、木构挑臂/亭柱/重檐屋顶、百子药柜/药臼/引泉石缸与竹槽、4/4/8 座实体药瓶供台。
- **动画装饰（仅视觉，不占实体碰撞）**：
  - T1：`lid_pivot`（锅盖微呼吸 ±0.4u/±1.6°）、`tag_0..2`（药签微摆）、`herb_bundle`（干草药束微摆）。
  - T2：`lid_pivot`、`ladle_pivot`（悬吊铜杓）、`lantern_l/r`（和纸灯笼）、`noren_0..1`（暖帘）、`tag_0`、`shishi_odoshi`（竹筒添水轻缓俯仰）。
  - T3：`lid_pivot`、`censer_pivot`（梁下香药吊架）、`lantern_fl/fr/bl/br`、`chime_0..2`（药签风铃）、`noren_0..1`、`shishi_odoshi`。
  - 全部 `slot_0..N` 均为零位移静止 locator，确保供瓶位置稳定；空满预览用 `preview_item_bottle_*` 仅作预览占位。
- **静态尺寸 / 最大动画包络 / 建议净空（X × Y × Z，格）**：
  - T1：静态 `5.50 × 4.11 × 5.97`；动画最大包络 `5.6 × 4.2 × 6.1`（注：挂件均在挑檐投影内，摆幅 < 0.25 格）；建议净空 `6 × 5 × 7`。
  - T2：静态 `8.75 × 6.19 × 9.34`；动画最大包络 `8.9 × 6.3 × 9.5`；建议净空 `10 × 7 × 10`。
  - T3：静态 `12.00 × 8.64 × 12.44`；动画最大包络 `12.2 × 8.7 × 12.6`；建议净空 `13 × 10 × 13`。
- **行走碰撞与动线**：
  - 正面 `+Z` 踏步（T1）与渡汤主木桥（T2/T3）需做简化可行走斜坡/平桥碰撞，直通 `(0, 0, 0)` 中央药锅核心；T3 左右短木桥与双翼廊台需可平滑通行。
  - 屋檐、横梁、灯笼、暖帘、药签、添水竹筒、高空吊架等不生成阻碍行走的实体碰撞。
- **实际点击区域**：
  - 核心点击区：中央 `(0, 0, 0)` 药锅主体，正面直达无遮挡，用于打开核心 GUI（含额外试剂槽）。
  - 供位点击区：各阶 `slot_0..N` 对应实体瓶台及其上方药瓶高度，全部位于地面/桥面/廊道伸手可达范围内。

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；槽序/locator/四类体积与动画包围盒已导出。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包与迁移物品外观及创造栏；本次未开发配方/升级。
- [x] 仅 idle，无额外 clip 绑定；保留批次产出光柱，模型自带池面不叠加旧阵水格；JEI/指导书/中英翻译入口。
- [x] 目标相关 JUnit/GameTest 通过，覆盖 T1/T2/T3 与真实业务（三途川水原位替换、额外试剂槽、部分产出及满产药水品质/时效）。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 验证证据

| 检查/命令 | 结果/退出码 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/sunako-apothecary/build_sunako.py` | 通过（exit 0）；三阶 `_mesh_winding.outward_mesh` 均 `reversed=0, repaired_caps=0, errors=0` | T1 / T2 / T3 | `design/sunako-apothecary/stats.json`、`sunako_apothecary_t1..t3_preview.png`、`sunako_apothecary_slot_map.png`、`preview_all_tiers_lineup.png` |
| `python design/sunako-apothecary/export_runtime.py --check` | exit 0；794/1328/2044 面，绕序修复 0；代理 66/130/296，净空 151/573/1394 | T1/T2/T3 | 运行 layout / models；`evidence/inventory-thumbnails.png` |
| `python -m unittest tools.test_mesh_winding tools.test_model_ritual_thumbnails -v` | exit 0；17 项，0 失败；含本模型各阶真实骨骼与背包 OBJ 的面序/UV | 全阶 | 本次命令输出 |
| `python tools/model_ritual_thumbnails.py --check`、`python tools/model_ritual_items.py --check` | exit 0；68 个 layout，GUI 共136面，保留非 GUI OBJ；68 个物品变体 | 全阶 | 生成资源 |
| `python tools/check_model_ritual_baseline.py --check` | exit 0；171 个冻结文件未变 | 原已发布内容 | 本次命令输出 |
| `python design/kukunochi-grove/export_runtime.py --check` | exit 0；共享导出器新增非零起始阶不改变原 T0 路径 | 木祭 T0/T1/T2 | 本次命令输出 |
| `python tools/lang_audit.py --quiet` | exit 0 | 中英语言 | 本次命令输出 |
| `.\tools\gradle_task.ps1 test --tests '*ritual.model.*' --tests '*Sunako*'` | exit 0；359 项，0 失败/错误/跳过 | 全模型 + 少名业务 | `build/agent-logs/20261204-135826-test.log`、`build/test-results/test/` |
| `.\tools\gradle_task.ps1 runGameTestServer -PsunakoModelTestsOnly -PgameTestDirectory=build/sunako-model-gametest-focused` | exit 0；16 required 全通过，0 失败/跳过。无旧模板；逐阶真实 GUI 业务/部分产出/满产、额外槽、重载/库存守恒、迁移/回滚/旧 handler、正面及双翼桥通行；创造栏身份顺序 | T1/T2/T3 | `build/agent-logs/20261204-140556-runGameTestServer.log`；`evidence/runtime-summary.json` |
| `.\tools\gradle_task.ps1 test --tests '*Sunako*' --tests '*ModelRitualCompatibilityTest*'` | exit 0；184 项，0 失败/错误/跳过；竹槽重导与客户端池面接线修改后复跑通过 | 全模型兼容 + 少名 | `build/agent-logs/20261204-140743-test.log` |
| `.\tools\gradle_task.ps1 runClient -PsunakoModelPreview` | exit 0；`SUNAKO_CLIENT PASS layouts=3`；各阶 GUI 真按钮发包后部分产出2瓶、满产4/4/8瓶及准确扣费；额外试剂槽/物品同步，GUI 迁移→凭证放置→确认→空台恢复；全阶 GUI 两面/非 GUI 三维与凭证外观身份检查 | T1/T2/T3 | `build/agent-logs/20261204-140743-runClient.log`；`build/sunako-model-preview/sunako-client-pass.txt`；`evidence/client/` 与拼图 |

## 剩余风险与交付边界

- 已实现：设计交付完整保留；三阶模型使用 `model_ritual_core` + layout 组件，可预览/展开并复用已有业务，不新增旧阵依赖。
- 生存配方/升级未纳入本次范围，没有推测材料成本。Jade/第三方管线与专项性能未测。
- 本机客户端出现 OpenAL 设备无法打开的音频环境报错，模型烘焙、GUI、业务及迁移断言均通过；音频未验收。旧资源 `sounds/bgm/NOTICE.txt` 路径警告与本次资产无关。
