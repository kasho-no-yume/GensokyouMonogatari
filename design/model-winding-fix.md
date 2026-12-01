# 五个生产仪式模型：渲染面绕序修复

更新：2026-12-01。范围为大山祇、久久能智、草野姬、绵津见、埴山姬的 T0–T2，共 15 个 layout。

## 原因与修复边界

- 既有 `design/_mesh_winding.py` 尚未接入两个运行导出入口；源 mesh 中存在整段/局部反向面，以及奇数边旋转体封盖的重叠扇区。
- 生成器根因已进一步核实：`design/_bbmodel_kit.py` 与大山祇生成器的 `bezier_tube_mesh` 使用 `u = tangent × ref`、`v = u × tangent`，截面基满足 `u × v = -tangent`，与原侧面索引顺序组合后面向管内；直管简例的基行列式为 -1，侧面法线与外向径向点积为负。`profile_mesh` 的奇数边封盖又以偶数步长遍历，却用 `i + 1 == sides - 1` 判断末三角，该条件奇偶性矛盾，最后一组取模回绕并覆盖首扇区。这次仍只修复运行导出视图，没有改写源模型或重新执行美术生成器。
- `design/_sacrifice_model_export.py` 和 `design/oyamatsumi-shrine/export_runtime.py` 仅在生成渲染面时调用 `outward_mesh`。按共享边统一相邻面的绕序，再按连通壳体的有符号体积选择外侧，保留内壁；不是逐面按离模型中心的方向翻面。
- 封盖只修复已有的奇数边重叠扇区；开口仅临时封合用于判断方向，不向导出结果添加封口。UV 保留原顶点键对应关系。
- 视觉 mesh 与背包 `inventory.obj` 同步修正。未改共享渲染器、RenderType 或双面绘制策略，没有用关闭背面剔除掩盖错误。
- 点击、碰撞、净空和 bounds 仍使用原始面进行采样，防止更换扇形三角剖分后改变 layout 原始 JSON 与存档/迁移指纹。源 `.bbmodel`、PNG、槽序、骨骼和动画轨道不变。

## 源模型审计汇总

下列计数合计各家族三阶，封盖修复引入的替代三角面另计，不属于面反转计数。

| 家族 | mesh 数 | 反向面修正 | 封盖修复 |
|---|---:|---:|---:|
| `oyamatsumi_shrine` | 99 | 133 | 23 |
| `kukunochi_grove` | 101 | 761 | 8 |
| `kayanohime_arbor` | 84 | 194 | 2 |
| `watatsumi_sanctuary` | 73 | 134 | 0 |
| `haniyasu_kiln` | 88 | 128 | 0 |
| 合计 | 445 | 1350 | 33 |

## 自动验证

- 五个 `design/<目标>/export_runtime.py --check` 全部通过，覆盖 15 个 layout。重新导出只有 26 个目标 OBJ 文件发生变化；绵津见 T0、埴山姬 T0 本来已正确，输出保持不变。
- 改动前 2304 个资源/目标交接文件的哈希核对：所有资源 JSON、源 `.bbmodel`、源与运行 PNG、旧仪式资源均不变；唯一有意变化的既有目标脚本为大山祇导出器。根目录共享导出器和新增测试不在该资源基线内。
- `python -m unittest tools.test_mesh_winding -v`：10 项测试通过，涵盖整壳/局部反转、断开壳体、开口保留、管道内壁、奇数边封盖面积与 UV、歧义薄片/非流形拒绝，以及全部 445 个 mesh 的非原地修改、共享边一致性与幂等性。
- 对全部 15 阶的每个骨骼 OBJ 与背包 OBJ 逐面核对有向顶点及 UV，防止辅助函数正确但导出链路漏接。
- 证据：`build/model-winding-evidence/source-audit.json`、`export-results.txt`、`asset-verification.json`、`unit-results.txt`。

## 客户端验证

- wrapper `runClient -PresourceModelPreview`、`runClient -PoyamatsumiModelPreview` 均退出 0，分别记录 `Twelve-layout acceptance PASS` 与 `Three-tier acceptance PASS`。全部 15 阶的贴图网格烘焙、独立核心模型、展开、原 GUI 业务扣费/工具消耗、迁移与凭证回放通过。
- 本轮生成 75 张截图。实际打开五张 `build/model-winding-evidence/*-review.png` 联系图，核对各家族三阶的空台、满台和还原状态，共 45 张画面；另放大检查久久能智 T2 满台、大山祇 T2 空台、绵津见 T2 空台原图。可见外表面、拱段、台体和封盖正常，未见原先正面穿透/只剩背面的现象。
- 本轮视角为现有预览入口的外部斜上视角；未穷举背部/底部/内腔近景、第三方渲染管线、低特效或性能负载，不据此作全视角签收。管道内壁和开口保留另有几何回归测试。
- 证据：`build/model-winding-evidence/client-results.json`、`client-log-summary.json`、`visual-review-inputs.json`、两份 `*-client.log` 与五张联系图；原图在 `build/resource-model-preview/screenshots/`、`build/oyamatsumi-model-preview/screenshots/`。
- 两轮日志各只有原有 `sounds/bgm/NOTICE.txt` 路径 ERROR，与模型无关，未在本次更改。游戏运行均使用 `build/` 下新建的一次性世界，不打开玩家存档。
- 本次未修改业务、库存、迁移或公共布局算法；上述隔离客户端确实重跑了对应流程，但没有重新执行 JUnit 模型套件或 GameTest，不以此前记录替代本次结果。
