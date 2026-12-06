# ritual-builder-conflict-feedback Specification

## Purpose
记录旧构建器冲突反馈的退役边界。模型放置与迁移仍使用自身的布局校验和障碍提示，旧构建 payload 与状态已移除。
## Requirements
### Requirement: 旧构建冲突反馈退役
系统 SHALL 移除旧构建器专用冲突 payload、状态与渲染入口；仍被模型放置或迁移使用的障碍提示 SHALL 保留在模型流程。

#### Scenario: 模型障碍提示独立运行
- **WHEN** 模型预览或迁移检测到障碍
- **THEN** 提示由模型流程提供，不建立旧构建器状态或发送旧构建 payload

