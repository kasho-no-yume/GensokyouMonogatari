## ADDED Requirements

### Requirement: 构建器绑定供料退役
系统 SHALL 移除旧构建器与无尽藏的绑定组件、绑定手势、供料同步及远程建材扣除入口；无尽藏模型终端及自身库存事务 SHALL 继续可用。

#### Scenario: 旧构建器不绑定仓库
- **WHEN** 玩家持旧构建器潜行右键无尽藏模型核心
- **THEN** 不写入旧绑定、不统计远程建材、不从仓库扣除搭建材料

## REMOVED Requirements

### Requirement: 绑定数据模型与持久化
**Reason**: 构建器绑定组件不再使用。
**Migration**: 无尽藏自身模型仪式与终端继续管理仓储身份。

### Requirement: 绑定与解绑手势
**Reason**: 旧构建杖供料绑定手势退役。
**Migration**: 无尽藏继续通过其自身终端/模型界面访问。

### Requirement: 补料闸门（同维度 · 成型 · 已启动）
**Reason**: 旧构建器从无尽藏自动补充材料功能退役。
**Migration**: 由仪式工作台配方和普通玩家物品转移准备材料。

### Requirement: 绑定生命周期（保留坐标自动恢复）
**Reason**: 旧杖上的绑定数据和重连恢复流程退役。
**Migration**: 不适用。

### Requirement: 材料计数并入绑定仓储
**Reason**: 旧菜单/tooltip 合并统计退役。
**Migration**: 不适用。
