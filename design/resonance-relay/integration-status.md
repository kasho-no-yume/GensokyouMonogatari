# 万象共鸣之仪 模型接入状态

更新时间/对应提交：2026-12-04（模型接入/外观修改进行中，未提交；保留已有 `gradle.properties` 工作）
目标范围：业务 ID `gensokyou:resonance_relay`、model family `resonance_relay`、阶级 T2/T3/T4/T5；复用已有无线灵力路由塔业务
开发模式：已有业务接入（运行导出与代码接线已完成，等待最终 GameTest/客户端验收）

## 下一步（续接先读）

- 当前任务：修正 T3–T5 四向坡道与核心室之间的落脚缺口。已撤掉过宽圆盘，改为四条独立接桥；运行布局逐方向碰撞测试通过。核心讲坛星盘（`idle` 每周期一周、`active` 每周期三周）保持不变。待客户端实走验证。
- 文件/符号：`design/resonance-relay/build_resonance_relay.py`、`design/resonance-relay/export_runtime.py`、`BuiltinModelRituals.resonanceRelay`、`ModelRitualAnimations.relayClip`、`ResonanceRelayBehavior.buildRenderState`
- 完成判据：导出 `--check`、组件模型选择器检查、编译及目标 JUnit/GameTest 通过；客户端确认四向坡道与平台连通、核心交互可达，并核实高塔裁剪与运行态效果。
- 阻塞/未知：真实客户端内的四向行走、交互、星盘转动、阴影/裁剪仍未验收。已有旧布局塔的代理方块不会因资源替换自动增补新增的接桥格；旧塔需收回并重新放置/重建后，才能使用新碰撞。配方不在本次模型设计/接入范围。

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
- [x] 既有接入的 JUnit/GameTest 通过：专用 JUnit 5/5 passed；模型 GameTest 153/153 required passed（均为本轮几何调整前记录，见下方历史证据）。
- [x] 无旧模板时万象共鸣 T2–T5 布局成型、保存重载、迁移和旧 handler 失效契约（隔离集）。
- [ ] 无旧模板端到端路由实际转发及冲突/失败回滚覆盖。
- [ ] 游戏客户端逐阶外观、核心菜单链接、光束、idle/active 切换及收回再放验收。
- [ ] 外部兼容/性能按需求实测；未测项明确列出。

## 本次改动与续接定位

- `design/resonance-relay/`：新增运行导出器并登记 T2–T5；新增共享核心 item 模型变体但不新增 recipe；`ResonanceRelayBehavior.buildRenderState` 用布局 bounds 提供塔高，保持顶部闪电弧锚点。
- 本轮可达性修正：可见讲坛整体抬到各阶台座顶面（`plinth_h`），T2 南侧坡道从地面接至同一高度；T3–T5 移除伸入核心室的整片圆盘，改为四条窄接桥分别承接坡道高端与圣坛顶缘，并导出对应碰撞。各阶核心讲坛前独立旋转星盘及业务核心锚点保持不变。运行 layout 已重导，体积总高度与中轴光束锚点未变。
- 已有用户工作：原 `design/wanxiang-resonance/integration-status.md` 存在与速查表冲突的旧草稿（误写为 T0–T5 与 1–6 供位），已保留文件并标注重定向至本目录。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/resonance-relay/build_resonance_relay.py` | 通过 / 退出码 0；保留星盘双动画，移除整片圆盘，生成 T3–T5 四向独立接桥；包络总高不变 | T2–T5 | `preview_tier_{2,3,4,5}.png`, `preview_all_tiers_lineup.png`, `layout_map.png` |
| `python design/resonance-relay/export_runtime.py` + `--check` | 通过 / 退出码 0；四阶运行资源一致可复现，接桥均导出碰撞；代理数 T2/T3/T4/T5 = 99/234/476/834 | T2–T5 | runtime layouts / meshes |
| `tools/gradle_task.ps1 test --tests ...ResonanceRelayModelTest --tests ...ModelRitualCompatibilityTest` | 通过 / 退出码 0；164 tests passed，0 skipped / failed / errors（目标模型 5/5，布局兼容 159/159） | T2–T5 + frozen layouts | `build/agent-logs/20261204-231143-test.log`; `build/test-results/test/` |
| `tools/gradle_task.ps1 test --tests com.bitsson.gensokyou.ritual.model.ResonanceRelayModelTest` | 历史通过；JUnit 5/5，碰撞层加厚前；本轮未重跑 | T2–T5 | `build/agent-logs/20261204-214951-test.log`；JUnit XML 报告 |
| `python tools/model_ritual_items.py --check`、`python tools/lang_audit.py` | 通过 / 退出码 0；38 variants，语言审计通过 | T2–T5 | shared item selector / zh translations |
| `python tools/check_model_ritual_baseline.py --check` | 通过；184 frozen files unchanged | Existing frozen assets | New assets are checked by the target exporter |
| `tools/gradle_task.ps1 test --tests com.bitsson.gensokyou.ritual.model.ResonanceRelayModelTest` | 历史基线通过；JUnit 5/5，几何调整前 | T2–T5 | `build/agent-logs/20261202-142951-test.log`；JUnit XML 报告 |
| `python -m unittest tools.test_mesh_winding -v` | 通过；11/11，含内管壁绕序/内部面方向核验 | T2–T5 生成器依赖 | 控制台结果 |
| `python C:/Users/spdimdriver/AppData/Local/Temp/opencode/resonance_relay_inside_check.py` | 通过；T2 从四个方位渲染室内视角，未见拱柱/内部构件异常消失；仅验证生成器背面剔除预览，非游戏实机 | T2 | `C:/Users/spdimdriver/AppData/Local/Temp/opencode/resonance_relay_inside_check.png` |
| `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-resonance-relay-tests` | 全部 153 required passed；wrapper 等待超时后后台构建于 22m25s 成功结束 | model suite，含 resonance relay layouts | `build/agent-logs/20261202-093306-runGameTestServer.log` |
| `runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-resonance-relay-independent` | 通过；68/68 required，含 relay T2–T5 四项无旧模板布局/迁移契约 | `gensokyou_model_only` + relay T2–T5 | `build/agent-logs/20261202-105624-runGameTestServer.log` |

## 剩余风险与交付边界

- 已实现：T2–T5 源模型、运行导出与登记、共享核心背包外观、核心星盘双态旋转、T3–T5 四向接桥碰撞、布局驱动的光束起点高度。
- 本轮导出检查、目标 JUnit 5/5 与布局兼容回归 159/159 通过；模型 GameTest 153/153 required、无旧模板隔离 GameTest 68/68 是更早几何版本记录，尚未因本次接桥调整重跑。
- 实机验证：未测。
- 未测/失败/后续待办：无旧模板端到端无线转发及冲突/失败回滚；客户端仍需实测玩家从坡道进入并点击抬高后的核心、逐阶外观与 `idle`/`active` 切换、远距/高塔裁剪和实际光束衔接；未做实机截图。
