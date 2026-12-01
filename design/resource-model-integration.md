# 四类资源仪式模型接入与验收

更新：2026-12-01。本记录只覆盖本次四个 family，不替代既有镇魂、炎祭或大山祇的冻结基线。

## 内容与入口

| 仪式 | 业务 ID | 模型 family | T0/T1/T2 台数 |
|---|---|---|---|
| 久久能智神庭 | `kukunochi_circle` | `kukunochi_grove` | 4 / 8 / 12 |
| 草野姬神花亭 | `kaya_no_hime_circle` | `kayanohime_arbor` | 4 / 8 / 12 |
| 绵津见神之藏 | `watatsumi_circle` | `watatsumi_sanctuary` | 4 / 4 / 4 |
| 埴山姬神之壤 | `haniyasu_circle` | `haniyasu_kiln` | 4 / 8 / 12 |

- 每个目标目录新增 `export_runtime.py`，共用 `design/_sacrifice_model_export.py`；仅读取既有源模型与图集，不重建美术资产。
- `BuiltinModelRituals` 显式登记阶级、真实台数及独立启停规则；`ModBlocks` 和 `ModBlockEntities` 登记四角色，复用原核心、台面与代理实现。
- 复用原工具献祭/钓鱼业务，不改费用、随机池、信物、产量或冷却。
- 12 个新核心均为 `gensokyou:model_ritual_core` 的 layout 组件变体；配方源来自各自 `recipes.json`，高阶精确匹配前阶身份，产物为空核心。
- 配方/背包模型选择器由 `tools/model_ritual_items.py` 生成；原创造栏与 JEI 组件子类型路径复用，指导书新增真实核心配方页，中英文补全。

## 必要框架补充

- 埴山姬 T1/T2 各有 8 个共享盘沿格，T2 其中 2 格也是某一真实台的库存宿主。可选 `offeringHits` 按格内区域区分点击；真实库存与自动化归属不变，不另造库存。
- 每个共享格最多 17 个预解码 AABB。只在点击时查找，无新增方块实体、ticker 或逐帧/网络同步。这里是实现结构说明，未做性能基准。
- 未声明此字段的旧模型仍走原单槽映射，原始 JSON 指纹算法不变；含糊边界、无效归属及卸载 owner 不猜测目标。
- 源模型含 Catmull-Rom 曲线，导出时以 20 Hz 烘焙为现有线性轨道；运行时轨道定位改用二分搜索，并与原采样算法作等价回归。
- 绵津见原业务已触发光柱计时，但未实现 `buildRenderState`；本次只补水蓝献祭渲染态，保留原钓鱼结算逻辑。

## 验证记录

| 检查 | 结果 / 证据 |
|---|---|
| 四个导出器 `--check` | 12 个 layout 逐字节通过；源模型、源 PNG 与原三类运行资源共 237 个文件哈希不变，`build/four-model-evidence/asset-verification.json` |
| 共享核心生成器 `--check` | 24 个总组件变体通过，包含本次新增的 12 个 |
| `python tools/lang_audit.py` | 中英文及 Java 字面量键检查通过 |
| wrapper `compileJava,test --tests com.bitsson.gensokyou.ritual.model.*` | 127 测试，0 失败/错误/跳过；`build/agent-logs/20261201-102408-compileJava_test.log`、`build/four-model-evidence/unit-results.json` |
| 首轮模型 GameTest | 116 项中绵津见三阶因缺少客户端渲染态失败；已修复并完整复跑通过，没有削弱断言。首轮日志 `build/agent-logs/20261201-101417-runGameTestServer.log` |
| 修复后模型 GameTest | 116 required 全通过，含新增 39 项专项、全部模型共享契约及原模型回归；埴山姬 T1/T2 各 16 次混合盘沿取放通过。`build/agent-logs/20261201-102540-runGameTestServer.log` |
| 无旧模板 GameTest | 40 required 全通过，含四家族逐阶真实业务与迁移 24 项；`build/agent-logs/20261201-104005-runGameTestServer.log` |
| 隔离客户端 | 12 个核心模型/名称、12 次原菜单真实扣费与工具消耗、12 次 GUI 迁移/凭证回放通过；60 张预览/空台/满台/业务菜单/还原截图，经 7 张联系图及 5 张代表原图实际复核。`build/agent-logs/20261201-102532-runClient.log`、`build/four-model-evidence/client-results.json`；原图在 `build/resource-model-preview/screenshots/`，联系图在 `build/four-model-evidence/`。入口 `runClient -PresourceModelPreview` 自动新建一次性世界 |
| 严格冻结资源检查 | 返回 1：239 项差异，其中 237 项新增、共享核心模型选择器和生成器输入 2 项变化。没有刷新 fixture；完整差异 `build/four-model-evidence/baseline-check.txt` |

## 边界

- 真实业务、存档/迁移、冲突保护、失败回滚、配方和创造栏的逐阶世界测试均通过；工具/竿灵力实扣 T0/T1/T2 为 4000/16000/64000（默认配置），信物保留，实际产物按原池对账。
- 默认视角截图中模型完整、未见缺图棋盘，空/满真实供物及迁移还原均已复核；原菜单英文长标签与教学/新配方 toast 有遮挡，本次未重设计通用 GUI。
- Jade/外部管线、负载性能、低特效、完整步行动线与全部裁剪视角未签收。
- 所有游戏运行均使用 `build/` 隔离目录，不打开玩家存档；保留任务开始前的未提交改动，清理了本次 JUnit 产生的已跟踪根日志改动。
