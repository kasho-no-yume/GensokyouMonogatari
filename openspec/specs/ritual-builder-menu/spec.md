# ritual-builder-menu Specification

## Purpose
记录旧构建器选择菜单、选择组件和对应网络入口的退役。当前仪式通过带布局身份的模型核心获取、放置预览、确认展开与运行，各自的业务菜单由模型核心提供。
## Requirements
### Requirement: 旧构建选择菜单退役
系统 SHALL 移除旧构建器选择菜单、客户端 screen、选择状态和对应网络入口。

#### Scenario: 使用退役构建器
- **WHEN** 玩家使用旧构建器或尝试打开其选择菜单
- **THEN** 不创建旧菜单或写入旧结构选择状态
