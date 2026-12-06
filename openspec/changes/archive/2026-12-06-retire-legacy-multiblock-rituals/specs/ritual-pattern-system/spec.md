## ADDED Requirements

### Requirement: 旧结构定义链退役
系统 SHALL 移除旧 pattern JSON 的加载、匹配、采集与校验入口；模型几何、槽序和身份 SHALL 由版本化模型布局与 definition 提供。

#### Scenario: 运行资源仅含模型布局
- **WHEN** 服务端启动或重载仪式内容
- **THEN** 模型仪式从已登记布局正常运行，不加载旧 pattern 资源

## REMOVED Requirements

### Requirement: 声明式结构定义
**Reason**: 旧 pattern 格式及其运行时消费者退役，模型布局成为仪式几何事实源。
**Migration**: 新模型仪式使用 `ModelRitualDefinition` 与 `ModelRitualLayout`。

### Requirement: 多级识别
**Reason**: 旧多方块匹配和最高可达阶识别退役。
**Migration**: 由模型布局身份、模型 assembly 和业务 definition 提供匹配与阶级。

### Requirement: 键位坐标输出
**Reason**: 字符键位置来自旧 pattern palette，不再是运行时数据源。
**Migration**: 使用模型布局的 slot ID、slotOrder 和定位转换 API。

### Requirement: 采集命令
**Reason**: 旧 pattern 捕获命令和编辑流程退役。
**Migration**: 模型资源经既有布局/导出作者工作流维护。

### Requirement: 加载期构造性校验
**Reason**: 校验的 v5 pattern 增量、对称展开与 palette 规则随旧系统退役。
**Migration**: 使用模型布局 loader 的身份、角色、几何、槽位与动画校验。

### Requirement: 品阶方块与仪式等级推导
**Reason**: 由旧结构内仪式石推导运行仪式阶级的规则退役。
**Migration**: 模型核心布局身份决定模型阶级；仪式石 registry ID 与物品仍可作为材料。

### Requirement: 仪式品阶集合声明
**Reason**: pattern 文件中的 `tiers` 仅供旧构建器选择结构材料等级。
**Migration**: 使用模型 definition/layout 与进度门槛登记模型核心。

### Requirement: 格位可选朝向常量
**Reason**: 旧 pattern 四重展开与朝向常量的放置格式退役。
**Migration**: 模型布局自身的定向几何与 facing 规则继续生效。
