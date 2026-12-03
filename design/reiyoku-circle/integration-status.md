# 灵浴 模型接入状态

更新时间/对应提交：2026-12-03（续接代码接入与验收；本次尚未提交）
目标范围：`gensokyou:reiyoku_circle`，model family `reiyoku_circle`，T1 / T2 / T3 / T4 / T5（无 T0）；复用已有灵浴业务
开发模式：已有业务接入；复用 `ReiyokuBehavior`、共享核心、原菜单和迁移事务。

## 下一步（续接先读）

- 当前任务：本次代码接入与验收收尾完成；后续按需求补第三方兼容、特殊视角/低特效或性能验收。
- 入口：`ReiyokuModelGameTests`（由 `ModelRitualIndependentGameTests` 单次登记）；`ReiyokuModelPreview`。
- 命令：`.\tools\gradle_task.ps1 runGameTestServer -PreiyokuModelTestsOnly -PgameTestDirectory=build/reiyoku-model-gametest-focused`；`.\tools\gradle_task.ps1 runClient -PreiyokuModelPreview`。
- 边界：本次不新增灵浴配方；外部兼容与性能无实测结论。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/reiyoku-circle/DESIGN.md`、`reiyoku_circle_tier_{1..5}.bbmodel`、`reiyoku_circle_atlas.png`、`bath_zone_map.png`、`stats.json`、`build_reiyoku_models.py`
- 导出器：`design/reiyoku-circle/export_runtime.py`；`--check` 比较文本时兼容 Git 的 LF/CRLF 检出，二进制仍逐字节比较。
- 碰撞/点击/净空：分别导出；`visual_water`、动画与高处装饰保留视觉及净空，不生成阻路代理；浴区上方不铺代理，中央点击盒与薄池底碰撞分开。
- 水体：纯模型视觉水，无真实水方块；运行图集只为水色块提供 alpha，`ModelRitualRenderer` 将 `visual_water` 提交到半透明层。保留源图集与布局指纹。
- 业务：`ritual/behavior/ReiyokuBehavior.java`；默认距核心水平半径 3 格、脚底方块 Y 在核心 Y 到 Y+2；合格玩家阶级 ≤ 仪式阶级，合格未满灵玩家均分速率。
- 定义：`BuiltinModelRituals.reiyokuCircle()`；独立空祭品规则、T1–T5、0 供位、可启停；四角色与原 BE 已登记。
- 迁移契约：普通缓存保留、槽核原地退还；展开为停止态，运行进位余数重置。保存/重载同一实例则保留余数。
- 配方开发：模型设计阶段不拟定配方、材料成本或进度门槛（待独立玩法/代码任务确认）

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `gensokyou:reiyoku_circle` / 1 | `0 / []` | `idle` / 6s | 源模型 + 运行 layout |
| T2 | `gensokyou:reiyoku_circle_t2` / 1 | `0 / []` | `idle` / 6s | 源模型 + 运行 layout |
| T3 | `gensokyou:reiyoku_circle_t3` / 1 | `0 / []` | `idle` / 6s | 源模型 + 运行 layout |
| T4 | `gensokyou:reiyoku_circle_t4` / 1 | `0 / []` | `idle` / 8s | 源模型 + 运行 layout |
| T5 | `gensokyou:reiyoku_circle_t5` / 1 | `0 / []` | `idle` / 8s | 源模型 + 运行 layout |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；四类体积独立；网格绕序/UV/背包网格纳入回归。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记（T1–T5 无 T0、0 供位）。
- [x] 共享核心 layout 组件与五阶背包外观选择器；创造栏枚举测试已实现。
- [x] 保留原注灵特效与本地 `idle`；补齐中英五阶核心名和英文 GUI 行，修正中文浴者 tooltip 的速率/名单占位符与阶级说明；指导书新增模型操作页。JEI 通用组件子类型入口已核对，专门的子类型交互未测。
- [x] 目标相关 JUnit/GameTest 通过，覆盖 T1–T5 与世界内玩家注灵业务（客户端实际进池单列）。
- [x] 无旧模板时业务/迁移可用；重载归属、缓存/电池分账、冲突与回滚通过；零供位 handler 始终无可写供位。
- [x] 逐阶客户端外观、真实按键进入内池并站稳注灵、核心菜单交互、收回再放；30 张截图及汇总图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- 续接时已有运行导出、五阶资产、definition/BE/renderer 和初版 JUnit/GameTest；本记录此前未随代码更新。
- 补齐 Gradle 专项筛选开关；测试由独立命名空间唯一生成，避免重复登记。
- 世界测试覆盖：真实核心物品→预览→展开、均分/满灵/越阶/范围/启停/槽核供能，五阶重载与 GUI 迁移对账，保护方块、二次确认、展开失败回滚，以及创造栏组件身份和顺序。
- 模拟玩家使用项目已有的 `NetworkRegistry.configureMockConnection` 初始化连接，并在测试后清理。
- 修正初版 JUnit 把 layout ID 当 anchor ID 的调用；配置相关浴区断言移到已加载配置的世界测试。
- 修正共享核心资产遗漏的灵浴五阶外观；本次未改变任何配方、模型源、运行布局或指纹。
- 客户端首轮截图发现英文 GUI 缺键、五阶核心中英名称缺键，已补全；新增 JUnit 两语言占位符/核心名守卫，并让客户端验收遇到未翻译键时失败。
- 隔离客户端入口核验五阶物品烘焙、实际按键走入浴区与站立、原 GUI 注灵/启停和迁移重放；输出逐阶段截图及成功标记，Gradle 验证标记以防假成功。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/reiyoku-circle/build_reiyoku_models.py` | 通过（退出码 0；5 阶均 0 供位、1 `idle` 动画） | T1–T5 | `design/reiyoku-circle/preview_all_tiers_lineup.png`、`design/reiyoku-circle/bath_zone_map.png`、`design/reiyoku-circle/preview_tier_{1..5}.png` |
| `python design/reiyoku-circle/export_runtime.py --check` | 通过 / 0 | T1–T5 | 0 供位、`idle`；代理数 62/195/339/526/869 |
| `python -m unittest tools.test_mesh_winding -v` | 通过 / 0；10 tests | 含灵浴 T1–T5 | 实际全部骨骼与 inventory OBJ 的有向顶点/UV |
| `python tools/model_ritual_items.py --check` | 通过 / 0；56 变体，30 既有配方 | T1–T5 | 仅外观选择器发生变化，无配方差异 |
| 定向 JUnit（`--tests '*Reiyoku*' --tests '*ritual.model.*'`） | 通过 / 0；301 tests，0 failure/error/skipped | T1–T5 | `build/agent-logs/20261203-195413-test.log`；`build/test-results/test/` |
| `runGameTestServer -PreiyokuModelTestsOnly -PgameTestDirectory=build/reiyoku-model-gametest-focused` | 通过 / 0；16/16 required，0 失败/跳过 | T1–T5 | `build/agent-logs/20261203-194535-runGameTestServer.log`；含五阶 charging/migration/protection 与 creative |
| `verifyNoTestContent` | 通过 / 0；jar 不含 testkit/测试资源 | 开发验收入口 | 与最终 JUnit 同次 wrapper 日志 |
| `runClient -PreiyokuModelPreview`（与最终 JUnit/打包检查同次调用） | 通过 / 0；`REIYOKU_CLIENT PASS layouts=5` | T1–T5 | `build/agent-logs/20261203-195413-test.log`；`build/reiyoku-model-preview/reiyoku-client-pass.txt` |
| 客户端截图人工复核 | 通过；30 张 1280×900；默认英文，核心名/GUI 不再显示原始键 | T1–T5 | `build/reiyoku-model-preview/screenshots/reiyoku-t{1..5}-{preview,idle-front,bath-entry,charging-gui,idle-rear,restored}.png`；`build/reiyoku-model-preview/reiyoku-acceptance-contact.png` |
| `python tools/lang_audit.py` | 通过 / 0 | 文案与指导书入口 | en/zh aligned，Java literal/data-derived 无缺键 |
| `python tools/check_model_ritual_baseline.py --check` | 未通过 / 1：旧镇魂/炎祭的 14 个设计预览/排布文件在当前检出缺失；其余在场文件未报告差异 | 旧冻结资产 | 未重写基线或补造旧预览；JUnit 冻结布局断言通过 |

## 剩余风险与交付边界

- 自动测试：定向 JUnit 301 项、专项 GameTest 16 项、导出/绕序/外观选择器/语言审计及打包隔离通过。
- 实机：五阶物品模型/名称，整座预览、正背面 `idle`、真实按键入池、站立与纯视觉水、原 GUI 启停与槽核注灵、菜单迁移/再展开均通过。截图复核未见缺失贴图或这些视角的整面剔除异常。
- 旧基线脚本被本检出缺少的设计预览文件阻断；不等同于运行布局发生变化。
- 未测边界：Jade/第三方管线兼容、JEI 专门子类型交互、固定负载性能、跨维度迁移、远距/特殊仰视裁剪、低特效及中文客户端录屏；本次不以通用注册或其他仪式结果代签。生存配方仍未开放。
