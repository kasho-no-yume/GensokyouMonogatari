# 百鬼夜行 模型接入状态

更新时间/对应提交：2026-12-05；`design/hyakki-yagyo/` 为本次新增，尚未提交
目标范围：`gensokyou:hyakki_yagyo_circle`，model family `hyakki_yagyo`，T1/T2/T3；复用既有召唤业务并接入已交付模型
开发模式：已有业务接入（模型新增）；旧多方块结构参考不适用

## 下一步（续接先读）

- 当前任务：导出、内容登记、核心显示/命中与自动验证入口已实现；模型 JUnit 402/402 通过；继续完成目标 GameTest 和隔离客户端验收。
- 文件/符号：本目录 `export_runtime.py::HyakkiYagyoExporter`；`HyakkiYagyoModelGameTests`；`HyakkiYagyoModelPreview`。
- 完成判据：15 个 required GameTest 零失败/跳过；客户端逐阶完成真实召唤按钮、槽核供灵、单次首领降临、GUI 迁移，截图实际打开检查。
- 边界：模型核心的生存配方/升级成本未给出，未新增或推测；创造栏已按 layout 枚举三阶核心。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：本目录；共享 256×256 图集 = 12 张 16×16 手工 ASCII 贴图 + 1 张 16×48 鬼面幡（1 px = 1 模型单位）
- 坐标系：16 模型单位/格，Y 向上，+Z 正面；原点 = 核心方块底面中心，核心占 x,z∈[-8,8]、y∈[0,16]；核心格内无本模型几何
- 导出器：`export_runtime.py` 复用 `_sacrifice_model_export.py`；支持逐字节只读 `--check`，包含选中框、背包三维 OBJ、两面 GUI wrapper 与 64×64 缩略图。
- 行为：`HyakkiYagyoBehavior`；按钮立即吞祭品、零门票 → 真实槽核/附近供灵充能 → 黑红球爆散 → 金色光柱与真实首领；不改原消费和会话语义。
- 规则：独立 `RitualRules.Settings`，`toggleable=false`，允许 T1/T2/T3，无固定台位祭品；匹配原 activation recipe 的无序池。只有原自定义召唤/取消按钮可启动，红石不触发。
- 特殊接口：BOSS 召唤锚点在核心上方、现有逻辑沿 Y 寻空 → 见「体积与净空」
- 配方开发：不适用

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T1 | `gensokyou:hyakki_yagyo` / 1 | 4 / [0,1,2,3] | idle 6.0 s | `build_hyakki.py::build_t1`、运行导出 |
| T2 | `gensokyou:hyakki_yagyo_t2` / 1 | 8 / [0,1,2,3,4,5,6,7] | idle 6.0 s | `build_hyakki.py::build_t2`、运行导出 |
| T3 | `gensokyou:hyakki_yagyo_t3` / 1 | 8 / [0,1,2,3,4,5,6,7] | idle 6.0 s | `build_hyakki.py::build_t3`、运行导出 |

## 供位（authored，模型单位，相对 anchor）

- 顺序：自正面右前 (+X,+Z) 起，俯视顺时针；业务原 `matchMax/collectPools` 无位置绑定，故业务索引与 authored ID 同序，不按世界坐标重排。
- T1（台基顶 Y=8）：0 (32,32)、1 (-32,32)、2 (-32,-32)、3 (32,-32)；locator Y=21.4
- T2（台基顶 Y=5）：0 (32,64)、1 (-32,64)、2 (-64,32)、3 (-64,-32)、4 (-32,-64)、5 (32,-64)、6 (64,-32)、7 (64,32)；locator Y=18.4
- T3（台基顶 Y=5）：0 (48,80)、1 (-48,80)、2 (-80,48)、3 (-80,-48)、4 (-48,-80)、5 (48,-80)、6 (80,-48)、7 (80,48)；locator Y=19.4
- 台体全部归入静态组 `pedestal_body_<id>`（底座/立柱/金箍/托盘/金沿/角钉），locator 组 `slot_<id>` 为兄弟组并带零位移轨道；预览假物 `preview_item_token_<id>`
- 选中框：每台一个 AABB，台体整体落在以格心为中心的单个方块格内。T1 槽 0 = [24.9,8,24.9]–[39.1,22.4,39.1]；T2 槽 0 = [24.9,5,56.9]–[39.1,19.4,71.1]；T3 槽 0 = [40.9,5,72.9]–[55.1,20.4,87.1]；其余槽同形平移，全量见 `stats.json`

## 体积与净空

- 静态主体（X×Z×Y 格）：T1 7.4×7.5×4.8，T2 10.6×11.1×5.9，T3 13.1×15.0×6.9；面数 1121 / 2446 / 3729
- T1 夜行鸟居：切角方坛 + 坛上鸟居 + 2 石灯 + 2 鬼面幡；T2 百鬼山道：两级坛 + 参道 + 鬼面额束鸟居 + 5 石灯 + 4 幡；T3 大祭：三级坛 + 双鸟居 + 4 参道石灯 + 6 坛上石灯 + 4 幡 + 后方鬼面石座
- 动画装饰（全部单层组、无嵌套）：`lantern_*` 提灯、`banner_*` 幡、`shide_*` 纸垂、`flame_*` 石灯灯芯。最大动画包络约 ±3（提灯）/±5（幡）/±2（纸垂）模型单位
- 净空（生成器采样自检 0 命中）：核心格 x,z∈(-8,8)、y∈(0,16)；光柱 r<8、Y>16 直通苍穹；出生圆柱 Y>20、半径 T1 32 / T2 48 / T3 64 模型单位
- 行走碰撞建议：台基各级（每级高 5，T1 单级高 8 模型单位，均可直接走上去）、正面半高踏步、鸟居立柱、石灯、幡杆、供台
- 实际点击区域：核心格（+Z 正面直达，上方无遮挡）；全部供位；金线、额束、提灯、幡、纸垂为纯视觉，不占格
- 离坛：正面鸟居净宽×净高 T1 34×38、T2 48×56、T3 55×66 模型单位；左右无遮挡；T3 正后方 z≤-80 为鬼面石座（石座前沿 z=-92）

## 接入待办（按实际范围勾选）

- [x] 源→运行资产可复现；4/8/8 原槽序、零位移 locator、静态碰撞与装饰净空分别导出；bounds 覆盖动画，原 renderer 动态并入到世界顶的召唤特效范围。
- [x] definition + 独立 RitualRules；四角色及原核心/代理/祭品台 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观及创造栏；配方/升级另行确认玩法成本后实现。
- [x] 核对 `SummonBossEffects`：原锚点为核心中心 Y+1，空通道下实际出生 Y+2；导出断言 `(0,y,0), y=1..24` 无代理。三阶环体采样仅消除空洞内的误占格，不改源几何。核心复用原水晶 BER，并有格内真实点击体积。
- [x] `pedestal_body_<id>` 每台一个完整长方体；全库 `tools/model_ritual_selection.py --check` 通过。
- [x] 唯一 idle 自动走共享本地时钟，无需新业务 clip 绑定。提灯/灯芯/鬼面高亮仍是原图集颜色，普通模型走环境光，未另加自发光材质；核心水晶及召唤 FX 沿用原渲染。
- [ ] 目标相关 JUnit/GameTest 通过；逐阶客户端外观/空满台/核心菜单/召唤演出截图已打开检查。

## 本次改动与续接定位

- `design/hyakki-yagyo/build_hyakki.py`：三阶生成器 + 图集/预览/定位图/并排图/`stats.json` + 自检；改设计只改此文件与 `atlas_tiles.py`、`_hyakki_geo.py`
- 接线：`BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`、`RitualCoreRenderer`；`tools/model_ritual_items.py` 与 `tools/model_ritual_selection.py`；中英文名称及目标指导书模型操作页。
- 验收入口：`-PhyakkiModelTestsOnly`；`-PhyakkiModelPreview`，隔离运行目录与 PASS 文件校验均在 `build.gradle`。
- 已有用户工作：开工时结界破坏等文件已有未提交修改，全部保留；本目录已有模型源与图集未重绘/重建。
- 输入变化检查：业务阶级/台数变化时同步本表与 `build_t*` 的供位表

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| `python design/hyakki-yagyo/build_hyakki.py` | 通过；绕序 `outward_mesh` 反转面 0、不可定向 0；核心格/光柱/出生圆柱采样 0；idle 首尾关键帧不一致 0；组名无重复 | T1/T2/T3 | `stats.json` |
| 五视图/定位图/并排图目检 | 已打开检查 | T1/T2/T3 | `hyakki_yagyo_t{1,2,3}_preview.png`、`hyakki_yagyo_slot_map.png`、`hyakki_yagyo_lineup.png` |
| `python design/hyakki-yagyo/export_runtime.py --check` | 通过；0 绕序反转/封盖修复；代理 83/139/280，净空 422/1244/2017 | T1/T2/T3 | 运行 layout/mesh/selection/item 资源 |
| items/selection/thumbnails/baseline `--check`、`python tools/lang_audit.py` | 全部通过；83 个图标、71 个带台布局/776 个完整外框、157 个冻结文件未变 | 全库含目标三阶 | `build/hyakki-model-evidence/thumbnails.png` 已打开 |
| `python -m unittest tools.test_model_ritual_thumbnails -v` | 6/6，零失败 | 全库 | unittest 输出 |
| `tools/gradle_task.ps1 test --tests '*ritual.model.*' --tests '*ModelRitualSelectionTest'` | 编译通过；402 tests，失败/错误/跳过均 0；含目标 9 项 | T1/T2/T3 与共享回归 | `build/agent-logs/20261205-134938-test.log`；`build/test-results/test/` |

## 剩余风险与交付边界

- 已实现：三阶源模型至运行资产的完整链路、原业务复用、核心/供台交互、共享物品与迁移外观、独立自动/客户端验收入口。
- 进行中：真实世界 GameTest 与客户端截图验收。第三方 Jade/额外渲染管线未装验；生存配方/升级不在已确认成本范围。
- 全套 `test` 的既有失败：`ConfigSurfaceTest.clientOnlyTypesAreNotUsedServerSide` 指向未改的 `testkit/ModelRitualPerformance.java`。整套随后进入无关弹幕压力测试，已停止本次测试 worker，改跑上述目标回归；不声称全套通过。
- 备注：`flame_*` 灯芯用 scale 轨道做环境闪烁；若希望 idle 只有「灯、幡轻摆」，导出时去掉该轨道即可，不影响静态外观
