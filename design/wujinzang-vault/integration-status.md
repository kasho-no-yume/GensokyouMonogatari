# 无尽藏（wujinzang_circle）模型接入状态

更新时间/对应提交：2026-12-06（未提交；补充装饰净空修正与平地展开回归）
目标范围：`gensokyou:wujinzang_circle`，model family `wujinzang_vault`，T0–T5 全六阶；已有业务接入
开发模式：已有业务接入；保留交付的模型源、生成器和图集，增加运行导出与代码连接

## 下一步（续接先读）

- 当前阶段：T0–T5 装饰净空修正完成；本轮 310 项 JUnit、27 项无尽藏专项 GameTest（含六阶平地预览/重载/展开/真实存储/迁移）、导出复现与旧资源基线检查通过。共享仪式回归执行 292 项，有 2 项其他仪式用例失败，具体事实见验证表；无尽藏六阶共享库存回归通过。后续独立任务为生存配方、外部兼容、压力性能和楼梯逐步行走验收。
- 本轮定位：原始 v1 布局将翼扇、宫灯、流苏、玉简等视觉包络写入 `clearance`，六阶分别包含 86/162/188/194/176/182 个地下净空格。`WujinzangLayoutCompatibility` 仅对六份已发布 v1 的精确指纹收窄额外空气要求为每台真实藏晶及其上方一格；实体 `cells`、碰撞、网格、动画、渲染 bounds、原始资源和凭证指纹保留。自定义或改动过的布局继续按其原始净空检查。
- 文件/符号：`export_runtime.py`、`WujinzangModelAnimation`、`WujinzangCrystalAttachment`、`WujinzangModelGameTests`、`WujinzangModelPreview`。
- 已定位并修正：首次展开事务须把生成藏晶作为实际目标；迁移恢复接受模型祭品台基类；普通主体透传原仓储的空仓首次插入能力，真实台区单独代理祭品台库存；祭品台光照不解析动态归属，避免区块卸载/关服死锁。沿用完整预检/快照/回滚，不修改布局指纹。
- 共享回归说明：288 项全量回归暴露两处旧测试夹具未加载完整邻近区块，分别为火产灵 T0 迁移与旧镇魂菜单用例；已修正夹具并在无尽藏聚焦入口直接复用原用例复验通过。保留全量原始失败记录，不将聚焦复验写成全量一次性通过。

## 已核实输入（仅输入变化时复核）

- 设计交接/源模型/图集：
  - 生成器：`design/wujinzang-vault/build_wujinzang.py`
  - 源模型：`design/wujinzang-vault/wujinzang_tier_0.bbmodel` ~ `wujinzang_tier_5.bbmodel`（16 模型单位/格，Y 向上，正面 +Z，核心居底面中心 `(0, 0..16, 0)`）
  - 共享图集：`design/wujinzang-vault/wujinzang_atlas.png`（256×256 RGBA，青金黛蓝 × 赤金鎏铜 × 象牙白玉 × 天青琉璃 × 暖金琥珀 × 绯朱宫漆）
  - 预览与定位：`preview_tier_0..5.png`、`preview_all_tiers_lineup.png`、`slot_map_t0_t2.png`、`slot_map_t3_t5.png`、`anim_compare_t5.png`、`stats.json`
- 导出器与核验：`export_runtime.py [--check]`，复用 `_sacrifice_model_export.Exporter`，导出全部四个 clip、独立台体框、GUI 缩略图与背包三维 OBJ。
- 行为/业务：原 `WujinzangBehavior` / `WujinzangStorage`（`toggleable=true`）；`RitualPedestals.positions(modelMatch)` 已直接沿用 layout 的 `slotOrder`，因此模型 authored ID `[0..n-1]` 就是稳定业务段号，不再按世界坐标排序。
- 规则：`toggleable=true`，允许阶级 T0–T5，累计供位数严格 4/8/16/32/64/128，每台单件容量，台柱顶面无假晶体且正上方保留 ≥2.0 格（32 模型单位）零侵入净空。
- 特殊接口：
  - `pedestal_body_<id>`：每座台柱（含微高差台阶、青金底座、白玉八棱柱、赤金莲托）统一归属独立组，便于导出单盒完整选中框；`slot_<id>` 位于台柱顶面正上方 +12 单位（0.75 格）并在全部 4 个 clip 中保持零位移轨道。
  - 动画状态机：`idle`（6.0s 循环，阖阁静谧态）、`opening`（2.4s，由下而上逐层启阁展开，首尾精确衔接 `idle(0) -> active(0)`）、`active`（4.0s 循环，飞檐翼扇外翻、浮空玉简大幅外扩与潮汐起伏、中庭金莲盛开、顶冠拔升悬跃）、`closing`（2.4s，由顶至底逐层敛藏，首尾精确衔接 `active(0) -> idle(0)`）。
  - 动画最大包络提示：`active` 态下外圈浮空玉简径向额外外扩约 +1.2 格、顶冠宝刹额外拔升约 +2.25 格，导出 `bounds` 须覆盖该动态包络；静态 `stats.json` 仅作参考。
  - 真实台格：`floor((slot.position - [0,12,0] + [8,0,8])/16)`；真实藏晶仍放在台格 `.above()`，该格及再上方一格均不生成模型代理。水晶中心严格落在原 `slot_<id>`；渲染、粒子、点击形状与渲染包围盒使用同一局部偏移。
  - `CrystalBlockEntity` 只同步 `OwnerDim` / `OwnerPos` / `Segment`，不下发库存、模式或恢复凭证；解除托管的空同步也清除旧定位。终端距离统一用模型范围，旧阵仍保留原距离限制。
  - 四态客户端时钟：首次追踪按实际 enabled 进入 idle/active；观察到启动播 opening 一次后进 active，停止播 closing 一次后进 idle；动画中切换先完成当前单次片段再接反向片段。切换头 0.25s 从当前循环姿态衔接，稳态不新增同步包。
  - 交付源的 idle `core_orb` 六秒仅转 90°；运行导出局部修正为完整 360°，避免循环纹理跳变，源 `.bbmodel` 不改。
  - 源骨骼的 `L0/L1` 等大写只在导出副本统一转为小写，满足 Minecraft 资源路径约束；源组名/UUID 不改。
  - 世界碰撞保留各层楼板、环梯、走廊和围栏；冠部/细亭柱按装饰处理。T3/T4 走廊栏杆在少数藏晶宿主格的角部保守体素仅局部让位，先断言真实栏杆面与半宽 6、台上高 32 单位的晶体柱净空无交叠；可见栏杆和其余碰撞保留。禁止清除楼板/踏步等真实碰撞来让藏晶生成。
- T2–T5 已补连续环形楼梯：每层高差 76 模型单位（4.75 格）分 24 级踏步，楼梯净宽 12 单位（0.75 格），每跨盘旋 270°；接入楼层的走廊加宽至 24 单位（1.5 格），两侧各有 18 单位高围栏。各层出口角自动对准供位空隙，楼梯外侧扶手在走廊入口范围内断开，避免出口被栏杆挡住；走廊直接接入内环，不另设窄桥。底层外沿为四向入口坡道留门洞，各层内沿在楼梯/走廊落脚处留门洞。
- 楼梯踏步/加宽落脚走廊和入口坡道是视觉模型中的明确可走面；楼板、踏步、栏杆最终如何生成简化世界碰撞仍由运行导出器核定。纯视觉可动件（飞檐琉璃翼扇、垂灯流苏、浮空玉简、中庭垂幡、顶冠宝刹）不默认生成世界碰撞代理。
- 配方开发：模型设计阶段不含配方，待后续独立玩法任务确认。

| 阶级 | layout ID/version | 台数 / slotOrder | clip | 已核实来源 |
|---|---|---|---|---|
| T0 | `wujinzang_vault/v1` | 4 / `[0..3]` | `idle` 6.0s / `opening` 2.4s / `active` 4.0s / `closing` 2.4s | `wujinzang_tier_0.bbmodel` |
| T1 | `wujinzang_vault_t1/v1` | 8 / `[0..7]` | 同上 | `wujinzang_tier_1.bbmodel` |
| T2 | `wujinzang_vault_t2/v1` | 16 / `[0..15]` | 同上 | `wujinzang_tier_2.bbmodel` |
| T3 | `wujinzang_vault_t3/v1` | 32 / `[0..31]` | 同上 | `wujinzang_tier_3.bbmodel` |
| T4 | `wujinzang_vault_t4/v1` | 64 / `[0..63]` | 同上 | `wujinzang_tier_4.bbmodel` |
| T5 | `wujinzang_vault_t5/v1` | 128 / `[0..127]` | 同上 | `wujinzang_tier_5.bbmodel` |

## 接入待办（按实际范围勾选）

- [x] 核对 `WujinzangStorage` 真实槽序与台上藏晶净空坐标。
- [x] 源→运行资产可复现；槽序/locator/四类体积与包围盒正确；`pedestal_body_<id>` 完整选中框导出通过 `--check`。
- [x] definition + 独立 RitualRules；四角色及原 BE 有效方块登记。
- [x] 共享核心 layout 组件、背包外观及创造栏（配方另行确认）。
- [x] 客户端 4 态动画绑定（`idle` / `opening` / `active` / `closing`）；共享 JEI 子类型登记、指导书与中英文翻译入口。
- [x] 目标相关 JUnit/GameTest 通过，确实覆盖 T0–T5 与真实藏晶存储业务。
- [x] 无旧模板时业务/迁移可用；重载、冲突、回滚、陈旧 handler 对账。
- [x] 逐阶客户端外观/空满台/启停四态动画/核心菜单业务/收回再放，截图已打开检查。
- [x] 外部兼容/性能边界已列明；未实测，不作通过结论。

## 本次改动与续接定位

- `design/wujinzang-vault/build_wujinzang.py`：完成 T0–T5 须弥多宝藏阁（多环叠垒重楼、单环内外进退与微高差错落、宫廷内饰锦缎/彩绘/金莲封匣；T2–T5 连续环形楼梯、24 单位宽双侧围栏走廊、出口栏杆让位与楼层围栏）源模型、共享图集、4 态动画及绕序/净空自动断言。
- 已有用户工作：保留用户对旧版目录的清理结果，本次为按“原多方块 Pro Max 多环叠垒藏宝阁”方向全新重构。
- 输入变化检查：已同步更新 `docs/model-ritual-design-briefs.md` 第 54 行摘要。
- 运行代码：`BuiltinModelRituals` 与四角色/BE 登记；`ModelRitualAnimations`、`WujinzangModelAnimation`；藏晶定位与最小归属同步；原终端模型距离；首次展开和藏晶恢复目标处理。
- 平地修正：`WujinzangLayoutCompatibility` / `ModelRitualLayoutLoader`；`WujinzangClearanceTest` 覆盖六阶视觉净空、真实供位、已发布身份与未知布局隔离；`WujinzangModelGameTests` 新增六阶两层完整地面上的预览、预览重载、一次展开、真实库存与迁移再展开，原保护用例增加实体楼板/楼梯障碍验证。
- 可复验入口：`runGameTestServer -PwujinzangModelTestsOnly`；`runClient -PwujinzangModelPreview`（均经 Gradle wrapper，独立 `build/` 世界）。客户端验收 marker 严格核对六阶/四 clip。
- 本次续接：`ModelRitualItemHandler` 保留原自定义仓储的校验与插入语义；`ModelRitualPedestalBlock` 与其他模型代理统一无世界查询的光照处理。GameTest 包含空仓模拟/首次写入、原台区单件与逐台组件回取、重载/迁移后的陈旧接口、真实库存分账及关服光照检查；六阶均在首次展开生成真实藏晶后注入失败，确认原预览包恢复、代理/藏晶完全回滚，再成功重试。
- 客户端预览使用真实鼠标网格点击，经原 C2S 请求完成各阶 37 钻石存入→取出→再存入，再由原 GUI 迁移并恢复 37 个；每阶还通过真实物品交互放入/取回纸张、核对空/满台完整外框。未借服务端直接写仓库代替终端操作。
- 旧夹具：`KagutsuchiModelGameTests.migration` 在目标区加载邻近实例；`ChinkonMonumentGameTests.placedMonumentOffersAndExistingCoreMenu` 在确认展开前加载完整 layout 和邻近实例。两者不改变生产区块加载/迁移保护规则。

## 验证证据（通过且输入不变时复用）

| 检查/命令 | 结果/退出码/required与跳过 | 覆盖阶级 | 报告/截图 |
|---|---|---|---|
| 2026-12-06 wrapper `test --tests '*WujinzangClearanceTest' --tests '*WujinzangModelTest' --tests '*ModelRitualCompatibilityTest' --tests '*ModelRitualRegistryTest' --tests '*ZaohuaModelTest'` | 退出码 0；310 passed / 0 failures / 0 errors / 0 skipped；含新增净空/凭证兼容 42 项 | T0–T5 与共享加载兼容 | `build/agent-logs/20261206-155806-test.log`、`build/test-results/test` |
| 2026-12-06 wrapper `runGameTestServer -PwujinzangModelTestsOnly -PgameTestDirectory=build/wujinzang-flat-ground-gametest` | 退出码 0；27 required 全过，无 optional/跳过；六阶完整两层石地面上的客户端预览数据分类、预览保存重载、首次确认展开、真实库存 37 钻石迁移再展开与全部地面保留；原实体障碍保护/失败回滚/旧共享用例通过 | T0–T5 + 共享接口 | `build/agent-logs/20261206-155851-runGameTestServer.log` |
| 2026-12-06 wrapper `runGameTestServer -PritualRegressionAll -PgameTestDirectory=build/wujinzang-flat-ground-ritual-regression` | 退出码 1；292 项执行 / 2 required failed：`gensokyou_models:t5_migration` 镇魂恢复停在 SEALED，原因未定位；`framework_reiyoku_circle_t2` 在迁移账本 `.pending` 替换 `.dat` 时发生 Windows `AccessDeniedException`。无尽藏六阶共享库存回归均有 PASS；原始布局/冻结运行快照检查通过。本轮不作全量全绿结论 | 全库共享与迁移边界 | `build/agent-logs/20261206-160031-runGameTestServer.log` |
| 2026-12-06 `python design/wujinzang-vault/export_runtime.py --check` | 退出码 0；源网格、运行资源、选中框、缩略图与原始布局字节可复现；运行额外净空 8/16/32/64/128/256 格 | T0–T5 | 本轮导出器输出；已发布 v1 JSON 保持原指纹 |
| 2026-12-06 `python tools/check_model_ritual_baseline.py --check` | 退出码 0；157 frozen files unchanged，11 个显示修订保留冻结 OBJ base | 旧布局/资产 | 本轮基线检查输出 |
| `python design/wujinzang-vault/build_wujinzang.py` | 退出码 0；全 6 阶 `reversed_faces=0`、`open_components=0`、`clearance_intrusions=0`（4/8/16/32/64/128 台全检）；T2–T5 走廊宽 24 单位、两侧围栏到位，楼梯出口栏杆按通道宽度断开 | T0–T5 | `design/wujinzang-vault/stats.json`、`preview_tier_0..5.png`、`anim_compare_t5.png`、`slot_map_t0_t2.png`、`slot_map_t3_t5.png` |
| `python design/wujinzang-vault/export_runtime.py --check` | 退出码 0；全部骨骼/背包/布局/四 clip/选中框/缩略图可复现 | T0–T5 | 2026-12-05 17:53；生成资源位于 `src/main/resources` |
| `python tools/model_ritual_selection.py --check` | 退出码 0；77 布局、1028 个完整长方体框（含目标 252 台） | 全库 | 2026-12-05 17:33 |
| `python tools/model_ritual_thumbnails.py --check --only wujinzang_vault wujinzang_vault_t1 wujinzang_vault_t2 wujinzang_vault_t3 wujinzang_vault_t4 wujinzang_vault_t5` | 退出码 0；46780 OBJ 面 → 12 GUI 面；64×64 RGBA | T0–T5 | 2026-12-05 17:50 |
| `python -m unittest tools.test_model_ritual_thumbnails tools.test_mesh_winding -v` | 退出码 0；17 项通过；绕序回归已纳入无尽藏全部六阶的实际骨骼及背包 OBJ/UV | 全库与 T0–T5 | 2026-12-05 17:54 |
| `python tools/check_model_ritual_baseline.py --check` | 退出码 0；157 个冻结资源未变 | 旧布局 | 2026-12-05 17:42 |
| `python tools/model_ritual_items.py --check` / `python tools/lang_audit.py --quiet` | 均退出码 0；89 模型变体，配方仍 30 个 | 全库 | 2026-12-05 |
| wrapper `test --tests '*WujinzangModelTest' --tests '*ModelRitualAnimationTest' --tests '*ModelRitualRegistryTest' --tests '*ModelRitualCompatibilityTest' --tests '*ModelRitualSelectionTest'` | 退出码 0；327 项通过；六阶动画接缝/循环/连续切换/真实宿主净空/定位与旧兼容通过 | T0–T5 及全库共享契约 | `build/agent-logs/20261205-175020-test.log`、`build/test-results/test` |
| 同上 JUnit（生产修正后复跑） | 退出码 0；327 passed / 0 failed / 0 errors / 0 skipped | T0–T5 及全库共享契约 | `build/agent-logs/20261205-190332-test.log`、`build/test-results/test` |
| wrapper `runGameTestServer -PwujinzangModelTestsOnly -PgameTestDirectory=build/wujinzang-model-gametest-final-acceptance` | 退出码 0；21 required 全过，无 optional/跳过；19 项独立于旧模板的六阶存储/迁移/保护（含首次展开故障回滚）与光照检查，另 2 项复用旧镇魂菜单/火产灵迁移 | T0–T5 + 共享接口 | `build/agent-logs/20261205-204925-runGameTestServer.log` |
| wrapper `runClient -PwujinzangModelPreview` | 退出码 0；`WUJINZANG_CLIENT PASS layouts=6 clips=4`；六阶各 37 存入/37 取出/37 再存入，GUI 迁移后 37；73 张截图已逐阶以拼图打开核对 | T0–T5 | `build/agent-logs/20261205-191337-runClient.log`、`build/wujinzang-model-preview/wujinzang-client-report.json`、`screenshots/wujinzang-t*-*.png` |
| wrapper `runGameTestServer -PritualRegressionAll`（夹具修复前首轮） | 288 项执行；287 passed / 1 required failed（火产灵 T0 夹具缺邻近区块）；该原用例修复后在上述 21 项入口复验通过 | 全库及迁移边界 | `build/agent-logs/20261205-190758-runGameTestServer.log` |
| 同上全量复跑（镇魂夹具修复前已启动） | 288 项执行；287 passed / 1 required failed（旧镇魂夹具跨区块未完整加载）；火产灵原失败已通过。两处夹具均已修复，受影响原用例在最终 21 项中复验通过；尚无两处修复后同轮全量全绿报告 | 全库及迁移边界 | `build/agent-logs/20261205-203250-runGameTestServer.log` |
| `python tools/check_model_ritual_baseline.py --check`（续接末复核） | 退出码 0；157 frozen unchanged；11 个既有显示修订保留冻结 OBJ base | 旧布局/资产 | 2026-12-05；未刷新基线 |

汇总证据：`build/wujinzang-model-evidence/verification-report.json`（由同目录 `collect_verification.py` 从 JUnit、必测数量、客户端逐阶报告、截图清单和原始退出码生成；记录生产源码 SHA-256）。可视核对拼图为同目录的 `states-t0-t2.jpg`、`states-t3-t5.jpg`、`interactions-t0-t2.jpg`、`interactions-t3-t5.jpg`。

2026-12-06 平地修正的独立证据：`build/wujinzang-flat-ground-evidence/verification.json`，记录本轮 JUnit 结果、六阶平地测试 marker、27 项 required 结果、六份原始布局指纹与生产代码 SHA-256。本轮沿用既有视觉资源，服务端验证与此前客户端截图分别记账。

## 剩余风险与交付边界

- 已实现：六阶运行资源、登记、四态客户端时钟、真实藏晶定位及私有库存隔离、完整台体选中框、共享核心/迁移物品外观与原终端接入。
- 自动测试通过：见表；六阶真实存储、扣费、重载、迁移、冲突与回滚由实际世界用例验证。聚焦测试同时证明旧普通台区/菜单/迁移保持可用；全量回归的历史夹具失败另列。
- 实机验证：六阶四态、真实藏晶定位、空/满台外框、终端实际存取、GUI 收回/再放、创造栏核心/迁移物品显示通过。四张逐阶状态/交互拼图与原始 73 张截图均保存在 `build/wujinzang-model-evidence/` / `build/wujinzang-model-preview/screenshots/`；已实际打开检查。全台数据覆盖由 JUnit/GameTest 负责，客户端每阶抽第 0 台，不声称 252 台全部逐一实机点击。
- 放置范围：视觉装饰允许与地形重叠，六阶已发布 v1 的额外空气要求仅包含真实藏晶宿主及其上方一格；楼板、楼梯、栏杆与祭品台按原实体占位检查。低层装饰仍沿用交付高度与动画。阶梯碰撞已导出，逐步行走实测尚未完成。
- 未测：Jade / 外部管线兼容、压力性能、逐级步行及专门的低特效/远距视锥压力；未开发生存合成/升级配方。客户端截图与自动端点检查不代替这些验收。
