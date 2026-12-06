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
