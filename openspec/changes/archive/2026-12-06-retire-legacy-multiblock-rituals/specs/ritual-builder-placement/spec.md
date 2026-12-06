## ADDED Requirements

### Requirement: 旧结构自动搭建退役
系统 SHALL 移除旧 pattern 材料解析和构建器自动搭建执行入口；仪式放置 SHALL 使用模型核心的布局事务。

#### Scenario: 旧构建器不放置结构
- **WHEN** 玩家持旧构建器对通用装饰核心右键
- **THEN** 不消耗建材、不扫描模板、不放置旧多方块

## REMOVED Requirements

### Requirement: 右键核心触发搭建
**Reason**: 手杖对旧通用核心一键搭建退役。
**Migration**: 模型核心经独立放置/展开事务。

### Requirement: 关闭替换时冲突零容忍全量中止
**Reason**: 旧多方块材料摆放算法退役。
**Migration**: 模型核心保留其模型目标的障碍检查与确认语义。

### Requirement: 开启替换时无掉落搭建
**Reason**: 旧构建器的无掉落替换功能退役。
**Migration**: 无；模型展开按自身受保护障碍流程执行。

### Requirement: 材料不足尽力搭建
**Reason**: 旧按格消耗材料的建造行为退役。
**Migration**: 模型核心先按当前模型配方获取，再执行整体展开。

### Requirement: 标签谓词按品阶实例化
**Reason**: 旧 palette 标签格的阶级替换规则退役。
**Migration**: 每个模型布局具有明确核心阶级与方块角色。

### Requirement: 图案失效宽限
**Reason**: 旧 pattern 热重载后构建器失效宽限退役。
**Migration**: 模型资源通过注册表/布局校验失败关闭。

### Requirement: 带朝向格位的放置
**Reason**: 旧 v5 pattern 朝向实例化与旋转规则退役。
**Migration**: 使用模型布局的静态定向几何。
