## ADDED Requirements

### Requirement: 旧编辑锚定退役
系统 SHALL 移除编辑杖的锚定交互、编辑会话组件和对应客户端状态；保留的物品身份 SHALL 作为无功能普通物品。

#### Scenario: 编辑杖不创建会话
- **WHEN** 任意游戏模式的玩家使用旧编辑杖
- **THEN** 不锚定核心、不创建编辑会话、不打开旧编辑菜单

## REMOVED Requirements

### Requirement: 编辑杖创造模式硬闸
**Reason**: 编辑杖的锚定、菜单、力建、捕获和保存功能全部退役。
**Migration**: 模型资源使用既有仓库布局/导出工具维护。

### Requirement: 右键核心纯锚定
**Reason**: 无旧结构 editor session。
**Migration**: 模型 authoring 与游戏内玩家功能分离。

### Requirement: 编辑会话状态持久于杖组件
**Reason**: 杖上编辑会话组件不再注册。
**Migration**: 模型布局 JSON/设计源作为模型资源的作者事实源。

### Requirement: 锚定惰性失效
**Reason**: 无编辑锚点需要校验。
**Migration**: 不适用。
