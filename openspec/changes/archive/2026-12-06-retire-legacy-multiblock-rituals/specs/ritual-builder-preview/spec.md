## ADDED Requirements

### Requirement: 旧构建器预览退役
系统 SHALL 移除由旧构建器选择状态驱动的结构投影与二次点击搭建流程；模型核心的放置预览 SHALL 继续使用模型布局。

#### Scenario: 退役物品不建立投影
- **WHEN** 玩家使用旧构建器
- **THEN** 不创建旧结构预览、确认状态或预览同步包

## REMOVED Requirements

### Requirement: 两段式预览确认流
**Reason**: 旧构建杖结构投影与第二击搭建退役。
**Migration**: 保留模型核心自有的放置预览、服务端确认和展开事务。

### Requirement: 实地半透明结构投影
**Reason**: 旧 palette/blockstate 幽灵结构 renderer 退役。
**Migration**: 模型核心放置继续使用模型 layout 的投影 renderer。

### Requirement: 冲突标记实时消长
**Reason**: 旧构建器冲突投影状态退役。
**Migration**: 模型核心预览按模型布局和事务快照显示障碍。

### Requirement: 三分类共用事实源
**Reason**: 分类的输入为旧 pattern 与目标方块，随旧构建链退役。
**Migration**: 模型布局及其放置事务保持单一目标事实源。
