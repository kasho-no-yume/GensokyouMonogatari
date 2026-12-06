# ritual-builder-preview Specification

## Purpose
记录旧构建器结构投影和二次点击搭建流程的退役。模型核心保留自身的布局预览、障碍确认和事务展开，预览身份来自当前有效的版本化模型布局。
## Requirements
### Requirement: 旧构建器预览退役
系统 SHALL 移除由旧构建器选择状态驱动的结构投影与二次点击搭建流程；模型核心的放置预览 SHALL 继续使用模型布局。

#### Scenario: 退役物品不建立投影
- **WHEN** 玩家使用旧构建器
- **THEN** 不创建旧结构预览、确认状态或预览同步包
