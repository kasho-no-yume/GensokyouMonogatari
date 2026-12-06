# ritual-builder-item Specification

## Purpose
保留旧构建器和编辑杖的物品身份、名称与美术资源，并约束其无功能、隐藏于创造栏及构建器旧配方退役的当前行为。
## Requirements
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

