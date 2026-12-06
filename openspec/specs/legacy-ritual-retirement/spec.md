# legacy-ritual-retirement Specification

## Purpose
规定旧多方块仪式、构建器与编辑链的退役边界，保留装饰核心、仪式材料及旧手杖物品身份，并保证模型核心、业务与模型迁移继续按现行布局运行。
## Requirements
### Requirement: 旧多方块仪式运行链退役
运行时、资源和开发入口 SHALL 不再加载、匹配、放置、升级、编辑、预览或迁移旧多方块仪式。旧 pattern JSON 与仅服务该链路的同步、UI、命令、生成器和运行分支 SHALL 移除；旧存档不作转换或兼容。

#### Scenario: 仅存在模型布局
- **WHEN** 运行时没有旧 pattern JSON 并加载已登记模型布局
- **THEN** 每个模型仪式仍可放置、匹配、打开自身菜单、运行既有业务并使用模型迁移；运行时不尝试寻找旧多方块模板

#### Scenario: 旧多方块不再成型
- **WHEN** 世界中摆放旧式仪式石、祭品台和通用仪式核心
- **THEN** 该组合不被识别为仪式，不触发仪式行为或核心 GUI

#### Scenario: 旧凭证不兼容
- **WHEN** 迁移入口收到不含有效模型布局身份的旧多方块凭证
- **THEN** 不匹配、不展开且不转换为模型核心；模型迁移账本不得为该凭证创建模型实例

### Requirement: 装饰核心与仪式模型核心身份分离
`gensokyou:ritual_core` SHALL 保留原 registry ID、物品形态、合成配方、tier 0–5 颜色变体和现有静态外观资源；该通用方块 SHALL 仅作为装饰与合成材料，不创建仪式运行方块实体、不 tick、不匹配结构、不响应仪式交互。带布局身份的模型核心和各仪式模型核心 SHALL 保留其既有模型渲染、颜色/动画、菜单、业务行为和迁移能力。

#### Scenario: 通用核心仅展示与合成
- **WHEN** 玩家放置或合成 `gensokyou:ritual_core`
- **THEN** 方块保持装饰外观，合成照常可用，世界中不创建仪式运行状态或 GUI

#### Scenario: 模型仪式仍运行
- **WHEN** 玩家放置有效布局身份的模型核心并确认展开
- **THEN** 模型核心使用原 BE/业务行为、布局对应动画和模型迁移流程

#### Scenario: 颜色资源保留
- **WHEN** 查看通用核心资源和已运行模型核心的 renderer/layout 资源
- **THEN** 原 tier 0–5 核心外观及模型仪式仍使用的调色板、idle/命名动画资源均存在并可加载

### Requirement: 退役手杖物品保持无功能且隐藏
`gensokyou:ritual_builder` 与 `gensokyou:ritual_wand` SHALL 保留物品 registry ID、本地化身份与物品模型/贴图，但 SHALL 作为无功能普通物品注册；两者 SHALL 不在任何创造标签展示。旧构建器合成配方 SHALL 不再提供。

#### Scenario: 手杖只作为注册物品存在
- **WHEN** 玩家取得任一旧手杖并进行右键、潜行右键或对核心交互
- **THEN** 不打开旧菜单、不锚定、不构建、不编辑、不预览、不升级、不绑定储物，也不发送对应旧 payload

#### Scenario: 创造栏与配方
- **WHEN** 玩家浏览创造标签或查看工作台配方
- **THEN** 两根手杖均不出现在创造栏，且 `ritual_builder` 不可由其旧配方合成

### Requirement: 仪式材料与新配方用途保留
仪式石族及其装饰变体、祭品台与通用仪式核心 SHALL 保持已注册的物品/方块身份和可用于新仪式配方的能力。退役 pattern 系统 SHALL NOT 删除这些材料或它们被模型仪式工作台配方引用所需的资源。

#### Scenario: 新仪式配方仍能引用旧材料
- **WHEN** 模型仪式工作台配方将仪式石、祭品台或通用核心列为材料
- **THEN** 配方数据能解析对应原 registry ID，材料保持可获取和可展示
