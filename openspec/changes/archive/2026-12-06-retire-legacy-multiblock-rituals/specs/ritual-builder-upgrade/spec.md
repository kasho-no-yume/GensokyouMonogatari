## ADDED Requirements

### Requirement: 旧构建器升阶分派退役
系统 SHALL 移除基于构建器选择、旧品阶材料与旧核心的原地升阶及交互分派；退役手杖 SHALL 不再构成模型核心界面交互例外。

#### Scenario: 手杖不触发旧升阶
- **WHEN** 玩家持退役手杖对核心交互
- **THEN** 不执行旧结构升级、材料替换或构建器专属界面分派

## REMOVED Requirements

### Requirement: 持构建器右键成型核心不开 GUI
**Reason**: 不再有持杖升级分发例外。
**Migration**: 模型核心交互由模型 anchor 自身处理。

### Requirement: 成型核心右键四分支分发
**Reason**: 选择仪式/阶级并升级旧阵的分支退役。
**Migration**: 每个模型核心携带明确布局身份，不从手杖分发。

### Requirement: 升级增量建造
**Reason**: 旧多方块增量升级算法退役。
**Migration**: 模型核心阶级通过对应模型核心配方获取和升级。
