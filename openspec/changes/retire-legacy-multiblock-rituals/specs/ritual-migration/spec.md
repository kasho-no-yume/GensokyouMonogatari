## MODIFIED Requirements

### Requirement: 准确打包结构
系统 SHALL 仅从服务端当前有效的模型核心与 `ModelRitualLayout` 捕获模型表示及对应布局版本，记录模型核心身份、实际模型部件与必要实例状态。MUST NOT 使用旧 pattern、palette、旋转模板或实际多方块材料推导/恢复结构；MUST NOT 将缺失表示字段解释为 legacy。有效模型布局不匹配、布局缺失或身份校验失败时 SHALL 拒绝迁移，不修改世界、不发放第二份内容。模型迁移 SHALL 继续按既有事务分别保全普通缓存、物理核心/台面/额外槽物品、会话状态和无尽藏世界库存。

#### Scenario: 有效模型布局被打包
- **WHEN** 玩家从一个仍有效的模型核心发起迁移
- **THEN** 凭证只记录该 layout identity/version 与模型事务需要的实际状态，不读取旧 pattern JSON

#### Scenario: 布局身份失效
- **WHEN** 当前模型核心的 layout identity 缺失、未知或与登记 definition 不符
- **THEN** 迁移整体拒绝，模型现场与原始状态不变，不尝试 legacy matcher/capture

#### Scenario: 旧多方块不再被打包
- **WHEN** 玩家对通用装饰核心或旧多方块材料组合发起迁移
- **THEN** 不产生迁移凭证，不捕获旧结构方块，不触发仪式生命周期

#### Scenario: 模型物品与特殊库存守恒
- **WHEN** 有效模型迁移包含供位物品、灵力核心、普通缓存或无尽藏托管库存
- **THEN** 按各自既有模型迁移规则各处理一次，数量、电量、绑定和世界库存不复制、不丢失

## ADDED Requirements

### Requirement: 迁移事务只接受模型表示
所有打包、投影、确认和展开事务 SHALL 要求可解析的模型布局身份。布局注册表 SHALL 是迁移几何和模型结构 tag 的唯一来源；不带模型表示或携带旧 legacy 表示的数据 SHALL NOT 进入匹配、投影、确认、恢复或凭证核销路径。

#### Scenario: 模型凭证预览与展开
- **WHEN** 有效模型迁移凭证被放置并完成服务端确认
- **THEN** 使用凭证中精确的模型布局预览、验证障碍并展开，不查找同 pattern 的旧模板

#### Scenario: 旧凭证拒绝
- **WHEN** 迁移服务收到旧多方块表示或缺少模型布局身份的凭证
- **THEN** 不执行转换/展开/核销，也不将其解释成当前同名模型布局
