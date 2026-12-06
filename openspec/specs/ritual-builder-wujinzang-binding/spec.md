# ritual-builder-wujinzang-binding Specification

## Purpose
记录旧构建器与无尽藏绑定供料链的退役。无尽藏模型终端、真实藏晶库存及模型迁移事务继续由各自能力域维护。
## Requirements
### Requirement: 构建器绑定供料退役
系统 SHALL 移除旧构建器与无尽藏的绑定组件、绑定手势、供料同步及远程建材扣除入口；无尽藏模型终端及自身库存事务 SHALL 继续可用。

#### Scenario: 旧构建器不绑定仓库
- **WHEN** 玩家持旧构建器潜行右键无尽藏模型核心
- **THEN** 不写入旧绑定、不统计远程建材、不从仓库扣除搭建材料

