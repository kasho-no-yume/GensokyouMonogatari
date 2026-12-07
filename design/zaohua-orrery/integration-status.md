# 源初造化之仪 模型接入状态

更新时间：2026-12-07；本轮恢复配方按实际供位容量开放的规则，仪式相关 JUnit 814/814、造化世界测试 34/34 通过。T0–T5 模型接入、地下净空、无旧模板与客户端验收的既有证据见下方各轮记录。
目标范围：`gensokyou:zaohua_circle`，模型 family `zaohua_orrery`，T0–T5；复用既有业务。
开发模式：已有业务接入（`ZaohuaCraftingBehavior` / `ZaohuaCraftingService` 已实现，开发侧走 `model-ritual-integration`）。

## 下一步（续接先读）

- 当前任务：代码接线与本轮自动回归收尾已完成，无已知接入代码阻塞；后续如需第三方管线、批量性能或更多相机角度，再按对应范围续测。
- 文件/符号：`ritual/model/ZaohuaLayoutCompatibility.java`、`ritual/model/ModelRitualLayoutLoader.java`、`testkit/scenario/ZaohuaModelGameTests.java`、`testkit/ZaohuaModelPreview.java`、`ritual/behavior/ZaohuaCraftingBehavior.java`、`entity/ZaohuaFlightItem.java`。
- 完成判据：`export_runtime.py --check` 通过、`ZaohuaCraftingBehavior` 与红石上升沿/飞行汇聚/防吞件在 T0–T5 模型仪式上通过 JUnit/GameTest 与客户端截图核验。
- 阻塞/未知：无接入阻塞。第三方管线/Jade、T5 批量性能及远距/低特效/全视角裁剪未专项实测。旧资产全量基线检查器包含其他已接入内容及共享生成器差异，未刷新冻结基线。

## 2026-12-07：配方按实际供位容量开放

- 业务规则：任意阶级都在造化全部 activation 配方中执行完整原料匹配；每台一件，实际供位为 8 / 16 / 24 / 32 / 40 / 48。升阶提升供位与受灵速率。
- 数据与兼容：61 条自带配方移除 `minTier`；服务端和客户端加载旧数据包时将遗留字段归一为 0。原料、件数、产物和灵力费用逐条与修改前数据比对一致。
- 展示与工具：JEI 造化卡仅保留原料、产物和灵力费用，顶部留白；指导书和书本预览显示需求祭品台数，造化配方页常驻可见。材料获取审计按实际供位选择最低可容纳结构，规范入口为 `openspec/specs/zaohua-crafting/spec.md`。
- JUnit：`test --tests 'com.bitsson.gensokyou.ritual.*'` 通过，75 个测试类、814 项，0 失败/错误/跳过；日志 `build/agent-logs/20261207-205236-test.log`。
- 世界测试：`runGameTestServer -PzaohuaModelTestsOnly -PgameTestDirectory=build/zaohua-capacity-crafting` 34/34 required 通过，含新增六阶容量合成和一项容量不足守恒测试；日志 `build/agent-logs/20261207-205601-runGameTestServer.log`。
- 离线检查：材料来源回归 6/6、材料来源审计、武器/核心配方审计和语言键审计通过。模型资产沿用既有交付，本轮测试覆盖实际业务合成与扣费。

## 2026-12-01：T5 地下净空修复

- 原因：`t5_eternal_cherry_trunk_arch` 最低点为模型 Y=-0.4744（约 -0.02965 格），共享导出器按整段树干包围盒向下取整，在相对核心 `X=4..8, Y=-1, Z=3..7` 生成 25 格错误空气目标。T4 同树最低点 Y=+0.3167，无地下净空；T0–T3 也无此问题。
- 修正：`ZaohuaLayoutCompatibility.correctClearance` 只匹配已发布 T5 v1 的精确 layout ID、版本与完整原始指纹，在解码后移除上述 25 格；`ModelRitualLayoutLoader` 仍由未修改的原始 JSON 计算指纹。原始资源、模型、布局版本、真实代理、槽序与其他净空不变，旧结构身份仍可通过原有完整校验，不放宽未知/修改后布局的障碍或指纹检查。
- 原始 T5 JSON 的 6519 格净空有意冻结不重写；运行解码后为 6494 格。以后若修改源模型/导出结果，必须从源头消除树根下探并明确版本/迁移，不通过刷新兼容指纹常量放行。六阶无地下占位回归会检测此类变化。
- 单测新增 12 项：六阶原始身份/旧结构解析/代理不变/精确净空差集，以及修改 ID、pattern、版本、阶级、周期或净空后不应用修正。真实世界新增 T4/T5 各 1 项：在原错误区铺满 5×5 石质地基，首次确认直接展开、正常成形且地基不被清除。
- 红测：`20261201-162725-test.log` 修正前 30 项仅 T5 净空断言失败；更早 `162550` 的测试夹具错误调用依赖注册方块的 `targets`，已改为纯数据断言，实际世界目标链由 GameTest 验证。
- 绿测：`.\tools\gradle_task.ps1 test --tests 'com.bitsson.gensokyou.ritual.model.*'` 通过，175 项、0 失败/错误/跳过（造化 30 项）；日志 `build/agent-logs/20261201-162826-test.log`，报告 `build/test-results/test/TEST-com.bitsson.gensokyou.ritual.model.ZaohuaModelTest.xml`。
- 世界测试：`runGameTestServer -PzaohuaModelTestsOnly -PgameTestDirectory=build/zaohua-ground-clearance` 27/27 required 通过，含新增两个地基场景及原六阶业务/迁移/飞行迁移/中止；日志 `build/agent-logs/20261201-162913-runGameTestServer.log`。
- 无旧模板回归：叠加 `-PmodelRitualNoLegacy -PgameTestDirectory=build/zaohua-ground-clearance-independent`，原有 24/24 required 通过；日志 `build/agent-logs/20261201-163053-runGameTestServer.log`。此独立套件未枚举新增地基场景，不将其记作 26 项。
- 本轮未重拍客户端，也未重跑全量 JUnit/全模型世界广集；未改导出器或资产，不刷新冻结基线，前轮外观证据仅沿用未变输入。运行 Java 更新需重启客户端/服务端，单独 `/reload` 不会替换已加载代码。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/zaohua-orrery/design-spec.md`、`zaohua_tier_0..5.bbmodel`、`zaohua_atlas.png`（256×256）；所有 `slot_i` 与动画装饰均为 root 直属骨骼，假物统一命名 `preview_item_*`。
- 导出器与核验：`design/zaohua-orrery/export_runtime.py`（支持 `--check` 与 `--dry-run`，已通过 0~5 阶 `--dry-run` 全断言）。
- 行为/业务 spec：`openspec/specs/zaohua-crafting/spec.md`，已实现于 `ZaohuaCraftingBehavior.java` / `ZaohuaCraftingService.java` / `ZaohuaFlightItem.java`。
- 规则：`zaohua_circle`、`toggleable: false`、无启动祭品门槛、允许阶级 `[0, 1, 2, 3, 4, 5]`。
- 特殊接口：GUI 注入「开始合成」按钮（`ACTION_CRAFT = 0`）、核心方块红石上升沿脉冲触发（`onRedstonePulse`）、受灵汇主干与三段式灵力抽取、`ZaohuaFlightItem` 螺旋汇聚演出（`ZAOHUA_ORBIT_HEIGHT = 2.0`）。
- 配方源：`design/zaohua-orrery/recipes.json`（0~5 阶均 9 格，0 阶纯主世界，高阶消耗上一阶空核心，已核对）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:zaohua_orrery` / v1 | 8 / `[0..7]` | idle (6s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |
| T1 | `gensokyou:zaohua_orrery_t1` / v1 | 16 / `[0..15]` | idle (8s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |
| T2 | `gensokyou:zaohua_orrery_t2` / v1 | 24 / `[0..23]` | idle (10s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |
| T3 | `gensokyou:zaohua_orrery_t3` / v1 | 32 / `[0..31]` | idle (12s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |
| T4 | `gensokyou:zaohua_orrery_t4` / v1 | 40 / `[0..39]` | idle (14s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |
| T5 | `gensokyou:zaohua_orrery_t5` / v1 | 48 / `[0..47]` | idle (16s) | `zaohua_circle.json` & `export_runtime.py --dry-run` |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产正式导出与 `--check` 复现核验；槽序/locator/四类体积与包围盒核对。
- [x] Definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、全阶配方/升级、背包外观及创造栏枚举接线；运行验收另列。
- [x] 红石上升沿触发、飞行汇聚起点（模型祭品台位置）与 JEI 既有子类型/指导书/中文翻译入口核对。
- [x] 目标相关 JUnit/GameTest 通过，覆盖 T0–T5 真实合成、聚灵、飞行汇聚与异常防吞件。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] T0–T5 活跃飞行会话打包失败回滚、强制迁移不返还已投入原料、延迟实体加载防重复退款，以及缺省偏移的旧飞行存档兼容；同场景无旧模板复验。
- [x] 逐阶客户端外观/空满台/核心菜单业务/飞行演出/收回再放，42 张截图及总览拼图已打开检查。
- [ ] 外部兼容/性能按需求实测（尤其 T5 48 台批量自动化交互）；未测项明确列出。

## 本次改动与续接定位

- `design/zaohua-orrery/`：已交付 `build_zaohua.py`、`zaohua_atlas.png`、`zaohua_tier_0..5.bbmodel`、`zaohua_all_tiers_lineup.bbmodel`、`preview_tier_0..5.png`、`preview_all_tiers_lineup.png`、`slot_map.png`、`stats.json`、`recipes.json`、`export_runtime.py`、`design-spec.md` 与本状态单。
- `BuiltinModelRituals` 新增 `zaohua_orrery`；四角色复用原核心/台位/代理 BE，无新库存或每格 ticker。
- 配方源键规范为生成器使用的无命名空间 path，原料身份仍为完整 ID；全阶加入 `model_ritual_items.py`，输出共享物品 + layout 组件及严格上一阶组件原料。
- 中英文名称、指导书六阶合成页接入；JEI 既有 layout 组件子类型解释器无需改动。
- `ZaohuaFlightItem` 冻结真实 idle 供位的相对起点，双端曲线、实体存盘与异常掉落共用；旧实体缺省偏移 0，旧起点 API 保留。未改费用、产物、汇聚点或曲线时序。
- `ZaohuaCraftingBehavior.onStructureLost` 改用 `existingBehaviorState(ZAOHUA)` 清理原会话，避免宿主已清空/替换 activeMatch 后空指针。
- 新增六阶内容/配方/曲线单测及真实业务、红石、槽序、重载、迁移、失败回滚 GameTest；客户端隔离入口为 `runClient -PzaohuaModelPreview`。
- 定向世界测试入口 `runGameTestServer -PzaohuaModelTestsOnly`：现为 25 项（每阶业务/空闲迁移/飞行迁移/中止各 1 项，加配方与创造栏 1 项）；叠加 `-PmodelRitualNoLegacy` 时运行六阶的 24 项独立测试。普通模型回归仍包含造化测试，本轮 147 项，没有缩减原有覆盖。
- NeoForge 生成式测试按 **structureName 的命名空间** 过滤，故定向套件使用 `gensokyou_zaohua:test/model_ritual`；128 字节模板原样复用现有空白测试场景。
- 本轮仅补测试与交付记录，未改正式业务、配方费用、布局版本/指纹或模型资产。`flightMigration` 用真实配方创建实体，覆盖源移除后失败回滚、原会话/冻结起点/电池余量恢复、旧 handler 失效、提交后实体墓碑与空闲展开；普通掉落统计显式排除 `ZaohuaFlightItem` 子类。

## 验证证据

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/zaohua-orrery/build_zaohua.py` | 通过 / 0 | T0–T5 | `preview_tier_0..5.png`、`preview_all_tiers_lineup.png`、`slot_map.png` |
| `python design/zaohua-orrery/export_runtime.py --dry-run` | 通过 / 0（6/6 阶全断言通过） | T0–T5 | 控制台实测摘要（见 `design-spec.md` 第 4 节） |
| `python design/zaohua-orrery/export_runtime.py --check` | 通过 / 0；逐字节可复现 | T0–T5 | 本次正式导出：面数 650/1414/2720/3808/5049/6225；T4/T5 各修复 6 个封盖，源模型与布局采样不变 |
| `python tools/model_ritual_items.py --check` | 通过 / 0；30 个共享核心组件变体 | T0–T5 | 原有 24 个选择器条目不变，新增 6 个 |
| `python -m unittest tools.test_mesh_winding -v` | 通过 / 0；10/10 | 包含全部 T0–T5 | 整壳/局部/开口/UV/非原地/幂等，以及实际骨骼与背包 OBJ 链路 |
| `python tools/lang_audit.py` | 通过 / 0 | 六阶名称与四角色 | 中英文/Java 字面量/数据键核验 |
| 已发布资产哈希逐项核对 | 通过；182 个冻结文件不变 | 原已发布内容 | 未重写 baseline；共享生成器与选择器单列 |
| `python tools/check_model_ritual_baseline.py --check` | 非零；全量扫描报告新增资产和已变更共享生成器/选择器（包含本次前已有内容） | 非目标冻结基线 | 不作为全量 PASS；不得自动刷新期望 |
| `.\tools\gradle_task.ps1 test` | 通过 / 0；1732 项，0 失败/错误、1 项原有跳过；模型相关 163 项无跳过，新增造化 18 项 | T0–T5 | `build/agent-logs/20261201-143327-test.log`、`build/reports/tests/test/index.html` |
| 定向 `runGameTestServer -PzaohuaModelTestsOnly -PgameTestDirectory=build/zaohua-model-focused` | 通过 / 0；19/19 required，0 失败、0 跳过 | T0–T5 | `build/agent-logs/20261201-144748-runGameTestServer.log` |
| 定向 `runGameTestServer -PzaohuaModelTestsOnly -PmodelRitualNoLegacy -PgameTestDirectory=build/zaohua-model-independent` | 通过 / 0；12/12 required，0 失败、0 跳过；旧模板集合为空 | T0–T5 | `build/agent-logs/20261201-145059-runGameTestServer.log` |
| `runClient -PzaohuaModelPreview` | 通过 / 0；六阶背包网格/名称、GUI 实际合成/扣费/产物、迁移回放 | T0–T5 | `build/agent-logs/20261201-143305-runClient.log`；`build/zaohua-model-preview/screenshots/zaohua-t*-*.png` 共 42 张；`evidence/client-contact-sheet.jpg` 已打开核对 |
| 本轮 `export_runtime.py --check`、`model_ritual_items.py --check`、`python -m unittest tools.test_mesh_winding -v`、`lang_audit.py` | 全部通过 / 0；30 组件变体，网格 10/10 | T0–T5 | 本轮命令结果；未重生成或修改运行资产 |
| 本轮 `.\tools\gradle_task.ps1 compileJava` 与 `test` | 通过 / 0；1732 项，0 失败/错误、1 项原有跳过 | T0–T5 | `build/agent-logs/20261201-150610-compileJava.log`、`build/agent-logs/20261201-151151-test.log` |
| 本轮定向 `runGameTestServer -PzaohuaModelTestsOnly -PgameTestDirectory=build/zaohua-model-closeout` | 通过 / 0；25/25 required，0 失败、0 跳过 | T0–T5 | `build/agent-logs/20261201-151802-runGameTestServer.log` |
| 本轮定向 `runGameTestServer -PzaohuaModelTestsOnly -PmodelRitualNoLegacy -PgameTestDirectory=build/zaohua-model-closeout-independent` | 通过 / 0；24/24 required，0 失败、0 跳过 | T0–T5 | `build/agent-logs/20261201-152139-runGameTestServer.log` |
| 本轮广集 `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/zaohua-model-closeout-regression` | 通过 / 0；147/147 required，0 失败、0 跳过；关闭此前 141 项广集失败的复验缺口 | 全部当前模型，包含造化 T0–T5 | `build/agent-logs/20261201-152338-runGameTestServer.log`；汇总 `evidence/closeout-verification.json` |

### 失败记录与修复界限

- 初轮单测仅登记集合断言尚未包含新六阶；仅追加显式新增名单，未改旧布局期望，后续全量通过。
- 初轮世界测试的造化配料夹具误把多件堆栈放进单件祭品台；已按每台一件、业务总量分配。真实台位的单件限制未放宽。
- 广集复验 `20261201-142906-runGameTestServer.log` 共 141 项，其中造化 T2–T5 的 4 个异常场景因红石夹具覆盖 `at.above()` 模型部件失败；其余无失败。wrapper 900 秒先返回超时，原进程随后以 exit 4 正常收尾，不把本轮记为通过。
- 信号夹具改为底部支撑格，保留上升沿/常亮/下降沿断言；当前独立的 19/19 及无旧模板 12/12 通过。不是跳过失败场景。
- 定向命名空间初次缺匹配结构模板，服务端报 `No test functions were given`，即使 Gradle 退出 0 也未计作通过；补齐匹配 namespace 后明确核验了 19/12 个 required 的完成摘要。
- 本轮首测 `20261201-151620-runGameTestServer.log` 新增飞行迁移的 6 项失败：测试把仍在飞行的 `ZaohuaFlightItem`（继承 `ItemEntity`）误计为普通退款掉落。仅修正测试统计分类，未放松原料/电池/产物断言；后续 25/25、24/24 与广集 147/147 通过。

## 剩余风险与交付边界

- 已实现：0~5 阶源模型、共享图集、空/满台预览图、6 阶 `slot_map.png`、1:1 同框图、`recipes.json`、`stats.json`、`export_runtime.py` 与交接文档。
- 已实现：运行资源、Java 内容/四角色/BE 登记、六阶组件配方与背包选择器、中英文名称、指导书入口、真实模型供位飞行起点及结构失效安全清理。
- 已验证：六阶真实合成、输入/灵力/产物对账、模型动画供位飞行起点与新旧 NBT、异常防吞件、红石边沿、组件配方/创造栏、重载/迁移/冲突/回滚/陈旧 handler；活跃飞行迁移不退款/不复工与延迟实体防重退；无旧模板情况下业务/两类迁移/中止；模型广集 147 项；隔离客户端 42 张阶段截图沿用前轮有效证据，本轮未重拍。
- 未验证：第三方管线/Jade、T5 大批量实例性能、全视角/远距/低特效专项裁剪。截图验收仅签实际拍摄视角，不代替性能或全视角证明。
