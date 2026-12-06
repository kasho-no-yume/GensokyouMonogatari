## Why

仪式已改为由版本化模型布局承载；旧多方块匹配、构建与编辑链路已不再属于目标玩法，却仍留在运行代码、数据资源和工具中。现在正式退役旧系统，避免旧机制继续影响模型仪式、内容登记和玩家认知；不迁移或兼容旧世界。

## What Changes

- **BREAKING** 删除旧仪式 pattern 数据、旧多方块匹配/构建/升级/编辑/预览链、对应注册与同步，以及仅服务这些功能的测试、生成器和资源。
- **BREAKING** 旧世界中的多方块仪式、旧式已打包凭证不再识别或恢复；不提供旧存档迁移。
- 保留仪式石、装饰变体、祭品台、通用 `gensokyou:ritual_core` 及其合成用途。通用核心只作为装饰方块/配方材料，不再匹配仪式、打开仪式界面、参与旧生命周期或产生业务状态。
- 保留 `gensokyou:ritual_builder` 与 `gensokyou:ritual_wand` 的物品 ID、名称和外观资源，但使其无旧功能、无创造栏入口；移除构建杖普通工作台配方。
- 保留各模型仪式核心、布局、行为、菜单、渲染/动画及模型迁移事务；模型核心仍是实际可运行仪式的唯一世界入口。
- 保留可继续用于模型仪式的核心颜色/阶级模型资源、调色板和动画/渲染资产；清理时将其与旧多方块扫描、品阶推导和运行状态解耦。
- 本变更不改写 Patchouli 指导书条目正文或页面；在任务中逐项列明后续需要修订的仪式条目、仪式入门/物品词条及《成神之路》步骤。

## Capabilities

### New Capabilities
- `legacy-ritual-retirement`: 旧多方块玩法退役边界、保留的装饰/材料/物品身份，以及模型仪式继续运行的保证。

### Modified Capabilities
- `ritual-pattern-system`: 退役旧 pattern 数据、加载器、匹配器、采集与编辑工具。
- `ritual-builder-item`: 两根杖保留为无功能、隐藏物品；构建杖配方移除。
- `ritual-builder-menu`: 退役旧选择菜单。
- `ritual-builder-placement`: 退役旧结构一键构建。
- `ritual-builder-preview`: 退役旧结构预览。
- `ritual-builder-upgrade`: 退役旧结构升级/交互分发。
- `ritual-builder-conflict-feedback`: 退役旧构建冲突反馈。
- `ritual-builder-wujinzang-binding`: 退役构建杖与无尽藏绑定供料。
- `ritual-preview-material-hud`: 退役旧结构材料 HUD。
- `ritual-editor-anchor`: 退役编辑杖锚定与开发编辑流程。
- `ritual-editor-save-validate`: 退役旧 pattern 编辑、校验与保存。
- `ritual-capture-diff`: 退役旧 pattern 差分捕获。
- `ritual-core-interface`: 仪式界面仅由有效模型核心提供；通用装饰核心无交互。
- `ritual-migration`: 迁移只支持模型表示；旧多方块表示不再匹配或恢复，模型迁移保持可用。
- `jei-ritual-display`: 移除旧 pattern/结构数据的展示与同步依赖，保留配方、战利品和模型仪式配方展示。

## Impact

- 运行代码：`ritual/` 的 pattern/matcher/placement/editor/legacy migration 分支，旧核心方块交互与 BE 重扫，客户端旧预览/HUD、网络 payload、GUI/menu 注册、构建杖/编辑杖事件与绑定逻辑。
- 数据与资源：`data/gensokyou/rituals/`、旧核心和构建杖配方中的退役部分、旧结构专用渲染/测试工具资源；保留模型布局、模型仪式核心、材料、两根杖物品模型/贴图及通用核心外观资源。
- 需检查所有通过旧 pattern 派生台位、粒子布局、迁移半径、行为可用性或指导书数据的模型仪式调用，改由模型布局/业务定义提供事实源。
- 需协调仍在进行的 `migrate-rituals-to-model-structures`、`refactor-model-ritual-framework` 与 `add-ritual-crafting-workbench`；不得覆盖当前工作树内既有改动。
- 指导书属于明确排除的直接修改范围；待修订清单写入 `tasks.md`，明确到条目文件、文案键和建议的新玩家流程，供后续书本变更执行。
