## MODIFIED Requirements

### Requirement: 构建器物品注册
系统 SHALL 保留 `gensokyou:ritual_builder` 与 `gensokyou:ritual_wand` 的物品 registry ID、本地化名称及模型/贴图资源，且 SHALL 将二者注册为没有交互功能的普通物品。二者 SHALL NOT 被任何创造标签展示；系统 SHALL NOT 提供仪式构建器的旧合成配方。

#### Scenario: 物品身份和外观保留
- **WHEN** 注册表加载两种旧手杖
- **THEN** 原物品 ID 可解析，本地化名及物品图标正常，物品不挂载旧行为类

#### Scenario: 创造标签隐藏
- **WHEN** 玩家查看所有创造标签
- **THEN** 两种旧手杖都不被列出

#### Scenario: 构建器无配方
- **WHEN** 游戏加载普通工作台配方
- **THEN** 不存在产出 `gensokyou:ritual_builder` 的配方

## REMOVED Requirements

### Requirement: 选择状态持久于物品组件
**Reason**: 物品不再承载旧结构选择。
**Migration**: 模型布局身份附着于模型仪式核心物品自身。

### Requirement: 潜行右键打开选择菜单
**Reason**: 旧仪式选择菜单与杖交互退役。
**Migration**: 通过模型核心物品及模型仪式配方/创造入口选择布局。

### Requirement: 动态材料 tooltip
**Reason**: 旧 pattern 构建材料统计及无尽藏供料绑定退役。
**Migration**: 模型核心材料配方由现有工作台、JEI 与后续指导书页面呈现。

### Requirement: 世界进度服务端校验与同步
**Reason**: 进度过滤不再由旧构建菜单承载。
**Migration**: 模型核心配方与模型核心入口继续使用其现行进度门槛。
