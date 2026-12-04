# 模型祭品台完整选中框

2026-12-04：全部 56 套含台位布局、640 个台位已导出独立台体外框。每供位一个完整长方体，覆盖底座、立柱、托盘及爪沿，跨格不切分；不包含供物浮动空间。

## 实现与后续接入

- `design/_model_ritual_selection.py` 从真实台体顶点计算 AABB，现有共享及独立导出器均接入 `export_selection`；全库补生成/核对入口是 `tools/model_ritual_selection.py [--check]`。
- `assets/gensokyou/model_ritual_selection/<layout>.json` 按 authored 槽 ID 保存每台一个六坐标包围盒，不写入已发布 layout。
- `ModelRitualSelection` 在客户端资源重载时验证完整槽集并建立格内查询索引；`ModelRitualSelectionRenderer` 在真实方块选中事件画一个外框并取消原分格描边。同格多供位沿用 `offeringHits`，旧模型台体下段的主体代理可按命中点识别完整台体。
- 常驻规范已加入根 `AGENTS.md`、设计/开发/接入 skill、共享导出/运行/验收参考及 `docs/model-ritual-framework.md`。详细契约见 [祭品台完整选中框](../.opencode/skills/model-ritual-integration/references/export-and-slots.md#祭品台完整选中框)。新模型必须明确台体构件归属，禁止从分格点击盒拼外框。
- 灯台导出器的文本 `--check` 归一化 CRLF，PNG 仍按原始字节比较。原布局/网格/图集没有为此重导或改写。

## 验证证据

- 全库选中框 `--check` 通过；18 个有台位系列的运行导出器 `--check` 均通过。灯台文本换行检查修正后单独复核通过，其余系列复用本次已通过结果。
- 运行 OBJ 中核对 47,144 个台体顶点；163 个源模型与布局文件的前后哈希一致。`check_model_ritual_baseline.py --check` 通过，冻结快照不变；两个冻结导出器只增选中框 import/调用，检查移除两行后精确恢复原已核准版本，相关 Python 回归 7 项通过。
- JUnit `ModelRitualSelectionTest` + `ModelRitualCompatibilityTest`：152 项，失败/错误/跳过均为 0，覆盖全槽资源、跨格同框、混合供位、台体下段和错误资源。最终日志：`build/agent-logs/20261204-150046-test.log`。
- `runClient -PmodelRitualSelectionPreview` 在独立世界逐布局选一个可见台位，空/满台共 112 项真实选中事件检查通过；报告与原截图位于 `build/model-ritual-selection-preview/`，已打开检查空/满台全阶拼图 `build/model-ritual-selection/{empty,full}-montage.png`。此项是逐布局抽台位，不代表 640 台位逐个实机操作，也不代签业务与迁移验收。
- `verifyNoTestContent` 通过；`build/libs/gensokyou-1.0.0.jar` 包含 56 份外框资源及客户端绘制类，不含测试台。汇总：`build/model-ritual-selection/verification.json`。

现有已展开仪式在新客户端中直接采用完整外框，不需要重新展开。需要修改的是客户端代码与资产；原库存、分格命中/碰撞、槽序、布局身份和迁移凭证不变。
