# 思兼神封 (shiken_circle) 模型接入状态

更新时间/对应提交：2026-12-04（本次接入及验证已完成；未提交）
目标范围：业务 ID / model family `gensokyou:shiken_circle`，阶级 T1 / T2 / T3（4 / 4 / 4 供位）；复用已有附魔业务，不含生存配方开发
开发模式：已有业务接入，共享核心与原核心/祭品台库存、菜单、迁移事务

## 下一步（续接先读）

- 当前任务：本次接入无剩余代码待办。若后续增加生存配方，另行明确玩法成本与升级链。
- 文件/符号：`export_runtime.py::ShikenExporter`、`BuiltinModelRituals`、`ShikenModelTest`、`ShikenModelGameTests`、`ShikenModelPreview`。
- 完成判据：三阶导出 `--check`、无旧模板双模式附魔/迁移与客户端空满台/原菜单按钮/收回再放验收通过。
- 已核定槽序：`[0,1,2,3]`。`RitualPedestals.positions` 对模型遵循 layout；`OmoikaneMerge.foldLevels` 自行按同词条等级升序排序，不能将“等级升序”误作供位坐标排序。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/shiken-circle/build_shiken.py` 生成 `shiken_circle_t1.bbmodel`（议事书案）、`shiken_circle_t2.bbmodel`（藏卷封殿）、`shiken_circle_t3.bbmodel`（智神封印殿）、共享 256×256 图集 `shiken_circle_atlas.png`、五视图预览 `shiken_circle_t{1,2,3}_preview.png`、供位定位图 `shiken_circle_slot_map.png`、并排图 `preview_all_tiers_lineup.png`、`stats.json`。坐标系：16 模型单位/格，原点 `(0,0,0)` 在核心底面，Y 向上，+Z 为正面。
- 导出器与核验：`export_runtime.py` 复用 `_sacrifice_model_export.Exporter`，分离静态碰撞与动态装饰，按坡道方向生成可行走阶梯采样；保留原源模型/图集。运行与背包网格三阶均 `winding-flips=0, cap-repairs=0`。
- 行为：`OmoikaneBehavior` / `OmoikaneForging` / `OmoikaneScaling`；核心额外槽放装备/普通书，4 供案放附魔书/青金石块。装备模式按词条等级折叠，T1 只消耗有效书、T2/T3 保留书，T3 置有效词条 max+1；书模式消耗青金石块，产物在核心槽原位替换；两模式均整批足额预检。
- 独立规则：`BuiltinModelRituals.definition("shiken_circle", "shiken_circle", 1, false, 4, 4, 4)`，允许 T1/T2/T3，空通用祭品要求，非启停型。
- 特殊接口：核心额外槽位于中央封案案心（T1 Y=17.7、T2 Y=27.3、T3 Y=35.4，正上方与正面均保留操作净空）；T3 悬置「智神方印」底面位于 Y=77.8（距案面约 2.65 格），不遮挡核心操作。
- 配方开发：未纳入本次模型设计任务。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `gensokyou:shiken_circle` / v1 | 4 / `[0,1,2,3]` | `idle`（8.0s 无缝循环） | `shiken_circle_t1.bbmodel`、`OmoikaneMerge` |
| T2 | `gensokyou:shiken_circle_t2` / v1 | 4 / `[0,1,2,3]` | `idle`（8.0s 无缝循环） | `shiken_circle_t2.bbmodel`、`OmoikaneMerge` |
| T3 | `gensokyou:shiken_circle_t3` / v1 | 4 / `[0,1,2,3]` | `idle`（8.0s 无缝循环） | `shiken_circle_t3.bbmodel`、`OmoikaneMerge` |

## 体积与交互边界交接

- **静态主体 / 动画装饰分离**：静态主体全部位于 `static_body` 与四个供盘实体中；动态装饰（宣纸封条、靛青符幡、悬浮札记、T2 悬印挂牌、T3 智神方印与四角印翼）均为独立组，不生成默认实体占位。无书轮、无自转环。
- **最大动画包络与净空**：
  - T1：静态 `6.25×3.24×6.56` 格，最大动画包络约 `6.7×3.9×7.0` 格，建议净空 `7×4×7` 格。
  - T2：静态 `10.38×6.35×10.06` 格，最大动画包络约 `10.8×7.0×10.5` 格，建议净空 `11×7×11` 格。
  - T3：静态 `14.0×9.5×14.0` 格，最大动画包络约 `14.4×10.1×14.4` 格，建议净空 `15×11×15` 格（方印呼吸 ±2.2 单位、印翼外扩 ≤2.8 单位，均在净空内）。
- **行走碰撞与动线**：八角阶台与石阶坡道（T1 正面 +Z；T2 三向 +Z/±X；T3 四向 ±Z/±X）建议做简化阶梯/台面碰撞，四周及台间动线畅通。
- **实际点击区域**：中央核心封案与四座独立供盘（`slot_0..slot_3`，每盘上方保留完整供物净空；`preview_item_*` 仅作预览假供物，运行导出剔除）。每座供盘由 `desk_<id>_*` 的底座、案身与托盘组成独立台体，开发导出选中框时按每供位一个覆盖底座/台身/托盘的完整长方体导出（不切分跨格、不混入供物浮动空间及 T3 小亭顶盖）。

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒；每供案一个独立完整选中框，排除 T3 亭柱/顶盖。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包三维模型/GUI 缩略图和迁移包显示选择器；创造栏三阶身份/分组/组件序列化实测通过；配方/升级未纳入。
- [x] 仅 idle，无需额外动画绑定；指导书模型入口与中英名称/说明已补，JEI 复用共享组件处理。
- [x] 目标相关 JUnit/GameTest 通过，确实覆盖 T1/T2/T3 与装备/普通书两种真实业务。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台/核心菜单两模式业务/收回再放，截图已打开检查。
- 外部兼容/性能：本次未测，不作结论。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/shiken-circle/build_shiken.py` | 通过 / 退出码 0；全阶 `residual_reversed=0, repaired_caps=0` | T1, T2, T3 | `design/shiken-circle/stats.json`、`shiken_circle_t{1,2,3}_preview.png`、`shiken_circle_slot_map.png`、`preview_all_tiers_lineup.png` |
| `python design/shiken-circle/export_runtime.py --check` | 通过 / 0；面数 566/962/1594，代理格 71/183/437 | T1, T2, T3 | 运行 layout、OBJ 与动画资源 |
| `python tools/model_ritual_items.py --check` | 通过 / 0；71 外观变体，原 30 配方不变 | 全库含目标三阶 | 核心/迁移包物品模型选择器 |
| `python tools/model_ritual_selection.py --check` | 通过 / 0；59 布局、652 个完整台框 | 全库含目标三阶 | `assets/gensokyou/model_ritual_selection/shiken_circle*.json` |
| `python -m unittest tools.test_model_ritual_thumbnails` | 通过 / 0；6 项 | 全库含目标三阶 | GUI 两面/透明覆盖率/三维 base 回归 |
| `python tools/lang_audit.py` | 通过 / 0；补齐原附魔 GUI 的 20 个英文键，参数占位符逐一对齐 | 中英语言 | 1509 个英文键、1763 个中文键对齐 |
| `python tools/model_ritual_thumbnails.py --check` | 通过 / 0；71 布局，142 个 GUI 面 | 全库含目标三阶 | `build/shiken-evidence/thumbnails.png` 拼图已打开核对 |
| `python -m unittest tools.test_mesh_winding` | 通过 / 0；11 项，已加入目标三阶源/骨骼/背包 OBJ 与 UV 核对 | 全库含目标三阶 | 测试耗时 60.505s |
| `python tools/check_model_ritual_baseline.py --check` | 通过 / 0；171 个冻结文件不变 | 原冻结布局/网格/图集 | 未刷新旧基线 |
| wrapper `test --tests 'com.bitsson.gensokyou.ritual.model.*' --tests 'com.bitsson.gensokyou.ritual.enchant.OmoikaneMergeKernelTest'` | 通过 / 0；346 项，失败/错误/跳过 0 | 全部模型及附魔内核 | `build/agent-logs/20261204-153927-test.log` |
| wrapper `test --tests 'com.bitsson.gensokyou.client.renderer.ModelRitualSelectionTest' runGameTestServer -PshikenModelTestsOnly -PgameTestDirectory=build/shiken-model-gametest-focused` | 通过 / 0；JUnit 5 项、GameTest required 16 项全部通过，无跳过 | T1/T2/T3（每阶业务/迁移/保护/前坡步行/框架）及创造栏 | `build/agent-logs/20261204-154340-test.log`、`build/shiken-model-gametest-focused/logs/latest.log` |
| wrapper `runClient -PshikenModelPreview`（首轮） | 通过 / 0；三阶真实按钮包、两模式精确结算、GUI 迁移再放、所有非 GUI 场景三维模型/迁移凭证外观 | T1/T2/T3 | `build/agent-logs/20261204-154441-runClient.log`；首轮截图发现英文缺键，已修补并重跑 |
| wrapper `runClient -PshikenModelPreview`（补齐英文后的复查） | 通过 / 0；三阶双模式、原 GUI 迁移再展开、核心及凭证模型检查全部通过；按钮翻译缺失会明确失败 | T1/T2/T3 | `build/agent-logs/20261204-155051-runClient.log`、`build/shiken-model-preview/shiken-client-pass.txt`（`SHIKEN_CLIENT PASS layouts=3`）、`screenshots/shiken-t*.png`（31 张） |
| wrapper `runClient -PmodelRitualSelectionPreview '-PmodelRitualSelectionPattern=gensokyou:shiken_circle'` | 通过 / 0；3 布局 × 空/满台，每布局抽 authored slot 2；取消原网格框并捕获完整台体框的实际事件 | T1/T2/T3 | `build/agent-logs/20261204-154930-runClient.log`、`build/model-ritual-selection-preview/pedestal-selection-report.json`、`build/shiken-evidence/selection-review.png`（已打开） |

真实业务对账：各阶装备模式均计 2 个有效词条，费用依次 100000 / 600000 / 4000000；无序等级 `[3,1,1]` 加装备原等级 2 在 T1/T2 得 4，T3 得 6，并保留冲突词条及未参与的原有附魔。普通书模式使用两座青金石供案，得到两个不同词条并逐案消耗一块；两模式均覆盖总价少 1 灵力时完全不改变物品和缓存。

首轮 GameTest 的普通书夹具误设每台 2 件，原台按单件不变量退回溢出后导致断言失败；改为每台 1 件后 16/16 通过，生产附魔逻辑未改动。

三阶世界预览/空满台/复原/背面拼图与 GUI 两模式拼图已实际打开检查：`build/shiken-evidence/world-review.png`、`gui-review.png`。台框专项每阶抽一台，全部 authored 供案与混合代理覆盖由 `ModelRitualSelectionTest` 和导出全量校验承担；不把抽查写成全部台位逐一实机验证。美术源三阶 `.bbmodel`、源图集与 `build_shiken.py` 均与 HEAD 字节相同，运行图集是源图集原样复制。

英文复查截图确认无原附魔语言键外露；最后将英文长提示按 `RitualCoreScreen.renderInfoTips` 的显式换行契约分行，静态核对参数占位符和提示行长度（不超过 42 字符）。该提示断行在客户端复查之后，仅属语言资源排版调整。

渲染范围沿用 `RitualCoreRenderer.getRenderBoundingBox`：模型动画 bounds 与原 `KIND_SACRIFICE` 业务特效范围合并，无需改公共渲染器或扩大已发布布局指纹。

## 剩余风险与交付边界

- 已实现：三阶运行导出、四角色登记、独立规则、共享核心及迁移包外观、完整供案选中框、指导书与中英语言入口、目标测试及隔离客户端脚本；台框通用验收增加可选业务 ID 筛选，默认仍全量。
- 自动测试：351 项 JUnit（346 + 5）、16 项无旧模板 GameTest、离线资产/绕序检查通过；三阶业务与台框客户端已通过，英文 GUI 修补后复查通过。
- 外部兼容/性能：未测，未作结论；未新增生存配方。
