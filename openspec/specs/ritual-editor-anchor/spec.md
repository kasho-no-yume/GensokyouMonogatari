# ritual-editor-anchor Specification

## Purpose
记录旧编辑杖锚定、会话和菜单入口的退役；保留物品身份与外观，模型作者流程使用仓库中的模型资源与布局工具。
## Requirements
### Requirement: 旧编辑锚定退役
系统 SHALL 移除编辑杖的锚定交互、编辑会话组件和对应客户端状态；保留的物品身份 SHALL 作为无功能普通物品。

#### Scenario: 编辑杖不创建会话
- **WHEN** 任意游戏模式的玩家使用旧编辑杖
- **THEN** 不锚定核心、不创建编辑会话、不打开旧编辑菜单

