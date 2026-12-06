## ADDED Requirements

### Requirement: 旧构建选择菜单退役
系统 SHALL 移除旧构建器选择菜单、客户端 screen、选择状态和对应网络入口。

#### Scenario: 使用退役构建器
- **WHEN** 玩家使用旧构建器或尝试打开其选择菜单
- **THEN** 不创建旧菜单或写入旧结构选择状态

## REMOVED Requirements

### Requirement: 允许替换方块开关
**Reason**: 旧结构一键构建菜单退役。
**Migration**: 模型核心使用模型放置事务和障碍确认。

### Requirement: 图案列表来源
**Reason**: 不再提供 pattern 选择菜单。
**Migration**: 使用模型核心配方/布局身份。

### Requirement: 品阶选择
**Reason**: 不再从单根构建器选择多方块阶级。
**Migration**: 各阶模型核心使用自身 layout identity。

### Requirement: 材料需求与持有实时对比
**Reason**: 旧构建菜单材料统计退役。
**Migration**: 通过模型仪式工作台配方展示材料需求。

### Requirement: 选择经 C2S 写回组件
**Reason**: 手杖选择状态与旧网络 payload 退役。
**Migration**: 模型核心身份由服务端验证的 item layout component 提供。

### Requirement: 菜单内选中态即时刷新
**Reason**: 旧选择菜单退役。
**Migration**: 不适用。

### Requirement: 图案列表可滚动
**Reason**: 旧选择菜单退役。
**Migration**: 模型仪式列表使用现有模型核心入口。

### Requirement: 材料列表溢出滚动
**Reason**: 旧选择菜单退役。
**Migration**: 不适用。

### Requirement: 按玩家世界进度限阶
**Reason**: 旧构建菜单不再发布结构阶级。
**Migration**: 模型仪式获取门槛由配方/模型核心的现有服务端规则控制。

### Requirement: 图案占地半径与核心间距提示
**Reason**: 旧多方块包络/间距菜单提示退役。
**Migration**: 模型布局负责放置目标和碰撞/占位校验。

### Requirement: 图案建议离地高度
**Reason**: 旧 pattern 推荐高度菜单提示退役。
**Migration**: 模型布局放置预览展示真实占位。
