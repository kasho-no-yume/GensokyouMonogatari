## ADDED Requirements

### Requirement: 旧结构差分捕获退役
系统 SHALL 移除从世界结构采集旧 pattern 层级差分、palette key 和增量 adds 的命令及工具；模型布局 SHALL 由现行模型作者流程提供。

#### Scenario: 开发入口只维护模型资源
- **WHEN** 开发者维护仪式布局
- **THEN** 使用模型导出与校验，不调用旧 pattern 差分捕获或重写旧结构数据

## REMOVED Requirements

### Requirement: diff 捕获以低级累积为不可动地基
**Reason**: 基于旧 pattern 层级切片的游戏内 diff 捕获退役。
**Migration**: 模型设计源通过模型仪式 authoring/导出器修改。

### Requirement: 新增格 key 判定次序
**Reason**: 旧 palette key 和增量 adds 写回逻辑退役。
**Migration**: 模型布局按稳定的 cell/role/slot 字段定义。

### Requirement: 输出格式与落选语义
**Reason**: 旧 v5 adds 骨架文件产出退役。
**Migration**: 使用模型布局 schema 与导出器 `--check`。
