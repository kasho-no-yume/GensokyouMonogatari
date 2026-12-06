## ADDED Requirements

### Requirement: 旧构建冲突反馈退役
系统 SHALL 移除旧构建器专用冲突 payload、状态与渲染入口；仍被模型放置或迁移使用的障碍提示 SHALL 保留在模型流程。

#### Scenario: 模型障碍提示独立运行
- **WHEN** 模型预览或迁移检测到障碍
- **THEN** 提示由模型流程提供，不建立旧构建器状态或发送旧构建 payload

## REMOVED Requirements

### Requirement: 冲突坐标 S2C 下发
**Reason**: 旧构建中止冲突 payload 退役。
**Migration**: 模型核心障碍状态继续使用模型放置事务的确认反馈。

### Requirement: 客户端红色线框渲染
**Reason**: 旧构建器专用单格冲突线框退役。
**Migration**: 模型核心预览继续绘制其布局障碍提示。

### Requirement: 线框限时且可刷新
**Reason**: 旧构建冲突线框状态退役。
**Migration**: 不适用。
