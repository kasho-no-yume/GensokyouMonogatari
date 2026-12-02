# 日轮天台 模型接入状态

更新时间/对应提交：2026-12-03（工作树接入，未提交）
目标范围：`gensokyou:nichirin_circle`，model family `nichirin_circle`，阶级 T0 / T1；复用 `NichirinBehavior` / `DayCycleGeneratorBehavior`
开发模式：已有业务模型接入；原产率、容量、昼夜曲线和核心优先充能保持不变。

## 下一步（续接先读）

- 当前任务：代码与资源接入完成；225 项模型单测、无旧模板 12 项世界测试、普通 13 项定向世界测试及客户端验收均通过。
- 文件/符号：`export_runtime.py`、`design/_day_cycle_model_export.py`、`BuiltinModelRituals`、`ModBlocks` / `ModBlockEntities`、`DayCycleModelGameTests` / `DayCycleModelPreview`。
- 续接原则：保留源模型/图集，不新增生存配方或阶级，不刷新已发布布局指纹。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/nichirin-circle/design-spec.md`、`nichirin_circle_tier_{0,1}.bbmodel`、`nichirin_circle_atlas.png`（256×256，全 mesh 已通过 `_mesh_winding.outward_mesh` 校验）
- 导出器与核验：`python design/nichirin-circle/export_runtime.py --check`，支持逐字节只读核验；identity root 仅在导出副本中展开。
- 行为：`NichirinBehavior` / `DayCycleGeneratorBehavior`；正午峰值、夜间为零，维度时刻三角曲线，不检测天空/天气/月相；原有服务端配置继续生效。
- 规则：阶级 `[0,1]`，供位 `0/4`，`toggleable=true`，空祭品要求；菜单控制 enabled，停机仍允许缓存回充电池。
- 特殊接口：无（不另加露天/朝向门槛；T0 严格无供盘）。
- 配方开发：不在本次模型设计范围内，待独立玩法/代码任务确认。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `gensokyou:nichirin_circle` / 1 | 0 / `[]` | `idle` (10.0s) | `nichirin_circle_tier_0.bbmodel` |
| T1 | `gensokyou:nichirin_circle_t1` / 1 | 4 / `[0,1,2,3]`，NW/NE/SW/SE | `idle` (12.0s) | `nichirin_circle_tier_1.bbmodel` |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；独立点击/碰撞/净空，动画包络，空网格供物 locator，预览供物剔除。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观及创造栏登记；本次不新增配方/升级成本。
- [x] 仅 idle，无新增工作 clip；共享 JEI 组件子类型自动覆盖，指导书操作页与中英文名称已补。
- [x] 目标相关 JUnit/GameTest 通过，确实覆盖目标阶级与真实业务。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台/核心菜单业务/收回再放，24 张截图已通过两张 contact sheet 全部打开检查，另单独检查 T1 满台与月影 GUI 原图。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- 新增运行导出器、两阶 layout/骨骼 OBJ/背包模型/图集副本/四角色 blockstate；源模型、PNG、旧 pattern 与旧配方未改。
- T1 采用设计单显式默认逻辑编号；原昼夜业务不对四槽定义角色，不按世界坐标重新排序。
- `DayCycleModelTest` 覆盖身份、规则、零槽/四槽、动画/locator；`DayCycleModelGameTests` 覆盖真实业务、重载、迁移与回滚；独立测试命名空间亦枚举目标。
- 客户端入口：`./tools/gradle_task.ps1 runClient --project-prop dayCycleModelPreview`，运行目录 `build/daycycle-model-preview`，只创建隔离新世界。
- 服务端定向入口：`runGameTestServer --project-prop dayCycleModelTestsOnly --project-prop gameTestDirectory=build/daycycle-target-tests`；无旧模板另加 `--project-prop modelRitualNoLegacy` 并改用 `build/daycycle-target-independent`。
- 最后碰撞复核：T0 承光弧架仅保留视觉/净空，高处三格不再生成代理；新增对应单测。T0 最终 29 个代理 / 96 个净空格，网格/轨道/包围盒不变。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/nichirin-circle/build_nichirin_circle.py` | 通过 / 0（全 mesh 绕序归一化无错误） | T0, T1 | `design/nichirin-circle/preview_tier_{0,1}.png`、`slot_map.png`、`lineup_preview.png` |
| `python design/nichirin-circle/export_runtime.py --check` | 通过 / 0 | T0, T1 | 控制台槽序、面数、包络与占位摘要 |
| `python -m unittest tools.test_mesh_winding -v` | 10 tests / 通过；含目标源网格及实际骨骼/背包 OBJ/UV | T0, T1 | unittest 输出 |
| 共享导出器 HEAD 前后对照 | 四个既有家族 200 个生成文件逐字节一致 | 既有 12 阶 | `build/daycycle-export-compatibility.json` |
| `python tools/model_ritual_items.py --check` / `python tools/lang_audit.py` | 通过 / 0；42 外观、30 原有配方 | 全登记 / 目标两阶 | 控制台输出 |
| `test --tests com.bitsson.gensokyou.ritual.model.*` | 225 tests，0 failure / error / skipped，含最终碰撞断言 | 全模型，含目标四阶 | `build/test-results/test/`，`build/agent-logs/20261203-001954-test.log` |
| `runClient --project-prop dayCycleModelPreview` | 最终碰撞调整后重跑通过 / 0；四阶 item/model/name、真实 GUI 产灵、迁移恢复均 PASS | T0, T1 及月影两阶 | `build/agent-logs/20261203-002006-runClient.log` |
| 客户端截图与目视检查 | 24 张；预览/空台/满台/背面/GUI/恢复均已打开检查 | 四阶 | `build/daycycle-model-preview/screenshots/acceptance-{world,ui}-contact-sheet.jpg` 与同目录原图 |
| 无旧模板定向世界测试 | 12 required 全过 / 0；四阶真实业务、重载/迁移、冲突/回滚 | 四阶 | `build/agent-logs/20261203-002041-runGameTestServer.log`，`build/daycycle-target-independent/logs/latest.log` |
| 普通定向世界测试 | 13 项 required 全过 / 退出码 0；真实产能、供位/缓存停机、重载迁移 | 四阶 | `build/agent-logs/20261203-002229-runGameTestServer.log`、`build/daycycle-target-tests/logs/latest.log` |

## 剩余风险与交付边界

- 本次未包含生存配方；可从专用创造栏领取组件核心。第三方管线/Jade/性能压测未测。
- 旧资产基线检查失败于仓库缺失的镇魂/炎祭设计预览文件；未刷新基线。既有四家族 `--check` 受检出 CRLF 的 MTL 阻挡，另以 HEAD/当前导出器的内存输出逐字节对照证明未变。
- 全量 JUnit 在无关弹幕延迟矩阵测试耗时，已停止该次运行；最终以定向模型测试和真实世界验收为准，不声称全仓测试通过。
- 较宽的 174 / 80 场景世界测试已主动停止，不作为完整通过证据；随后普通定向入口完整重跑，13 项 required 全过且 Gradle 退出码为 0。
