# 大山祇神之座模型接入状态

更新时间：2026-12-01；本任务改动尚未提交。
目标：`oyamatsumi_circle`，模型 family `oyamatsumi_shrine`，T0–T2；复用既有业务。

## 下一步（续接先读）

- 2026-12-01 续修渲染剔除：导出链路已接入 `design/_mesh_winding.py`，仅修正渲染网格；布局/源模型/贴图不变。测试、客户端证据与未测范围见 `design/model-winding-fix.md`。
- 当前任务：本次代码接入与自动/隔离客户端验证已完成；后续按需要补第三方兼容、性能和特殊视角验收。
- 入口：`BuiltinModelRituals`、`ModBlocks`、`ModBlockEntities`；目标导出器 `export_runtime.py`。
- 完成判据：可复现导出、编译/JUnit、逐阶真实业务和无旧模板 GameTest；未实测项单独列明。
- 阻塞：无。Jade/外部管线、负载性能及完整步行动线不在本次已签收范围。

## 已核实输入

- 设计：同目录 `design-spec.md`；源模型 `oyamatsumi_tier_0..2.bbmodel`；复用 `oyamatsumi_atlas.png`，不重绘。
- 业务：`ritual/behavior/OyamatsumiBehavior.java` 继承 `ToolSacrificeBehavior`，不改经济、随机池、信物条件或光柱。
- 规则：`oyamatsumi_circle`、可启停、无启动祭品、允许阶级 `[0,1,2]`。
- 特殊接口：原灵力核心插槽、原祭品台库存和自动化；没有新增专用库存。
- 配方源：`recipes.json`；每阶 9 格，高阶以上一阶共享核心的 layout 组件为原料，产物全新空包。
- 源模型只有 `idle`，周期 6/8/12 秒；所有 `slot_i` 是 root 直属骨骼，保留真实物品轨道，剔除 `preview_item_*`。
- 世界槽位采用源模型实际坐标，不照搬旧阵的远距坐标；逻辑顺序保留交接的规范序。

| 阶级 | layout ID/version | 台数 / slotOrder | clip |
|---|---|---|---|
| T0 | `gensokyou:oyamatsumi_shrine` / v1 | 4 / `[0..3]` | idle |
| T1 | `gensokyou:oyamatsumi_shrine_t1` / v1 | 8 / `[0..7]` | idle |
| T2 | `gensokyou:oyamatsumi_shrine_t2` / v1 | 12 / `[0..11]` | idle |

## 接入待办

- [x] 源→运行资产可复现；槽序、locator、命中/碰撞/净空与包围盒。
- [x] Definition、独立 RitualRules、四角色及原 BE 有效方块。
- [x] 共享核心组件、配方/升级、背包模型、创造栏与翻译/指导书。
- [x] 编译及目标 JUnit 75 项通过；逐阶世界验证另记下表。
- [x] 模型回归 65 项 required 全通过，含 T0–T2 业务、库存、迁移、冲突/回滚和旧内容回归。
- [x] 无旧模板 GameTest，16 required 全通过，含本仪式每阶真实业务与迁移。
- [x] 隔离客户端逐阶预览、空/满台、idle、原菜单业务与 GUI 迁移回放；15 张截图通过原图/联系图实际检查。

## 本次改动与保留内容

- 保留用户已有 `gradle.properties` 修改。
- 不删除旧阵、不改变已发布镇魂/炎祭布局、指纹或业务。
- 冻结基线不自动刷新；新增内容与必要共享入口差异另行核对。
- `export_runtime.py`：可重现导出；保留 581/1084/1835 面，39/99/183 个稀疏交互代理，动画装饰不建代理。
- `tools/model_ritual_items.py`：新增配方源；新模型升级只引用共享物品，不引用并不存在的历史逐阶 item。
- `tools/gen_ritual_book_entries.py`：按阶生成真实核心配方页，旧结构/参数/掉落页保留。
- `OyamatsumiModelGameTests`：逐阶真实献祭、信物、capability、重载、GUI 迁移、冲突/回滚及配方测试。
- `OyamatsumiModelPreview` / `-PoyamatsumiModelPreview`：独立目录/新建一次性世界，不操作玩家存档。
- `KagutsuchiModelPreview`：保留旧逐阶 item 的对照检查；新 family 没有历史 item 时不再误拿 air 模型对比。

## 验证证据与边界

| 检查 | 结果 | 证据 |
|---|---|---|
| `python design/oyamatsumi-shrine/export_runtime.py --check` | T0–T2 通过，逐字节核对运行资产 | 本目录导出器摘要 |
| `python tools/model_ritual_items.py --check` | 12 个组件变体通过 | 三阶真实 recipe JSON |
| `python tools/lang_audit.py` | 通过 | 中英文新增名称，无缺失字面量键 |
| wrapper `compileJava,test --tests com.bitsson.gensokyou.ritual.model.*` | 最终编译及 75 项测试通过、0 失败、0 跳过 | `build/agent-logs/20261201-091716-compileJava_test.log`；`evidence/unit-results.json` |
| wrapper `runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-oyamatsumi-tests` | 65 required 全通过；T0/T1/T2 实扣 4000/16000/64000，石料 30/120/480、矿物 10/20/40（默认配置） | `build/agent-logs/20261201-090603-runGameTestServer.log`；`evidence/gametest-results.json` |
| wrapper `runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-oyamatsumi-independent` | 16 required 全通过，无旧 pattern 集合时三阶业务与迁移均可用 | `build/agent-logs/20261201-091236-runGameTestServer.log` |
| wrapper `runClient -PoyamatsumiModelPreview` | T0–T2 共享物品模型/名称、真实 GUI 扣费与迁移回放通过；模型完整、未见缺图棋盘或预览假供物 | `build/agent-logs/20261201-091320-runClient.log`；`evidence/client-t*-verification.png`、`client-t*-full-idle.png` |
| 旧资产保护 | 182 个既有文件哈希不变；仅资源生成器输入与共享选择器扩展，旧 9 个 override 原样保留 | `evidence/asset-verification.json` |
| 严格 `check_model_ritual_baseline.py --check` | 因新增 49 项资源及上述两个共享入口差异返回 1（预期集合扩展），没有刷新冻结 fixture | 同上独立差异核对 |

- 首轮 GameTest 中 3 项业务断言误读服务端 `renderState`；改为读取真实 update tag 的客户端副本后，65 项完整复跑已通过；没有改动原业务来迎合断言。
- 全量 JUnit 初跑进入无关弹幕负载测试后主动终止；不声明全仓测试通过，以上为目标套件结果。
- 客户端默认视角/特效已测；未穷举远距/顶部裁剪、低特效、完整步行动线。Jade/第三方管线及性能未测，不代签。
- 客户端原有 `sounds/bgm/NOTICE.txt` 路径警告未改动；原 GUI 的英文长文本/教学 toast 覆盖可在截图中复核，本次未重设计通用界面。
- 全部游戏运行均在 `build/` 隔离目录；保留用户的 `gradle.properties` 改动，恢复本次 JUnit 自动产生的已跟踪根目录日志。
