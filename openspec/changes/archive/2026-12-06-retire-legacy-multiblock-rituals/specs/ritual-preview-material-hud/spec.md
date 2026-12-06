## ADDED Requirements

### Requirement: 旧预览材料 HUD 退役
系统 SHALL 移除基于旧 pattern 结构、构建器预览和绑定仓库的缺料 HUD；当前核心制作材料 SHALL 由工作台配方、JEI 和指导书入口展示。

#### Scenario: 使用旧工具不显示缺料 HUD
- **WHEN** 玩家持有或使用退役手杖
- **THEN** 不建立旧预览材料需求、缺口排序或 HUD 状态

## REMOVED Requirements

### Requirement: 预览材料缺口 HUD 需求口径
**Reason**: HUD 只服务旧构建器的预览待放置格。
**Migration**: 配方材料需求由仪式工作台、JEI 和后续指导书展示。

### Requirement: 缺口数量计算
**Reason**: 旧结构预览的待放置材料计算及绑定仓储来源退役。
**Migration**: 工作台配方数据负责显示/校验当前材料需求。

### Requirement: Top-3 排序与截取
**Reason**: 旧预览 HUD 退役。
**Migration**: 不适用。

### Requirement: HUD 显隐门控
**Reason**: 旧构建器预览状态退役。
**Migration**: 不适用。

### Requirement: 呈现版式
**Reason**: 旧 HUD 不再展示。
**Migration**: 不适用。
