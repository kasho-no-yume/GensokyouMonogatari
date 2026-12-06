# ritual-editor-save-validate Specification

## Purpose
记录游戏内旧 pattern 草稿校验、保存和源码/运行数据双写入口的退役，现行模型资源由仓库导出与校验流程维护。
## Requirements
### Requirement: 旧结构编辑保存退役
系统 SHALL 移除游戏内旧 pattern 草稿、校验、保存及覆盖源码或运行数据包的入口；模型作者资源 SHALL 通过仓库模型导出与布局校验流程维护。

#### Scenario: 运行时不保存旧 pattern
- **WHEN** 玩家使用退役编辑物品或运行仪式开发流程
- **THEN** 不创建旧 pattern 草稿，不执行旧编辑保存或双写覆盖

