# ritual-pattern-system Specification

## Purpose
记录旧 pattern 定义、匹配器和游戏内采集链的退役。当前仪式几何、供位和运行身份统一取自版本化模型布局与 definition。
## Requirements
### Requirement: 旧结构定义链退役
系统 SHALL 移除旧 pattern JSON 的加载、匹配、采集与校验入口；模型几何、槽序和身份 SHALL 由版本化模型布局与 definition 提供。

#### Scenario: 运行资源仅含模型布局
- **WHEN** 服务端启动或重载仪式内容
- **THEN** 模型仪式从已登记布局正常运行，不加载旧 pattern 资源

