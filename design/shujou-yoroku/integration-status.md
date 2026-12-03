# 众生余录 模型接入状态

更新时间/对应提交：2026-12-03（运行接入完成，逐层验证记录如下）
目标范围：业务 `gensokyou:shujou_yoroku_circle`、model family `gensokyou:shujou_yoroku`、T0/T1/T2；复用 `ShujouYorokuBehavior`
开发模式：已有业务接入；按用户要求删除 T2 中层紫晶刻录环与上层古铜星冠环；配方开发不在本次范围

## 下一步（续接先读）

- 当前任务：本次模型接入与 T2 删环已完成；后续仅在明确需要时安排配方或专项兼容/性能工作。
- 文件/符号：`export_runtime.py::ShujouExporter`、`BuiltinModelRituals`、`ShujouModelTest`、`ShujouModelGameTests`、`ShujouModelPreview`。
- 复验入口：`python design/shujou-yoroku/export_runtime.py --check`；Gradle wrapper 的 `test`、`runGameTestServer -PshujouModelTestsOnly`、`runClient -PshujouModelPreview`。
- 已核定：业务按逻辑槽序扫描并按物种去重；保持美术编号升序。光柱复用色索引 5 / 高 48 格；无额外业务槽，产物沿原世界掉落入口输出。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/shujou-yoroku/design-spec.md`、`shujou_yoroku_tier_{0,1,2}.bbmodel`、`shujou_yoroku_all_tiers_lineup.bbmodel`、`shujou_yoroku_atlas.png`（256×256）、`slot_map.png`、`stats.json`（由 `build_shujou_yoroku.py` 可复现生成，五视图/1:1 队列/定位图已逐张打开核检）
- 导出器与核验：`export_runtime.py` 复用共享 `Exporter`；根动画/locator 展平、预览典籍剔除、真实书台命中映射、坡道/台基实心碰撞与光柱渲染 bounds；包含 `--check`，绕序修正仅用于渲染副本。
- 行为：`ritual/behavior/ShujouYorokuBehavior.java`；满态典籍按物种去重，整周期足额支付，典籍不消耗，T1+ 沿用抢夺上下文、T2 沿用产物倍率。
- 独立规则：业务 ID 如上，允许阶级 `[0, 1, 2]`，`toggleable=true`、空祭品要求；单件供位 `4 / 8 / 12`，不依赖旧 pattern 解析。
- 特殊接口：无真实世界方块宿主；核心正上方保留露天紫色产出光柱与落物空间；`preview_item_tome_*` 导出时须剔除，仅保留 `slot_0..slot_{N-1}` mesh-free locator 与 idle 轨道
- 配方开发：不在模型设计范围；待玩法成本另行确认

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:shujou_yoroku` / 1 | 4 / `[0..3]` | `idle` (6.0s) | `shujou_yoroku_tier_0.bbmodel`（净空 `5×6×4`；45 代理 / 78 净空格） |
| T1 | `gensokyou:shujou_yoroku_t1` / 1 | 8 / `[0..7]` | `idle` (8.0s) | `shujou_yoroku_tier_1.bbmodel`（净空 `9×8×6`；108 代理 / 333 净空格） |
| T2 | `gensokyou:shujou_yoroku_t2` / 1 | 12 / `[0..11]` | `idle` (10.0s) | `shujou_yoroku_tier_2.bbmodel`（删环后净空 `12×12×9`；241 代理 / 1061 净空格） |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒导出，剔除 `preview_item_tome_*`，保留坡道/平台碰撞。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、三阶背包外观与通用创造栏枚举；未新增生存配方。
- [x] 紫色产出光柱与落物沿原行为/renderer 绑定；JEI 已有通用 layout 子类型、指导书模型操作页与中英文名称。
- [x] 目标相关 JUnit/GameTest 通过，确实覆盖 T0/T1/T2 与满态典籍去重产出业务。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台（真实众生典籍展示）/核心菜单业务/收回再放，27 张截图已通过三张逐阶联系表打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `build_shujou_yoroku.py`：删除 T2 两个环及其轨道，新增 `--reuse-atlas`；更新 T2 源、队列、预览、统计。T0/T1 源和图集哈希保持。
- `export_runtime.py`、`src/main/resources/data/gensokyou/model_rituals/shujou_yoroku*.json` 及对应 assets：三阶运行资源。
- `BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`：内容与共享库存/代理接线；`tools/model_ritual_items.py` 添加三阶外观选择。
- `ShujouModelTest`、`ShujouModelGameTests`、`ShujouModelPreview` 与 `build.gradle`：三阶契约、无旧模板真实业务/库存/迁移、隔离客户端入口。
- 指导书生成器与目标条目、lang、设计速查表：模型核心操作入口与接入状态。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `build_shujou_yoroku.py --reuse-atlas` | 通过 / 0；T2 五视图与三阶队列已打开核检，T2 3102→2766 面 | T0/T1/T2 | `preview_tier_2.png`、`preview_all_tiers_lineup.png` |
| `export_runtime.py --check` | 通过 / 0；4/8/12 槽、6/8/10s idle、48 格 render bounds | T0/T1/T2 | 导出摘要 |
| `python -m unittest tools.test_mesh_winding -v` | 10 通过 / 0；实际骨骼与背包 OBJ/UV 纳入检查 | T0/T1/T2 | `tools/test_mesh_winding.py::MODELS` |
| `model_ritual_items.py --check` / `lang_audit.py` | 通过 / 0；62 个外观变体，配方仍为 30 条 | T0/T1/T2 | 控制台 |
| `check_model_ritual_baseline.py --check` | 通过 / 0；168 冻结文件未变，14 可选历史预览缺失 | 已冻结旧内容 | 控制台 |
| wrapper `test --tests com.bitsson.gensokyou.ritual.model.*`（隔离报告） | 301 通过，0 失败/错误/跳过；含目标三阶 3 项 | T0/T1/T2 | `build/shujou-evidence/junit/`；`build/agent-logs/20261203-231937-test.log` |
| wrapper `runGameTestServer -PshujouModelTestsOnly -PgameTestDirectory=build/shujou-model-gametest-final` | 10/10 required 通过，0 失败 / 0 跳过，退出 0；旧模板为空 | T0/T1/T2 | `build/agent-logs/20261203-232515-runGameTestServer.log` |
| wrapper `runClient -PshujouModelPreview` | 通过 / 0；`SHUJOU_CLIENT PASS layouts=3`；三阶独立背包模型/名称、创造栏领取、预览/展开、入口行走、满台真实典籍、原 GUI 产出、光柱、GUI 收回再放均通过 | T0/T1/T2 | `build/agent-logs/20261203-232708-runClient.log`；`build/shujou-model-preview/shujou-client-pass.txt` |
| 客户端截图目检 | 27 张截图尺寸与文件核验通过；三阶 9 宫格联系表及 T0 GUI/光柱、T2 满台原图已打开检查 | T0/T1/T2 | `build/shujou-model-preview/screenshots/shujou-t{0,1,2}-*.png`；`build/shujou-evidence/client-t{0,1,2}-contact.png` |

## 剩余风险与交付边界

- 已实现：三阶源模型与运行接入、T2 两环移除、共享核心外观/创造栏、原业务和迁移入口、翻译与指导书。
- 自动测试通过：导出、物品外观、lang、冻结基线、绕序回归、301 项模型 JUnit、10/10 required GameTest。
- 首轮 GameTest 的供能断言误用了其他仪式的“槽核→缓存”模式；已改为验证本业务停机不扣费、结算直接扣槽核、缓存不凭空增加。正式复验如上；未改 `ShujouYorokuBehavior`。
- 实机验证：三阶原菜单、真实典籍与掉落、光柱、入口、迁移回放通过；T0/T1/T2 实际首轮牛肉+鸡肉合计分别 3/6/32 件（战利品表有随机性，不作为固定产量）。T2 高空仅保留翻页书轮，不再含被要求删除的两道独立环。
- 最终英文核心名称与原业务的 `Miscellany of All Beings` 对齐，随后 `lang_audit.py` 复验通过；业务实现未改。
- 未测范围：Jade/第三方自动化联动、性能压力；生存配方与升级成本未纳入本次任务。共用 item handler 的世界测试与客户端原菜单验证分别记录，不代签第三方兼容。
