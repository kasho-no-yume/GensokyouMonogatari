# 金山彦命煅炉 模型接入状态

更新时间/对应提交：2026-12-04（代码接入，未提交）
目标范围：`gensokyou:kanayamahiko_circle`，model family `kanayamahiko_forge`，`T0/T1/T2`（累计供位 `8/16/32`）；已有业务接入
开发模式：复用 `KanayamahikoBehavior` / `KanayamahikoSmelting` 与共享核心、供盘库存及迁移事务。

## 下一步（续接先读）

- 当前任务：本次代码接入已完成。三阶服务端/客户端验收、创造栏目标位置截图及正式 JAR 检查均通过。
- 文件/符号：`export_runtime.py`、`BuiltinModelRituals`、`KanayamahikoModelGameTests`、`KanayamahikoModelPreview`；工作火焰在 `RitualCoreRenderer.renderForge` 使用模型供物 locator。
- 客户端命令：`.\tools\gradle_task.ps1 runClient -PkanayamahikoModelPreview`，独立目录 `build/kanayamahiko-model-preview/`；成功标记为 `KANAYAMAHIKO_CLIENT PASS layouts=3`。
- 生存配方未纳入本次任务，未推测材料或升级成本。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/kanayamahiko-forge/design-handoff.md`、`kanayamahiko_t{0,1,2}.bbmodel`、`kanayamahiko_atlas.png`、`slot_map.png`、`stats.json`（均经 `outward_mesh` 绕序校验与五视图人工审图）。
- 导出器与核验：`export_runtime.py` 继承共享 `Exporter`；读取现有源模型，补无网格的静止供物 locator；不改源模型或图集。
- 行为：`KanayamahikoBehavior` / `KanayamahikoSmelting`。配方优先级沿用专属规则 → 熔炉 → 高炉 → 烟熏炉；各盘独立任务，灵炭按规范槽序绑定。
- 规则：`toggleable=true`，允许阶级 `[0,1,2]`，无启动祭品。核心灵力槽沿用原业务：停机也可将槽核灵力补入缓存，加工只从缓存扣费。
- 特殊接口：无额外库存或原版炉宿主。工作火焰复用 `KIND_KANAYAMAHIKO` 与 64 位掩码，只在对应任务 `RUNNING` 时点亮；`WAITING` / `PAUSED` 无火焰。无需新增 `active` clip。
- 配方开发：不适用（模型设计阶段未拟定配方或材料成本）。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:kanayamahiko_forge/v1` | `8` / `[0..7]` → `slot_0..slot_7` | `idle` (6.0s) | `kanayamahiko_t0.bbmodel` |
| T1 | `gensokyou:kanayamahiko_forge_t1/v1` | `16` / `[0..15]` → `slot_0..slot_15` | `idle` (6.0s) | `kanayamahiko_t1.bbmodel` |
| T2 | `gensokyou:kanayamahiko_forge_t2/v1` | `32` / `[0..31]`，底层16+二层16 | `idle` (8.0s) | `kanayamahiko_t2.bbmodel` |

## 接入待办（按实际范围勾选）

- [ ] 若为全新仪式：不适用（存量已有业务接入）。
- [x] 源→运行资产可复现；槽序/locator/四类体积（含 T2 双侧坡道与二层回廊碰撞）与包围盒正确。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、64×64 背包缩略图及全阶创造栏。
- [x] 原有工作火焰绑定真实供位；JEI 专属配方 catalyst / 指导书 / 中英文翻译入口。
- [x] 目标相关 JUnit/GameTest 通过，覆盖 T0/T1/T2 与真实熔炉/烟熏炉/高炉加工业务。
- [x] 无旧模板时业务/迁移可用；重载、容器冲突、回滚、陈旧 handler 与物品/灵力对账。
- [x] 逐阶客户端外观/空满台/核心菜单业务/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/kanayamahiko-forge/build_kanayamahiko.py` 及生成资产：完成 T0（踏鞴初炉 8 槽）、T1（双鞴铜箍锻冶亭 16 槽）、T2（金山彦大锻殿 32 槽双层回廊）模型、256×256 共享图集、五视图与三阶合影预览、供位定位图及 `stats.json`。
- `export_runtime.py`：导出三阶 OBJ/材质/运行 layout/空壳 blockstate、原图集副本与背包模型；动画装饰仅留净空，坡道采用 1/8 格连续小台阶，二层供盘与 U 形回廊保留实体交互/碰撞。
- Java 登记：`BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`；物品选择器由 `tools/model_ritual_items.py` 登记三阶共享核心变体。
- `RitualCoreRenderer.renderForge`：模型火柱跟随供物 locator 的精确 XYZ，修正二层供位被旧固定高度绘制的问题；保留旧多方块路径。
- `KanayamahikoModelGameTests`：14 个 required 测试。三种炉具测试临时移除生铁/猪排的熔炉优先匹配，以实际原版高炉/烟熏炉配方覆盖 fallback，`finally` 还原 RecipeManager；不增加生产配方。
- `KanayamahikoModelPreview`：独立世界自动取创造栏核心，预览/展开、空满盘、真实加工、原 GUI、迁移再放及截图。
- 工作区原有渲染/迁移性能等修改与旧设计脚本删除均保留；源 `.bbmodel` 与设计图集未重建。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/kanayamahiko-forge/build_kanayamahiko.py` | 通过（exit 0；`outward_mesh` 绕序校验通过） | T0/T1/T2 | `design/kanayamahiko-forge/preview_t{0,1,2}.png`、`preview_all_tiers_lineup.png`、`slot_map.png` |
| `python design/kanayamahiko-forge/export_runtime.py --check` | 通过 exit 0；892/1800/3474 面，8/16/32 个 locator，绕序反转/封盖修复均 0 | T0/T1/T2 | `build/kanayamahiko-model/runtime-summary.json` |
| `.\tools\gradle_task.ps1 test --tests '*ritual.model.*' --tests '*Kanayamahiko*'` | 通过 exit 0；330 测试，0 失败/错误/跳过，含新模型 3 例与既有煅炉业务 17 例 | T0/T1/T2 | `build/agent-logs/20261204-114407-test.log`、`build/test-results/test/` |
| `.\tools\gradle_task.ps1 runGameTestServer -PkanayamahikoModelTestsOnly -PgameTestDirectory=build/kanayamahiko-model-gametest` | 通过 exit 0；14 required 全通过，未跳过。真实三类炉具、缺灵暂停、灵炭等待、原矿翻倍/粗矿不翻倍、缓存扣费、全盘点击、存读档/迁移/容器冲突/回滚、T2 左右坡道无跳跃登楼 | T0/T1/T2 | `build/agent-logs/20261204-114605-runGameTestServer.log` |
| `python tools/model_ritual_items.py --check` | 通过；65 个外观变体、原有 30 个配方，本次新增配方 0 | T0/T1/T2 | 共享核心选择器 |
| `python tools/model_ritual_thumbnails.py --check --only kanayamahiko_forge kanayamahiko_forge_t1 kanayamahiko_forge_t2` / 缩略图单测 | 通过；6166 OBJ 面→6 GUI 面；单测 6 例通过，拼图已打开检查 | T0/T1/T2 | `build/kanayamahiko-model/thumbnails.png` |
| `python -m unittest tools.test_mesh_winding` | 通过；11 例，含三阶源、骨骼 OBJ / 背包 OBJ 有向顶点与 UV 对照 | T0/T1/T2 | `tools/test_mesh_winding.py` 的 `MODELS` 已含目标 |
| `python tools/check_model_ritual_baseline.py --check` / `python tools/lang_audit.py` | 通过；171 个冻结资产不变；中英文与动态数据键审计通过 | 全库检查 | 无基线刷新 |
| 首轮客户端验收 | T0 模型/工作火焰已实际截图；验收脚本误读服务端的客户端渲染快照导致断言失败，已改为读客户端同步态，后续重跑通过（见下行） | T0 | `build/agent-logs/20261204-114657-runClient.log` |
| `.\tools\gradle_task.ps1 runClient -PkanayamahikoModelPreview` | 通过 exit 0；`KANAYAMAHIKO_CLIENT PASS layouts=3`，三阶分别实际产出 8/16/32 件；精确 GUI 两面缩略图、非 GUI 三维、真实供物/末位火焰同步、原菜单、迁移后缓存77/停机恢复均通过。补拍创造栏后重跑仍通过 | T0/T1/T2 | `build/agent-logs/20261204-115155-runClient.log`、`build/kanayamahiko-model-preview/kanayamahiko-client-pass.txt` |
| 客户端截图审阅 | 25 张实机图；三阶预览、空满台、加工、原 GUI、结算、迁移恢复及背面拼图均已打开检查，无缺图棋盘或整面反转 | T0/T1/T2 | `build/kanayamahiko-model/client-t{0,1,2}.png`、原图在 `build/kanayamahiko-model-preview/screenshots/` |
| `.\tools\gradle_task.ps1 verifyNoTestContent` / JAR 资源核对 | 通过 exit 0；正式包包含三阶 layout/物品模型/缩略图，不含 testkit 类或测试资源 | T0/T1/T2 | `build/agent-logs/20261204-115106-verifyNoTestContent.log`、`build/libs/gensokyou-1.0.0.jar` |
| 创造栏目标位置截图 / focused 配置 | 已滚动到三阶新核心并打开截图检查；`-PkanayamahikoModelTestsOnly` 默认独立目录已补齐，Gradle `--dry-run` 配置验证通过（不计作新的世界测试） | T0/T1/T2 | `build/kanayamahiko-model-preview/screenshots/kanayamahiko-t2-creative-cores.png`、`build/agent-logs/20261204-115401-runGameTestServer.log` |

## 剩余风险与交付边界

- 已实现：三阶运行资产、四角色/业务接线、真实供物/加工火焰、共享核心与创造栏、指导书及 JEI 入口、可复现导出与针对性测试。
- 自动测试：330 个相关 JUnit、14 个 required GameTest、资源/绕序/缩略图/语言/冻结基线检查通过。
- 客户端：三阶隔离验收通过，25 张实机截图已审阅。T2 左右坡道通行另由真实世界实体移动测试签收；客户端演示不冒充整座建筑所有行走路线的人工游玩验收。
- 已知无关日志：资源包现有 `sounds/bgm/NOTICE.txt` 路径被 Minecraft 忽略，不涉及本模型资产。
- 范围外/未测：生存制作与升级配方、第三方自动化/Jade 外部兼容、专项性能基准。本次不据内部 handler 或单机画面代签这些结论。
