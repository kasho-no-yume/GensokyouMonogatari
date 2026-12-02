# 万象共鸣之仪 模型接入状态

更新时间/对应提交：2026-12-02（模型接入进行中，未提交；保留已有 `gradle.properties` 工作）
目标范围：业务 ID `gensokyou:resonance_relay`、model family `resonance_relay`、阶级 T2/T3/T4/T5；复用已有无线灵力路由塔业务
开发模式：已有业务接入（运行导出与代码接线已完成，等待最终 GameTest/客户端验收）

## 下一步（续接先读）

- 当前任务：T2–T5 核心讲坛已抬至台座顶面、入口坡道已接平；源/运行资产重导与定向 JUnit 通过。继续做客户端逐阶预览与 `active` 切换检查。既有模型 GameTest 153/153、无旧模板隔离集 68/68（含万象共鸣 T2–T5）通过。
- 文件/符号：`design/resonance-relay/build_resonance_relay.py`、`design/resonance-relay/export_runtime.py`、`BuiltinModelRituals.resonanceRelay`、`ModelRitualAnimations.relayClip`、`ResonanceRelayBehavior.buildRenderState`
- 完成判据：导出 `--check`、组件模型选择器检查、编译及目标 JUnit/GameTest 通过；客户端确认坡道可走、核心交互可达，并核实高塔裁剪与运行态效果。
- 阻塞/未知：四向生成式室内预览未见异常背面剔除；真实客户端内的行走、交互、阴影/裁剪仍未验收。Gradle wrapper 达到 1200 秒等待上限后，后台 GameTest 最终仍完成并报告全部 153 个 required tests 通过（总耗时 22m25s）。配方不在本次模型设计/接入范围。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：`design/resonance-relay/design-spec.md`、`resonance_relay_tier_{2,3,4,5}.bbmodel`、`resonance_relay_atlas.png`（256×256）、`build_resonance_relay.py`、`layout_map.png`、`preview_tier_{2,3,4,5}.png`、`preview_all_tiers_lineup.png`
- 导出器与核验：`design/resonance-relay/export_runtime.py`，支持 `--check`；四阶运行网格、双动画、零槽布局、体积代理与碰撞已导出
- 行为/业务 spec：已存在 `ritual/behavior/ResonanceRelayBehavior`（无线灵力路由塔、零缓存、GUI 输入/输出链接）；模型接入复用原行为
- 规则：仅 T2/T3/T4/T5，`toggleable=true`，无供物/供位；模型共享核心无灵力电池槽
- 特殊接口：既有无线路由光束可视空间（全中轴与塔顶发射冠已留空）；无祭品台、无 SpiritBank/电池仓
- 配方开发：未纳入本次范围；模型设计不提供配方源或成本。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T2 | `gensokyou:resonance_relay_t2` / v1 | `0` / `[]` | `idle`, `active` | source `.bbmodel` + `export_runtime.py` |
| T3 | `gensokyou:resonance_relay_t3` / v1 | `0` / `[]` | `idle`, `active` | source `.bbmodel` + `export_runtime.py` |
| T4 | `gensokyou:resonance_relay_t4` / v1 | `0` / `[]` | `idle`, `active` | source `.bbmodel` + `export_runtime.py` |
| T5 | `gensokyou:resonance_relay_t5` / v1 | `0` / `[]` | `idle`, `active` | source `.bbmodel` + `export_runtime.py` |

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；`export_runtime.py --check` 通过；四类体积、动画包络和碰撞/净空代理已导出。
- [x] definition + 独立 `RitualRules`；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观选择器与创造栏自动枚举；本次不生成配方/升级。
- [x] `active` 按已有 `enabled + KIND_RELAY` 状态选择；路由光束继续使用模型布局塔顶 bounds；既有 JEI/指导书入口保留，补齐新核心中文名称。
- [x] 目标相关 JUnit/GameTest 通过：专用 JUnit 5/5 passed；模型 GameTest 153/153 required passed，含自动枚举的四阶 layout 展开/迁移契约。
- [x] 无旧模板时万象共鸣 T2–T5 布局成型、保存重载、迁移和旧 handler 失效契约（隔离集）。
- [ ] 无旧模板端到端路由实际转发及冲突/失败回滚覆盖。
- [ ] 逐阶客户端外观/核心菜单链接/光束/idle 与 active 切换/收回再放，截图已打开检查。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/resonance-relay/`：新增运行导出器并登记 T2–T5；新增共享核心 item 模型变体但不新增 recipe；`ResonanceRelayBehavior.buildRenderState` 用布局 bounds 提供塔高，保持顶部闪电弧锚点。
- 本轮可达性修正：可见讲坛整体抬到各阶台座顶面（`plinth_h`），南侧坡道从地面接至同一高度；业务核心方块锚点不变。运行 layout 已重导，体积总高度与中轴光束锚点未变。
- 已有用户工作：原 `design/wanxiang-resonance/integration-status.md` 存在与速查表冲突的旧草稿（误写为 T0–T5 与 1–6 供位），已保留文件并标注重定向至本目录。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/resonance-relay/build_resonance_relay.py` | 通过 / 退出码 0；讲坛升至台座顶面，坡道从地面接平；包络总高不变 | T2–T5 | `preview_tier_{2,3,4,5}.png`, `preview_all_tiers_lineup.png`, `layout_map.png` |
| `python design/resonance-relay/export_runtime.py --check` | 通过 / 退出码 0；新 layout 含抬高的核心碰撞/点击代理 | T2–T5 | runtime layouts / meshes；代理数 T2/T3/T4/T5 = 99/234/476/822 |
| `python tools/model_ritual_items.py --check`、`python tools/lang_audit.py` | 通过 / 退出码 0；38 variants，语言审计通过 | T2–T5 | shared item selector / zh translations |
| `python tools/check_model_ritual_baseline.py --check` | 通过；184 frozen files unchanged | Existing frozen assets | New assets are checked by the target exporter |
| `tools/gradle_task.ps1 test --tests com.bitsson.gensokyou.ritual.model.ResonanceRelayModelTest` | 通过；JUnit 5/5，0 skip/fail/error | T2–T5 | `build/agent-logs/20261202-142951-test.log`；JUnit XML 报告 |
| `python -m unittest tools.test_mesh_winding -v` | 通过；10/10，含内管壁绕序/内部面方向核验 | T2–T5 生成器依赖 | 控制台结果 |
| `python C:/Users/spdimdriver/AppData/Local/Temp/opencode/resonance_relay_inside_check.py` | 通过；T2 从四个方位渲染室内视角，未见拱柱/内部构件异常消失；仅验证生成器背面剔除预览，非游戏实机 | T2 | `C:/Users/spdimdriver/AppData/Local/Temp/opencode/resonance_relay_inside_check.png` |
| `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-resonance-relay-tests` | 全部 153 required passed；wrapper 等待超时后后台构建于 22m25s 成功结束 | model suite，含 resonance relay layouts | `build/agent-logs/20261202-093306-runGameTestServer.log` |
| `runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-resonance-relay-independent` | 通过；68/68 required，含 relay T2–T5 四项无旧模板布局/迁移契约 | `gensokyou_model_only` + relay T2–T5 | `build/agent-logs/20261202-105624-runGameTestServer.log` |

## 剩余风险与交付边界

- 已实现：T2–T5 源模型、运行导出与登记、共享核心背包外观、idle/active 动画绑定及布局驱动的光束起点高度。
- 自动测试通过：源生成、导出复现、资源生成、语言审计、编译、JUnit 5/5、模型 GameTest 153/153 required、无旧模板隔离 GameTest 68/68。
- 实机验证：未测。
- 未测/失败/后续待办：无旧模板端到端无线转发及冲突/失败回滚；客户端仍需实测玩家从坡道进入并点击抬高后的核心、逐阶外观与 `idle`/`active` 切换、远距/高塔裁剪和实际光束衔接；未做实机截图。
