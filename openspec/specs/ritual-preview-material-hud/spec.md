# ritual-preview-material-hud Specification

## Purpose
记录旧构建器预览缺料 HUD、远程库存统计及缺口排序的退役。当前模型核心的制作材料通过工作台配方、JEI 与指导书展示，模型预览使用布局目标与障碍状态。
## Requirements
### Requirement: 旧预览材料 HUD 退役
系统 SHALL 移除基于旧 pattern 结构、构建器预览和绑定仓库的缺料 HUD；当前核心制作材料 SHALL 由工作台配方、JEI 和指导书入口展示。

#### Scenario: 使用旧工具不显示缺料 HUD
- **WHEN** 玩家持有或使用退役手杖
- **THEN** 不建立旧预览材料需求、缺口排序或 HUD 状态
