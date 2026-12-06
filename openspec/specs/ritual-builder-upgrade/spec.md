# ritual-builder-upgrade Specification

## Purpose
记录旧构建器原地升阶、材料替换及核心交互特例的退役。模型核心按自身布局身份与现行行为执行交互，核心制作配方与业务菜单由各自现行能力域维护。
## Requirements
### Requirement: 旧构建器升阶分派退役
系统 SHALL 移除基于构建器选择、旧品阶材料与旧核心的原地升阶及交互分派；退役手杖 SHALL 不再构成模型核心界面交互例外。

#### Scenario: 手杖不触发旧升阶
- **WHEN** 玩家持退役手杖对核心交互
- **THEN** 不执行旧结构升级、材料替换或构建器专属界面分派
