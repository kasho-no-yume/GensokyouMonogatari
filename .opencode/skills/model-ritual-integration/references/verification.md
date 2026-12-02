# 验证与证据（按当前阶段读取）

所有路径从仓库根算。修改文档/skill 本身只做链接、引用、UTF-8 和 diff 检查；下列游戏检查适用于实际模型接入，不为本次文档整理启动游戏。

## 分层选择

| 本次修改 | 必需验证 |
|---|---|
| 导出器/模型运行资源 | 目标导出器 `--check`；差异及 ID/槽序/clip/占位摘要；涉及旧资产时基线检查 |
| 网格绕序/背面剔除 | 几何绕序回归、实际骨骼与背包 OBJ 的有向顶点/UV 核对、布局/旧资源哈希保护；隔离客户端按相关面取景 |
| definition、角色/BE 登记、核心物品/创造栏 | 编译、目标相关 JUnit、全阶创造栏身份/顺序；不要求配方 |
| 本次明确包含且成本已确认的配方 | 配方生成器 `--check`、升级组件身份/空包产物与≤9格核对 |
| 业务/库存/交互/代理 | 对应真实世界 GameTest；各台不同物品取回、真实业务、权限/距离、并发与旧 handler |
| 展开/存档/迁移 | 对应预览、确认、重载、分账守恒和失败回滚测试；验证旧模板为空时模型仍工作 |
| 客户端外观/动画 | 隔离客户端逐阶检查 idle/运行态、供物空/满台、裁剪、交互、原菜单执行业务和迁移回放 |
| 性能或对外兼容结论 | 同条件性能实测；Jade/第三方管线必须实际安装并验证 |

检查通过且相关输入未变就复用同份报告；新改动、失败或明确覆盖缺口才重跑/扩大范围。交付完整接入时仍要补齐逐阶业务、迁移与实机证据，不能将阶段性编译通过写成全部完成。

## 已有命令与入口

Windows 示例均经 wrapper，Linux 改为 `bash tools/gradle_task.sh`。以下按需选用，不是每个小改动都全跑：

```powershell
python design/<目标>/export_runtime.py --check
python -m unittest tools.test_mesh_winding -v
python tools/model_ritual_items.py --check
python tools/check_model_ritual_baseline.py --check
python tools/lang_audit.py
.\tools\gradle_task.ps1 compileJava
.\tools\gradle_task.ps1 test
.\tools\gradle_task.ps1 runGameTestServer -PmodelRitualTestsOnly -PgameTestDirectory=build/model-<目标>-tests
.\tools\gradle_task.ps1 runGameTestServer -PmodelRitualNoLegacy -PgameTestDirectory=build/model-<目标>-independent
```

`<目标>` 先替换为本任务 slug；不同客户端/服务端使用隔离运行目录，不覆盖玩家存档。不并发启动争用同一世界/端口的运行实例。wrapper 退出 124 时任务仍在后台，沿打印日志续查，不能再次启动相同验证。

- JUnit 位于 `src/test/java/com/bitsson/gensokyou/ritual/model/`；先定位已有 registry、animation、compatibility 用例。
- 世界测试位于 `src/main/java/com/bitsson/gensokyou/testkit/scenario/`：`ModelRitualGameTests`、`ModelRitualFrameworkGameTests`、`ModelRitualIndependentGameTests`，另有具体仪式测试。
- 这些测试通过不自动证明新模型每阶已覆盖；先核对目标是否被枚举、业务是否真的触发、required 数量和跳过数。缺目标场景才补覆盖。
- `-PmodelRitualNoLegacy` 在独立 `gensokyou_model_only` 测试命名空间验证旧模板集合为空；不要临时清空生产表模拟独立性。
- 改到旧兼容/迁移公共边界时，再跑 `-PritualRegressionAll`，并使用自己的 `-PgameTestDirectory`。旧兼容回归不能代替模型独立测试。
- 基线变化必须明确评审；`check_model_ritual_baseline.py --check` 失败时不自动刷新期望或篡改指纹。
- 绕序修复核对 `tools/test_mesh_winding.py` 的 `MODELS`/阶级确实包含目标。覆盖整壳/局部反转、断开壳体、敞口不封闭、管道内壁、封盖无重叠且 UV 保持、非原地修改/幂等性，以及实际导出输出；只测辅助函数不算链路通过。客户端选择正/背面、俯/仰视、弯管内侧、敞口盘腔和背包视图，按故障范围取景；单一总览只签该视角，不能代表全视角无剔除错误。
- `runClient -PchinkonMonumentPreview` 是镇魂专项入口。新仪式先定位现有预览/bootstrap 的目标支持，不照抄此参数就声称测了新模型。

## 每阶签收要点

1. 创造栏可领取每阶核心且身份/阶级正确，模型预览和展开正确。只有本次明确包含配方且成本已确认时，才核对升级组件与全新空包产物。
2. 各台放不同真实物品并逐一取回；盘沿/供物点击对应同一真实台，主体开原菜单，灵力核心/额外槽正常。
3. 执行目标业务并记录输入、启动条件、扣费、消耗、产物/效果及阶级门槛。全新仪式测新行为，已有业务接入测所复用行为；无尽藏/路由等专属接口分别测。
4. 验证冲突→确认→展开、GUI 迁移→再放、保存重载、相邻实例/跨区块，以及失败回滚；分别核对物品/缓存/电池/会话/特殊库存。
5. 空台/满台、idle/运行态、真实供物轨道、远距/顶部/跨区块裁剪、低特效及重复加载。保存截图后实际打开检查，空天空图不能签收。
6. Jade/第三方能力仅在实装环境通过后签收；无环境时记录“未测”和后续步骤，不用自身 handler 结果代签。

## 性能：仅在性能验收时读取

分别测渲染提交成本和世界代理/BE 成本。固定机器/GPU、分辨率、镜头、视距、限帧、特效、实例数与供物；记录实际提交实例数、代理/BE 数、P95 帧时、服务端 P95/P99 MSPT，单列预览/加载/展开/重新追踪尖峰与同步频度。空场、旧阵与模型用相同设置。

已有镇魂本机指标为 50 座 T5 实际提交时 P95≤33.3ms，25ms 为 40FPS 目标；这是指定工作负载的历史目标，不直接套给所有新仪式。不能用平均 FPS、单座截图、总面数或未经噪声对照的结果签性能通过。

## 状态记录

每层保留命令、退出码、required/失败/跳过数量、报告和截图路径及覆盖阶级。长日志在磁盘，状态页只留简短结果与定位。明确区分“已实现”“自动测试通过”“实机验证”“未测/阻塞”；只签本次有证据的范围。
