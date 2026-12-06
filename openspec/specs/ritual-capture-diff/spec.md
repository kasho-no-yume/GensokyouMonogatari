# ritual-capture-diff Specification

## Purpose
记录旧 pattern 层级差分采集、palette key 与增量文件生成工具的退役，模型资源通过现行作者与导出流程维护。
## Requirements
### Requirement: 旧结构差分捕获退役
系统 SHALL 移除从世界结构采集旧 pattern 层级差分、palette key 和增量 adds 的命令及工具；模型布局 SHALL 由现行模型作者流程提供。

#### Scenario: 开发入口只维护模型资源
- **WHEN** 开发者维护仪式布局
- **THEN** 使用模型导出与校验，不调用旧 pattern 差分捕获或重写旧结构数据

