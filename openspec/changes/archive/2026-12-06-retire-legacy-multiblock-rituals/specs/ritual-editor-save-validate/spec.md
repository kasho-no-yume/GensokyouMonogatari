## ADDED Requirements

### Requirement: 旧结构编辑保存退役
系统 SHALL 移除游戏内旧 pattern 草稿、校验、保存及覆盖源码或运行数据包的入口；模型作者资源 SHALL 通过仓库模型导出与布局校验流程维护。

#### Scenario: 运行时不保存旧 pattern
- **WHEN** 玩家使用退役编辑物品或运行仪式开发流程
- **THEN** 不创建旧 pattern 草稿，不执行旧编辑保存或双写覆盖

## REMOVED Requirements

### Requirement: 两级保存语义
**Reason**: 旧 pattern 草稿覆盖与分阶保存退役。
**Migration**: 模型布局资源使用仓库导出和校验流程。

### Requirement: 游戏内合规校验移植
**Reason**: v5 pattern loader/validator parity 不再属于运行项目。
**Migration**: 模型布局 loader 与独立模型资源校验器继续检查模型契约。

### Requirement: 保存产出双写覆写
**Reason**: 不再从游戏内编辑器写回世界数据包和源码 pattern。
**Migration**: 模型 authoring 由外部设计/导出工具完成。
