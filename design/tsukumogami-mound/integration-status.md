# 付丧之冢 模型接入状态

更新时间：2026-12-03（本地未提交；运行资源、代码接入及本轮自动化/客户端验收完成）。
业务：`gensokyou:tsukumogami_no_tsuka`；运行 family：`tsukumogami_mound`；设计目录：`tsukumogami-mound`；T0/T1/T2。

## 下一步（续接先读）

- 本轮接入无剩余阻塞；如继续扩展，先明确需要配方、外部兼容、性能或更多视角的哪一项，不重复改模型/已发布指纹。
- 三阶客户端预览、空/满台、业务菜单、燃烧、迁移回放与背面共 21 张截图已检查；路径 `build/tsukumogami-model-preview/screenshots/tsukumogami-t{0,1,2}-*.png`，每阶 `contact.png` 为检查拼图。
- 配方不在本次范围：无独立玩法成本输入，未新增生存配方或升级链。

## 已核实契约

- 保留三阶源 `.bbmodel`、256×256 图集、`design-spec.md`、`stats.json` 和定位图；不重绘源模型或图集。16 units/格、正面 +Z。
- 原 `TsukumogamiBehavior.tryIgnite` 按 `match.positionsOf('P')` 扫描；采用模型编号顺序 `[0..N-1]`，不按世界坐标重排。真实台、自动化、供物和迁移共用映射。
- 独立规则：阶级 0/1/2、`toggleable=true`、无额外祭品。复用原燃料表、串行点火即吞、缓存/输出和灵力核心槽，不改变扣费/产灵规则。
- 源模型的无旋转组织层仅在导出内存副本中展平，保留残碑等静态组的旋转；运行骨骼名转小写以满足资源路径要求，源模型 L/R 命名不动。
- 剥离 `preview_item_*`，保留无网格 `slot_i` 与循环 idle；真实供物共用主体动画时钟。
- `burn_origin` 为中央炉口无网格 locator，Y=21.5/30.5/44.5u；客户端黑烟读此点，不依赖旧 pattern，仍由 enabled/燃烧掩码与包络控制，无服务端粒子包。旧阵保留原柱顶布点。
- 屋檐、悬臂、绳和高位装饰仅视觉/净空；命中与碰撞分别导出，bounds 覆盖完整黑烟。骨骼/背包 OBJ 修正绕序，布局采样仍使用原多边形。

| 阶级 | layout ID / version | 台数 / slotOrder | idle | 渲染面数 | 代理 / 额外净空格 |
|---|---|---|---|---|---|
| T0 | `gensokyou:tsukumogami_mound` / 1 | 4 / `[0,1,2,3]` | 6s | 720 | 48 / 75 |
| T1 | `gensokyou:tsukumogami_mound_t1` / 1 | 8 / `[0..7]` | 6s | 1286 | 115 / 371 |
| T2 | `gensokyou:tsukumogami_mound_t2` / 1 | 12 / `[0..11]` | 8s | 2634 | 237 / 921 |

## 接线与续接定位

- `export_runtime.py`：复用共享导出器，目标专属组织层、台位归属、烟雾点/bounds；支持只读 `--check`。
- `BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`：definition/独立规则、四角色和原 BE 集合。
- `tools/model_ritual_items.py`：无配方三阶外观；共享核心携带 layout 组件，创造栏自动枚举，无逐阶 Item 注册。
- `RitualCoreRenderer.renderTsukumogami`：模型中央黑烟；`GensokyouJeiPlugin`：三阶核心接原燃料页签催化物；中英翻译/指导书有领取和操作说明。
- `TsukumogamiModelTest`：身份、规则、槽位、locator、循环、资源路径和特效包围盒。
- `TsukumogamiModelGameTests`：逐阶真实业务/交互、存档、并发末件、陈旧 handler、迁移守恒/回放、冲突/回滚和创造栏；`ModelRitualIndependentGameTests` 复用目标场景清空旧模板验证。
- `TsukumogamiModelPreview`：独立新世界逐阶客户端验收；参数 `-PtsukumogamiModelPreview`。

## 验证证据

Gradle 一律经 `tools/gradle_task.ps1`。

| 检查/命令 | 结果/覆盖 | 证据 |
|---|---|---|
| `python design/tsukumogami-mound/export_runtime.py --check` | PASS，最终小写资源名，三阶逐字节可复现 | 控制台；运行 JSON/OBJ |
| `python tools/model_ritual_items.py --check` | PASS，48 变体、30 现有配方；未新增配方 | 控制台 |
| `python tools/check_model_ritual_baseline.py --check` | PASS，182 冻结文件未变 | 控制台 |
| `python tools/lang_audit.py` | PASS | 控制台 |
| `python -m unittest tools.test_mesh_winding -v` | 最终资源 10/10 PASS；含目标源网格、实际骨骼/背包 OBJ 的有向面与 UV、非原地修改/幂等 | 控制台 |
| wrapper `test --tests com.bitsson.gensokyou.ritual.model.*` | 最终资源与路径断言通过；246 tests，0 failures/errors/skips | `build/agent-logs/20261203-104845-test.log`；`build/test-results/test/` |
| wrapper `runGameTestServer -PtsukumogamiModelTestsOnly -PgameTestDirectory=build/tsukumogami-model-final` | 最终资源 10/10 required PASS，无跳过；三阶业务/迁移/回滚及创造栏 | `build/agent-logs/20261203-105223-runGameTestServer.log` |
| wrapper `runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/tsukumogami-model-independent` | 89/89 required PASS，无跳过；含目标三阶业务/迁移/保护；此轮在仅骨骼路径大小写修正前启动，最终资产另经专属世界/客户端复验 | `build/agent-logs/20261203-104035-runGameTestServer.log` |
| wrapper `runClient -PtsukumogamiModelPreview` | 最终三阶 item/model/name、原 GUI 真实燃烧产灵、GUI 迁移回放 PASS；21 张截图和每阶拼图已打开检查，退出 0 | `build/agent-logs/20261203-104552-runClient.log`；`build/tsukumogami-model-preview/screenshots/` |

## 交付边界

- 已实现：运行资产、四角色/规则/BE、共享核心外观与创造栏、原业务复用、黑烟炉口、JEI/书页和测试入口。
- 自动化通过：246 项模型 JUnit、10 项网格绕序/实际输出测试、10 项付丧专属世界测试和 89 项无旧模板回归；客户端三阶验收已完成。
- 已处理的验收问题：T2 源骨骼 L/R 导致非法资源路径；仅运行导出副本转小写并补断言，源模型不变。
- 已知原界面问题：英文长标题与 Running 状态略有挤占，本次沿用原 GUI，未改动通用界面布局。
- 未测：Jade 等外部兼容、性能、所有远距/低特效/重复重载组合。
- 原燃料数据有 `minecraft:music_disc_piglin` 未知物品告警，实际加载 35 条；本次模型接入未更改该燃料表。
