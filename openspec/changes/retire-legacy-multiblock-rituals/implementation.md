# 退役实施记录（2026-12-06）

## 接手状态和保留清单

接手时 `git status --short` 仅有本 change 目录未跟踪，已跟踪文件没有既有未提交改动。先将保留资源与全部 `gensokyou.book.*` 中英文文案存入 `build/legacy-retirement-before.json`，用于最终逐字节/逐键核对。

保留：通用核心 block/item/recipe 与六档 blockstate/模型/贴图；仪式石全部装饰族；祭品台；两根杖 item ID/名称/图标；93 个模型布局及模型、图集、动画；模型核心注册/BE/能力/菜单；模型预览/迁移与世界账本；30 条工作台配方及 62 个待设计阶级。114 个 Patchouli 资源和全部书本文案原样保留。

## 引用分类与处置

| 原消费者 | 当前事实源/处置 |
|---|---|
| `RitualPedestals`、核心 `pedestalPositions`、`RitualOfferings` | `ModelRitualLayout.slotOrder/slot/pedestalPositions`，逻辑槽序统一 |
| `BousenLanterns`、忘川位掩码与客户端定位 | authored support slot 上方，服务器/客户端共用逻辑顺序 |
| `RitualFxLayout`、`RitualCoreRenderer` 的旧水面生成 | 删除旧 block-grid 水面；使用现有模型水面、布局范围和命名动画，保留灵气/火焰/业务特效 |
| 八方归元激光/台位缓存、付丧烟源 | 模型 slotOrder 与既有 `burn_origin` locator |
| `RitualRulesResolver`、百鬼业务存在性、调试命令 | 模型 definition 的 `RitualRules` / 模型 assembly |
| `RitualDataSyncPayload`、`ClientRitualData`、JEI | 同步 recipe/smelt/brew/loot/special/fuel；停止同步、解析和回填 pattern JSON；旧磁盘快照落盘前移除旧通道 |
| `MigrationStructure`、迁移半径/共享范围、packed 展开 | 精确 model layout ID/version/fingerprint；范围来自模型 cells/clearance；旧表示拒绝 |
| 通用 `RitualCoreBlock` | 无 `EntityBlock`、无 BE/ticker/仪式交互的装饰材料；原模型运行生命周期迁入 `ModelRitualCoreBlock` |
| `BoundSupplySyncServer`、绑定供料、两杖 item/menu/payload/附件/组件/创造栏入口 | 随旧功能删除；item ID 与图标保留为普通物品 |
| `ritual/editor/JobMarkerHelper` | 移到 `ritual/doll`；保留真实人偶编辑与标记功能 |
| 旧 `RitualPreviewRenderer` 的共用绘制函数、冲突红框 | 迁入/保留模型预览与模型迁移流程，删除旧 builder 状态入口 |
| `ModelRitualPerformance` | 删除 legacy 建阵场景，保留模型性能场景；放入 `testkit/client` 明确客户端边界 |
| 旧 pattern 生成器、validator、捕获、自测、编辑 fixture | 删除专属代码/数据；模型基线与布局、动画、业务、迁移事务测试保留 |
| 工作台成本 capture、容量审计、通用目录脚本 | 冻结已审核成本记录；容量和名称取模型布局；删除旧 pattern 输入路径 |
| `gen_ritual_book_entries.py` / `book_preview.py` | 保留通用物品/战利品生成与预览能力；停止按旧 pattern 生成仪式页，现有仪式页由后续书本变更维护 |
| 7 个仪式石/祭品台 block tag | 未修改静态书页仍有引用，保留到书本独立修订；生产代码停止用它们匹配/搭建 |

## 当前验收证据

- `python tools/audit_legacy_ritual_retirement.py --baseline build/legacy-retirement-before.json`：通过；93 布局、30 工作台配方、114 个书本资源字节一致，所有书本文案键值一致。
- `python tools/lang_audit.py`：通过。
- `python tools/check_model_ritual_baseline.py`：通过；157 冻结文件不变。
- `python tools/model_ritual_items.py --check`：通过；93 模型变体、30 配方。
- `python tools/ritual_workbench_recipes.py --check`：通过；30 正式配方、62 待独立设计阶级。
- 本 change 及三个协调中的 active changes 均已执行 `openspec validate <name> --strict`，通过。
- Java 编译已通过；单测和隔离 GameTest 收口结果将在最终回读后补入下节。

初次全量单测的 4 项失败分别为性能探针原有客户端包边界、红石测试仍反射装饰核心（2 项）、工作台资源测试仍枚举旧 pattern；均已更新为当前模型契约。初轮隔离 GameTest 的模板双命名空间错误已修正。第二轮运行 289 项，214 项通过，73 项因测试基线 classpath 读取失败，另 2 项为旧世界夹具假设；已改用服务器资源视图读取冻结基线，并将夹具改为真实模型部件和实际供位。

导出器检查保持只读：模型/工作台资源没有重生成。镇魂和炎祭的几何检查执行到 recipe 阶段后，因已存在的 compact/pretty JSON 字节格式差异报 stale；统一物品/工作台语义检查与冻结资产检查均通过。完整导出检查记录见 `build/legacy-retirement-export-checks.json`，最终补充继承共享检查入口的模型组结果。

## 发布和指导书交接

旧多方块停止识别/迁移，旧式凭证停止展开；升级前备份完整存档。玩家向说明见 `docs/legacy-ritual-retirement.md`。

指导书 entries/templates/categories 和中英文书本文字未改。动态阶级组件仅做规则类型/模型台数 API 适配。旧 builder 的服务端进度检查和 advancement 物品条件已移除，保留 advancement 身份给单独书本变更。

后续逐项位置完整保留在 `tasks.md` 第 7 节：仪式入门、旧构建器条目、27 个仪式页、模型操作文案、《成神之路》1–4 步与门槛、仪式分类及全书旧流程内链；按模型核心 → 放置预览 → 确认展开 → 供位/业务 → 工作台配方修订。

## 最终回归结果

待当前隔离执行结束后填写实际命令、日志和结果；未执行的客户端/性能证据保持未验。
