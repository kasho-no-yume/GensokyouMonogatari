# 隙间渡 · 模型接入状态

2026-12-28 · 新仪式，设计交付。拟用业务 ID `gensokyou:sukima_ferry`，模型族 `sukima_ferry`，正式登记待开发。

## 下一步（续接先读）

- 玩家在核心启动隙间，选择另一座渡口，消耗灵力传送。已确认 T3、T4 各 **0 祭品台**。
- 从 `build_ferry.py:make_gate` 的 `sukima_anchor` 和下表接运行布局；核对结界破坏仪式的隙间渲染锚点、朝向和实际尺寸。
- 开发前确认灵力来源与扣费、目的地可见范围、跨维度规则、到达落点与阶级差异。业务实现、运行导出路径与 layout 版本待定。

## 已核实输入

本目录内：[同尺度对照](overview.png) · [待机](idle.webp) · [开门示意](opening.png) · [供位与定位](anchors.png) · [共享图集](sukima_ferry_atlas.png)。

| 阶级 | 可编辑源 / 五视图 | 台数 / slotOrder | clip | 隙间中心 XYZ | 居中预留格 X×Z×Y |
|---|---|---|---|---|---|
| T3 系铃 | [模型](sukima_ferry_tier_3.bbmodel) / [视图](t3.png) | 0 / `[]` | `idle` 8s，9 轨 | (0,23.5,0) | 5×3×4 |
| T4 引灯 | [模型](sukima_ferry_tier_4.bbmodel) / [视图](t4.png) | 0 / `[]` | `idle` 8s，12 轨 | (0,25.5,0) | 7×5×5 |

- 16 模型单位 = 1 格，原点是核心格底面中心，+Y 朝上、+Z 正面。门面为 Z=0，沿 ±Z 双向出入。
- 静态：`landing` 石台、`ferry_seal` 眼印、`*_crescent` 月牙柱、`knot_*` 绯结，T4 增加 `tiled_canopy` 瓦檐、`gable_*` 眉饰。
- 动饰：`silk_*` 绸尾与 `windbell_*` 铃签错时摆动；T3 `floating_eye` 悬眼起伏，T4 `lantern_*` 提灯、`drop_*` 檐坠轻摆。动饰仅作展示。
- `sukima_anchor` 是空组枢轴，导出时显式留取其原点。启动后由业务渲染隙间；示意图合成自项目 `textures/entity/sukima_portal.png`。

## 体积与交互（模型单位，建议接线）

- 静态与最大待机包络相同：T3 `[-40,40] × [0,63.82] × [-23,23]`；T4 `[-56,56] × [0,79.5] × [-29,29]`（XYZ）。
- 净空：整个 Z 方向，T3 `|X| ≤ 16, Y=4.75…42`，T4 `|X| ≤ 18, Y=4.75…46`。到达点沿出门方向偏离门面，保持通道可走。
- 行走碰撞：按 `approach` 两侧矮阶顶 Y=1.9、`cut_stone` 八角台面 Y=3.5、中央眼印最高 Y=4.68 分层简化。柱座中心 X=±30 / ±35、Z=0，半宽约 8；柱身沿月牙柱走向收窄。
- 点击：中央 `ferry_seal` 眼印 `|X|,|Z| ≤ 7.5, Y=3.5…4.7`，前后均可操作。满幅门面与净空只作选址参照，核心格需采用低碰撞。
- [stats.json](stats.json) 的尺寸顺序 XYZ；`clearance_blocks` 是外形向上取整，`centered_grid_blocks` 按核心格中心对齐，含 T4 前后矮阶跨入的两格。

## 验证与接入待办

从仓库根目录执行 `python -B design/sukima-ferry/build_ferry.py --animate` 重建源、图集、预览与统计。依赖 NumPy、Pillow、中文字体。省略 `--animate` 可跳过 WebP 渲染。

- [x] 两阶闭合网格绕序、图集 UV、循环首尾、动态包络和通道净空离线检查；T3 2810 面，T4 4636 面。
- [x] 确认玩法参数、独立规则、行为与状态同步，登记核心、布局、交互体积及运行渲染资源。
- [x] 验证目的地选择、灵力结算、双向到达与失效目标；实机核对门面、核心点击、收回重放与重载。

2026-12-29 验收结果：实机预览 `SukimaFerryPreview` 30 阶段通过（`[FERRY] PASS`，截图见 `build/agent-temp/sukima-ferry/client/screenshots/`）；相关自动化测试 239 项通过，覆盖阶级矩阵、费率边界、站点与回程、供能、世界加载与资源契约。`ConfigSurfaceTest` 仅余 2 项主干既有失败，与本仪式无关。
