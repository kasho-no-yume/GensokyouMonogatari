# ritual-builder-placement Specification

## Purpose
记录旧多方块自动搭建和材料替换流程的退役。当前放置由模型核心的精确布局与展开事务承载，目标校验、障碍确认和失败回滚沿用模型流程。
## Requirements
### Requirement: 旧结构自动搭建退役
系统 SHALL 移除旧 pattern 材料解析和构建器自动搭建执行入口；仪式放置 SHALL 使用模型核心的布局事务。

#### Scenario: 旧构建器不放置结构
- **WHEN** 玩家持旧构建器对通用装饰核心右键
- **THEN** 不消耗建材、不扫描模板、不放置旧多方块
